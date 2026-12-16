package com.westminsterchambers.features

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.westminsterchambers.core.security.SessionVault
import com.westminsterchambers.data.ChambersRepository
import com.westminsterchambers.domain.*
import io.github.jan.supabase.auth.status.SessionStatus
import io.github.jan.supabase.auth.exception.AuthErrorCode
import io.github.jan.supabase.auth.exception.AuthRestException
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout

data class ChambersState(
    val configured: Boolean,
    val initialising: Boolean,
    val userId: String? = null,
    val guestSession: Boolean = false,
    val signedOutForClosure: Boolean = false,
    val busy: Boolean = false,
    val connectionIssue: Boolean = false,
    val notice: String? = null,
    val inbox: List<Conversation> = emptyList(),
    val inboxLoaded: Boolean = false,
    val moreInbox: Boolean = false,
    val current: Conversation? = null,
    val unavailableConversationId: String? = null,
    val messages: List<ChatMessage> = emptyList(),
    val moreMessages: Boolean = false,
    val pending: PendingMessage? = null,
    val draft: String = "",
    val areas: List<PracticeArea> = emptyList(),
    val questions: List<ChatbotQuestion> = emptyList(),
    val answers: Map<String, String> = emptyMap(),
    val appointments: List<Appointment> = emptyList(),
    val appointmentSaved: Boolean = false,
    val profile: Profile? = null,
    val pushEnabled: Boolean = false,
)

internal data class GuestDeletionUi(
    val receipt: String = "",
    val request: GuestDeletionRequest? = null,
    val busy: Boolean = false,
    val error: String? = null,
    val savedOnDevice: Boolean = true,
)

@OptIn(ExperimentalUuidApi::class)
internal class ChambersViewModel(
    private val repository: ChambersRepository?,
    private val push: Flow<PushRegistration?>,
    private val deletionVault: SessionVault,
) : ViewModel() {
    private val mutable = MutableStateFlow(ChambersState(repository != null, repository != null))
    val state = mutable.asStateFlow()
    private val deletion = MutableStateFlow(GuestDeletionUi(receipt = runCatching { deletionVault.read() }.getOrNull().orEmpty()))
    val guestDeletion = deletion.asStateFlow()
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private val sync = Mutex()
    private var openId: String? = null
    private var visitJob: Job? = null
    private var operation: Job? = null
    private var closureSignOut: Job? = null
    private var draftId = Uuid.random().toString()
    private var appointmentId = Uuid.random().toString()
    private var lastAcknowledged: String? = null

    init {
        repository?.let { repo ->
            viewModelScope.launch {
                repo.sessions.map { status ->
                    when (status) {
                        SessionStatus.Initializing -> false to null
                        is SessionStatus.Authenticated -> true to status.session.user?.id
                        else -> true to null
                    }
                }.distinctUntilChanged().collectLatest { (ready, user) ->
                    if (user != null && closureSignOut?.isActive == true) return@collectLatest
                    if (user != mutable.value.userId) {
                        visitJob?.cancel()
                        openId = null
                        lastAcknowledged = null
                        draftId = Uuid.random().toString()
                        appointmentId = Uuid.random().toString()
                        mutable.value = ChambersState(true, false, userId = user, notice = mutable.value.notice)
                    } else {
                        mutable.update { it.copy(initialising = !ready) }
                    }
                    if (user == null) return@collectLatest
                    launch {
                        while (true) {
                            try {
                                repo.watch(user).collect { refresh() }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (_: Exception) {
                                delay(5.seconds)
                            }
                        }
                    }
                    launch {
                        while (true) {
                            refresh()
                            delay(20.seconds)
                        }
                    }
                    launch {
                        push.collectLatest { token ->
                            if (token != null) {
                                try {
                                    if (repo.pushEnabled()) repo.registerPush(token)
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    mutable.update { it.copy(notice = "Device notifications could not be registered. Open Settings to try again.") }
                                }
                            }
                        }
                    }
                    for (ignored in refreshRequests) {
                        try {
                            withTimeout(12.seconds) { sync.withLock { refreshPrivate(repo, user) } }
                        } catch (e: CancellationException) {
                            if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                            showConnectionIssue(user)
                        } catch (_: Exception) {
                            showConnectionIssue(user)
                        }
                    }
                }
            }
        }
    }

    private fun showConnectionIssue(user: String) {
        mutable.update { if (it.userId == user) it.copy(connectionIssue = true) else it }
    }

    fun refresh() { refreshRequests.trySend(Unit) }
    fun dismissNotice() { mutable.update { it.copy(notice = null) } }

    fun startPrivateChat() =
        perform("We couldn’t start a private chat. Check your connection and try again.") { repo ->
            try {
                repo.ensureChatSession()
            } catch (e: AuthRestException) {
                if (e.errorCode != AuthErrorCode.AnonymousProviderDisabled) throw e
                mutable.update { it.copy(notice = "Guest chat is currently unavailable. Please contact Chambers.") }
            }
        }

    suspend fun submitConsultation(request: ConsultationEnquiry): Int =
        withTimeout(25.seconds) {
            if (closureSignOut?.isActive == true) return@withTimeout 503
            try {
                repository?.submitConsultation(request) ?: 503
            } catch (e: AuthRestException) {
                if (e.errorCode != AuthErrorCode.AnonymousProviderDisabled) throw e
                503
            }
        }

    fun signOut() = perform("Sign-out could not be completed. Try again.") { repo ->
        val online = repo.signOut()
        mutable.update {
            it.copy(notice = if (online) "You’re signed out." else "Signed out on this device. The server could not be reached.")
        }
    }

    fun startNamedEnquiry(name: String, practice: String, navigate: (String) -> Unit) =
        perform("We couldn’t save your enquiry details. Please try again.") { repo ->
            val conversation = repo.startNamedEnquiry(draftId, name, practice)
            draftId = Uuid.random().toString()
            navigate(conversation.id)
            refresh()
        }

    fun speakToRepresentative(preferred: String?, navigate: (String) -> Unit) =
        perform("We couldn’t start your enquiry. Please try again.") { repo ->
            val conversation = repo.start(draftId)
            if (preferred != null && conversation.status == ConversationStatus.BOT_ACTIVE) {
                val question = repo.questions().firstOrNull { it.key == "category" }
                if (question != null && question.id !in repo.answers(conversation.id)) {
                    repo.answer(conversation.id, question.id, preferred)
                }
            }
            if (conversation.status == ConversationStatus.BOT_ACTIVE) {
                repo.handover(conversation.id, true)
            }
            draftId = Uuid.random().toString()
            navigate(conversation.id)
            refresh()
        }

    fun visit(id: String?) {
        if (openId == id) return
        visitJob?.cancel()
        openId = id
        lastAcknowledged = null
        mutable.update {
            it.copy(current = null, unavailableConversationId = null, messages = emptyList(), moreMessages = false, answers = emptyMap(),
                questions = emptyList(), draft = "", pending = null)
        }
        if (id == null) return
        val user = mutable.value.userId ?: return
        visitJob = viewModelScope.launch {
            try {
                withTimeout(12.seconds) { sync.withLock { refreshConversation(repository ?: return@withLock, id, user) } }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                showConnectionIssue(user)
            } catch (_: Exception) {
                showConnectionIssue(user)
            }
        }
    }

    fun saveAnswer(question: ChatbotQuestion, input: String) {
        val snapshot = mutable.value
        val conversation = snapshot.current ?: return
        if (!validAnswer(question, input, snapshot.areas.map { it.slug }.toSet())) return
        perform("We couldn’t save your answer. Try again.") { repo ->
            sync.withLock {
                repo.answer(conversation.id, question.id, input.trim())
                mutable.update {
                    if (it.current?.id == conversation.id) it.copy(answers = it.answers + (question.id to input.trim())) else it
                }
            }
        }
    }

    fun handover(immediate: Boolean) {
        val conversation = mutable.value.current ?: return
        perform("We couldn’t submit your enquiry. Try again.") { repo ->
            sync.withLock {
                val waiting = repo.handover(conversation.id, immediate)
                mutable.update { if (it.current?.id == waiting.id) it.copy(current = waiting) else it }
            }
            refresh()
        }
    }

    fun editDraft(text: String) {
        if (text.length <= 4000) mutable.update { it.copy(draft = text) }
    }

    fun send() {
        val s = mutable.value
        val conversation = s.current ?: return
        if (!conversation.status.canSend || s.busy || s.pending == null && s.draft.isBlank()) return
        val pending = s.pending ?: PendingMessage(Uuid.random().toString(), s.draft.trim())
        perform("Your message hasn’t been acknowledged. You can retry sending it.", onError = {
            mutable.update { if (it.current?.id == conversation.id) it.copy(pending = pending.copy(retry = true)) else it }
        }) { repo ->
            mutable.update { it.copy(pending = pending.copy(retry = false), draft = if (s.pending == null) "" else it.draft) }
            val saved = repo.send(conversation.id, pending)
            mutable.update {
                if (it.current?.id == conversation.id) it.copy(messages = merge(it.messages, listOf(saved)), pending = null) else it
            }
            refresh()
        }
    }

    fun discardPending() { mutable.update { it.copy(pending = null) } }

    fun olderMessages() {
        val s = mutable.value
        val current = s.current ?: return
        val cursor = s.messages.firstOrNull() ?: return
        perform("We couldn’t load earlier messages.") { repo ->
            val page = repo.messages(current.id, cursor)
            mutable.update {
                if (it.current?.id == current.id) it.copy(messages = merge(it.messages, page), moreMessages = page.size == 40) else it
            }
        }
    }

    fun moreInbox() {
        val cursor = mutable.value.inbox.lastOrNull() ?: return
        perform("We couldn’t load more conversations.") { repo ->
            sync.withLock {
                val page = repo.inbox(cursor)
                mutable.update { it.copy(inbox = (it.inbox + page).distinctBy(Conversation::id), moreInbox = page.size == 20) }
            }
        }
    }

    fun openAppointmentForm() { mutable.update { it.copy(appointmentSaved = false) } }

    fun requestAppointment(practice: String, type: ConsultationType, date: String, window: String, notes: String) =
        perform("We couldn’t submit the request. Check that the selected date is within the next year and try again.") { repo ->
            val request = repo.requestAppointment(appointmentId, practice, type, date, window, notes)
            appointmentId = Uuid.random().toString()
            mutable.update { it.copy(appointmentSaved = true, appointments = listOf(request) + it.appointments) }
            refresh()
        }

    fun loadSettings() = perform("We couldn’t load account settings.") { repo ->
        val profile = repo.profile()
        val enabled = repo.pushEnabled()
        mutable.update { it.copy(profile = profile, pushEnabled = enabled) }
    }

    fun requestGuestDeletion() {
        if (!mutable.value.guestSession) return
        updateGuestDeletion("We couldn’t confirm your request. Try again to recover the same receipt.") {
            it.requestGuestDeletion()
        }
    }

    fun checkGuestDeletion(receipt: String) =
        updateGuestDeletion("We couldn’t check the request status. Please try again.") {
            it.guestDeletionStatus(receipt)
        }

    private fun updateGuestDeletion(
        failure: String,
        fetch: suspend (ChambersRepository) -> GuestDeletionRequest?,
    ) {
        val repo = repository ?: return
        if (deletion.value.busy) return
        deletion.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            try {
                val request = withTimeout(15.seconds) { fetch(repo) }
                if (request == null) {
                    deletion.update { it.copy(error = "No request was found for that receipt. Check the receipt and try again.") }
                } else {
                    val saved = runCatching { deletionVault.store(request.receipt) }.isSuccess
                    deletion.value = GuestDeletionUi(request.receipt, request, busy = true, savedOnDevice = saved)
                }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                deletion.update { it.copy(error = failure) }
            } catch (_: Exception) {
                deletion.update { it.copy(error = failure) }
            } finally {
                deletion.update { it.copy(busy = false) }
            }
        }
    }

    fun updateProfile(name: String, phone: String) = perform("We couldn’t save your profile.") { repo ->
        repo.updateProfile(name.trim(), phone.trim())
        mutable.update { it.copy(profile = it.profile?.copy(name = name.trim(), phone = phone.trim()), notice = "Profile saved.") }
    }

    fun changePush(enabled: Boolean, nativeRequest: () -> Unit) =
        perform("We couldn’t update your notification preference.") { repo ->
            repo.setPush(enabled)
            mutable.update { it.copy(pushEnabled = enabled) }
            if (enabled) {
                nativeRequest()
                push.first()?.let { repo.registerPush(it) }
            }
        }

    private fun signOutForClosedEnquiry(repo: ChambersRepository, user: String) {
        if (mutable.value.userId != user || closureSignOut?.isActive == true) return
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                repo.signOut()
            } finally {
                mutable.update { if (it.signedOutForClosure) it.copy(busy = false) else it }
            }
        }
        closureSignOut = job
        mutable.value = ChambersState(configured = true, initialising = false, busy = true, signedOutForClosure = true,
            notice = "Your enquiry has ended. You’ve been signed out.")
        job.start()
        operation?.cancel()
    }

    private suspend fun refreshPrivate(repo: ChambersRepository, user: String) {
        if (mutable.value.userId != user) return
        val session = repo.chatSessionInfo()
        if (mutable.value.userId != user) return
        if (session == null) {
            mutable.value = ChambersState(configured = true, initialising = false,
                notice = "This guest account is no longer available. You can start a new private chat.")
            repo.signOut()
            return
        }
        if (session.signOutRequired) {
            signOutForClosedEnquiry(repo, user)
            return
        }
        if (!session.available && session.guest) {
            mutable.update { it.copy(notice = "This guest session has expired. You can start a new private chat.") }
            repo.signOut()
            return
        }
        mutable.update { it.copy(guestSession = session.guest) }
        // Reconcile all previously loaded pages, including older enquiries closed by staff.
        val previouslyLoaded = mutable.value.inbox.size
        var page = repo.inbox()
        val inbox = page.toMutableList()
        while (page.size == 20 && inbox.size < previouslyLoaded) {
            page = repo.inbox(page.last())
            inbox += page
        }
        val canLoadMore = page.size == 20
        val appointments = repo.appointments()
        val areas = if (mutable.value.areas.isEmpty()) repo.areas() else mutable.value.areas
        mutable.update {
            if (it.userId != user) it else {
                it.copy(inbox = inbox.distinctBy(Conversation::id), inboxLoaded = true,
                    moreInbox = canLoadMore, appointments = appointments, areas = areas, connectionIssue = false)
            }
        }
        openId?.let { refreshConversation(repo, it, user) }
    }

    private suspend fun refreshConversation(repo: ChambersRepository, id: String, user: String) {
        val conversation = repo.conversation(id)
        if (openId != id || mutable.value.userId != user) return
        if (conversation == null || conversation.status == ConversationStatus.CLOSED) {
            if (repo.chatSessionInfo()?.signOutRequired == true) {
                signOutForClosedEnquiry(repo, user)
                return
            }
            if (openId != id || mutable.value.userId != user) return
            mutable.update {
                it.copy(current = null, unavailableConversationId = id, inbox = it.inbox.filterNot { row -> row.id == id },
                    messages = emptyList(), answers = emptyMap(), questions = emptyList(), draft = "", pending = null,
                    moreMessages = false, connectionIssue = false,
                    notice = if (it.current?.id == id) "This enquiry has ended." else "This enquiry is no longer available.")
            }
            return
        }
        if (conversation.status == ConversationStatus.BOT_ACTIVE) {
            val questions = repo.questions()
            val answers = repo.answers(id)
            mutable.update {
                if (openId == id && it.userId == user) it.copy(current = conversation, questions = questions, answers = answers) else it
            }
            return
        }
        val newest = repo.messages(id)
        val previous = mutable.value.messages
        val recovered = mutableListOf<ChatMessage>()
        var page = newest
        // A websocket hint is best-effort. Retrieve a contiguous range if several pages arrived offline.
        while (previous.isNotEmpty() && page.size == 40 && page.none { item -> previous.any { it.id == item.id } } &&
            page.last().createdAt >= previous.last().createdAt
        ) {
            page = repo.messages(id, page.last())
            recovered += page
        }
        mutable.update {
            if (openId != id || it.userId != user) it else it.copy(
                current = conversation, messages = merge(it.messages, newest + recovered),
                moreMessages = if (previous.isEmpty()) newest.size == 40 else it.moreMessages,
                connectionIssue = false,
            )
        }
    }

    fun acknowledge(conversation: String, message: String) {
        if (lastAcknowledged == message || openId != conversation) return
        val repo = repository ?: return
        lastAcknowledged = message
        viewModelScope.launch {
            try {
                repo.markRead(conversation, message)
                mutable.update { s -> s.copy(inbox = s.inbox.map { if (it.id == conversation) it.copy(unread = false) else it }) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (lastAcknowledged == message) lastAcknowledged = null
            }
        }
    }

    private fun perform(message: String, onError: () -> Unit = {}, block: suspend (ChambersRepository) -> Unit) {
        val repo = repository ?: return
        if (operation?.isActive == true || closureSignOut?.isActive == true) return
        val user = mutable.value.userId
        operation = viewModelScope.launch {
            mutable.update { it.copy(busy = true, notice = null) }
            try {
                withTimeout(20.seconds) { block(repo) }
            } catch (e: CancellationException) {
                if (e !is kotlinx.coroutines.TimeoutCancellationException) throw e
                onError()
                mutable.update { if (it.userId == user) it.copy(notice = message) else it }
            } catch (_: Exception) {
                onError()
                mutable.update { if (it.userId == user) it.copy(notice = message) else it }
            } finally {
                if (closureSignOut?.isActive != true) mutable.update { it.copy(busy = false) }
            }
        }
    }

    private fun merge(existing: List<ChatMessage>, incoming: List<ChatMessage>) =
        (existing + incoming).distinctBy(ChatMessage::id).sortedWith(compareBy(ChatMessage::createdAt, ChatMessage::id))
}
