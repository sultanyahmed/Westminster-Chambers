package com.westminsterchambers.data

import com.westminsterchambers.core.security.SessionVault
import com.westminsterchambers.core.security.VaultSessionManager
import com.westminsterchambers.domain.*
import io.github.jan.supabase.SupabaseClient
import io.github.jan.supabase.auth.Auth
import io.github.jan.supabase.auth.auth
import io.github.jan.supabase.createSupabaseClient
import io.github.jan.supabase.postgrest.Postgrest
import io.github.jan.supabase.postgrest.from
import io.github.jan.supabase.postgrest.postgrest
import io.github.jan.supabase.postgrest.query.Order
import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import io.github.jan.supabase.realtime.realtime
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

internal class ChambersRepository(
    private val client: SupabaseClient,
    private val url: String,
    private val publishableKey: String,
) {
    val sessions = client.auth.sessionStatus
    private val guestSignIn = Mutex()
    private val consultationTransport = HttpClient()

    suspend fun ensureChatSession() = guestSignIn.withLock {
        if (client.auth.currentSessionOrNull() == null) client.auth.signInAnonymously()
    }

    suspend fun chatSessionInfo() = rpc("chat_session_info").decodeAs<ChatSessionInfo?>()

    suspend fun requestGuestDeletion() = rpc("request_guest_deletion").decodeAs<GuestDeletionRequest>()

    suspend fun guestDeletionStatus(receipt: String) =
        rpc("guest_deletion_status", "p_receipt" to receipt).decodeAs<GuestDeletionRequest?>()

    suspend fun submitConsultation(request: ConsultationEnquiry): Int {
        ensureChatSession()
        val token = checkNotNull(client.auth.currentAccessTokenOrNull())
        val response = consultationTransport.post("${url.trimEnd('/')}/functions/v1/submit-consultation") {
            header("Authorization", "Bearer $token")
            header("apikey", publishableKey)
            contentType(ContentType.Application.Json)
            setBody(Json.encodeToString(request))
        }
        return response.status.value
    }

    suspend fun signOut(): Boolean {
        var revoked = false
        try {
            withTimeoutOrNull(5_000) {
                try {
                    rpc("revoke_push_session")
                } catch (e: kotlin.coroutines.cancellation.CancellationException) {
                    throw e
                } catch (_: Exception) {
                    // Server-side sign-out still invalidates this session's push registration.
                }
            }
            revoked = withTimeoutOrNull(8_000) {
                client.auth.signOut()
                true
            } == true
        } catch (e: kotlin.coroutines.cancellation.CancellationException) {
            throw e
        } catch (_: Exception) {
            // Unreachable Auth endpoint. Remove the local session below.
        } finally {
            if (!revoked) withContext(NonCancellable) { client.auth.clearSession() }
        }
        return revoked
    }

    suspend fun areas() = client.from("practice_areas").select { order("display_order", Order.ASCENDING) }
        .decodeList<PracticeArea>()
    suspend fun questions() = client.from("chatbot_questions").select {
        filter { eq("enabled", true) }
        order("display_order", Order.ASCENDING)
    }.decodeList<ChatbotQuestion>()
    suspend fun answers(conversation: String) = client.from("chatbot_answers").select {
        filter { eq("conversation_id", conversation) }
    }.decodeList<ChatbotAnswer>().associate { it.questionId to it.answer.content }
    suspend fun conversation(id: String) = client.from("conversations").select {
        filter { eq("id", id) }
    }.decodeSingleOrNull<Conversation>()
    suspend fun inbox(cursor: Conversation? = null) = rpc(
        "conversation_inbox", "p_before_time" to cursor?.updatedAt, "p_before_id" to cursor?.id
    ).decodeList<Conversation>()
    suspend fun messages(conversation: String, cursor: ChatMessage? = null) = rpc(
        "message_page", "p_conversation" to conversation,
        "p_before_time" to cursor?.createdAt, "p_before_id" to cursor?.id
    ).decodeList<ChatMessage>()
    suspend fun start(id: String) = rpc("create_conversation", "p_id" to id).decodeAs<Conversation>()
    suspend fun startNamedEnquiry(id: String, name: String, practice: String) =
        rpc("start_named_enquiry", "p_id" to id, "p_name" to name, "p_practice" to practice)
            .decodeAs<Conversation>()
    suspend fun answer(conversation: String, question: String, answer: String) {
        rpc("submit_chatbot_answer", "p_conversation" to conversation, "p_question" to question, "p_answer" to answer)
    }
    suspend fun handover(conversation: String, immediate: Boolean) =
        rpc("request_agent_handover", "p_conversation" to conversation, "p_immediate" to immediate)
            .decodeAs<Conversation>()
    suspend fun send(conversation: String, pending: PendingMessage) =
        rpc("send_client_message", "p_conversation" to conversation, "p_message" to pending.id, "p_body" to pending.text)
            .decodeAs<ChatMessage>()
    suspend fun markRead(conversation: String, message: String) {
        rpc("mark_conversation_read", "p_conversation" to conversation, "p_message" to message)
    }

    suspend fun appointments() = client.from("appointment_requests").select {
        order("created_at", Order.DESCENDING)
        limit(100)
    }.decodeList<Appointment>()
    suspend fun requestAppointment(id: String, practice: String, type: ConsultationType, date: String, window: String, notes: String) =
        rpc("create_appointment_request", "p_id" to id, "p_practice" to practice, "p_type" to type.name,
            "p_date" to date, "p_window" to window, "p_notes" to notes).decodeAs<Appointment>()
    suspend fun profile() = client.from("profiles").select().decodeSingle<Profile>()
    suspend fun updateProfile(name: String, phone: String) {
        rpc("update_profile", "p_name" to name, "p_phone" to phone)
    }
    suspend fun pushEnabled() =
        client.from("notification_preferences").select().decodeList<NotificationPreference>().firstOrNull()?.enabled == true
    suspend fun setPush(enabled: Boolean) { rpc("set_notification_preference", "p_enabled" to enabled) }
    suspend fun registerPush(registration: PushRegistration) {
        rpc("register_push_device", "p_platform" to registration.platform, "p_token" to registration.token)
    }

    fun watch(user: String) = callbackFlow {
        val channel = client.channel("client:$user") { isPrivate = true }
        val hints = launch { channel.broadcastFlow<JsonObject>("changed").collect { trySend(Unit) } }
        val statuses = launch {
            channel.status.collect { if (it == RealtimeChannel.Status.SUBSCRIBED) trySend(Unit) }
        }
        try {
            channel.subscribe()
            awaitClose { hints.cancel(); statuses.cancel() }
        } finally {
            withContext(NonCancellable) {
                try { client.realtime.removeChannel(channel) } catch (_: Exception) { /* Session may have ended. */ }
            }
        }
    }

    private suspend fun rpc(name: String, vararg params: Pair<String, Any?>) =
        client.postgrest.rpc(name, JsonObject(params.mapNotNull { (key, value) ->
            when (value) {
                is String -> key to JsonPrimitive(value)
                is Boolean -> key to JsonPrimitive(value)
                null -> null
                else -> error("Unsupported RPC argument")
            }
        }.toMap()))
}

internal fun createRepository(url: String, key: String, vault: SessionVault): ChambersRepository? {
    if (!url.startsWith("https://") || !key.startsWith("sb_publishable_")) return null
    return ChambersRepository(createSupabaseClient(url, key) {
        install(Auth) { sessionManager = VaultSessionManager(vault) }
        install(Postgrest)
        install(Realtime)
    }, url, key)
}
