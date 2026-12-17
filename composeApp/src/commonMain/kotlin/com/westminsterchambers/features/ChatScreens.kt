package com.westminsterchambers.features

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.westminsterchambers.core.theme.WestminsterSpacing as S
import com.westminsterchambers.domain.*
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
internal fun GuestChatScreen(state: ChambersState, vm: ChambersViewModel, privacy: () -> Unit) = Page {
    Heading("Chat with Chambers", true)
    Text("Start a private guest chat from this device. You can answer a few enquiry questions or ask for a representative.")
    Text("Your device keeps access for up to seven days. Ending the session or clearing app data removes access from this device.")
    if (state.configured) {
        PrimaryAction("Start private chat", !state.busy, vm::startPrivateChat)
    } else {
        Panel { Text("Private chat is unavailable in this build. You can still contact Chambers.") }
    }
    TextButton(privacy) { Text("How the app handles your information") }
}

@Composable
internal fun InboxScreen(state: ChambersState, vm: ChambersViewModel, open: (String) -> Unit, start: () -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        LazyColumn(Modifier.widthIn(max = S.ContentWidth).fillMaxWidth(),
            contentPadding = PaddingValues(S.Gutter), verticalArrangement = Arrangement.spacedBy(S.Gap)) {
            item {
                Heading("Conversations", true)
                Spacer(Modifier.height(12.dp))
                PrimaryAction("Start an Enquiry", !state.busy, start)
            }
            if (!state.inboxLoaded) {
                item {
                    if (!state.connectionIssue) CircularProgressIndicator(Modifier.size(26.dp))
                    else SecondaryAction("Try again", action = vm::refresh)
                }
            } else if (state.inbox.isEmpty()) {
                item { Text("You have not started any conversations yet.") }
            }
            items(state.inbox, key = Conversation::id) { c ->
                ElevatedCard({ open(c.id) }, Modifier.fillMaxWidth(),
                    colors = CardDefaults.elevatedCardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(c.subject, style = MaterialTheme.typography.titleMedium)
                        Text(c.status.label + if (c.unread) " · New reply" else "", color = MaterialTheme.colorScheme.primary)
                        c.preview?.let { Text(it, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis) }
                        Text(utcLabel(c.updatedAt), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            if (state.moreInbox) item { SecondaryAction("Load more conversations", !state.busy, vm::moreInbox) }
        }
    }
}

@Composable
internal fun EnquiryWelcome(
    state: ChambersState,
    preferred: String?,
    start: () -> Unit,
    representative: () -> Unit,
) = Page {
    Heading("Chat with Chambers", true)
    Bubble("Virtual enquiry assistant",
        "Welcome to Westminster Chambers. I’m the virtual enquiry assistant. I’ll ask a few questions to help direct your enquiry to the appropriate member of our team.", false)
    Text("The assistant collects enquiries and helps you find services. Ask a representative for legal advice.")
    preferred?.let { slug -> state.areas.firstOrNull { it.slug == slug }?.let { Text("Selected service · ${it.title}") } }
    PrimaryAction("Start Enquiry", !state.busy, start)
    SecondaryAction("Speak to a Representative", !state.busy, representative)
}

private data class EnquiryArea(val slug: String, val title: String, val description: String)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun EnquiryDetails(state: ChambersState, preferred: String?, proceed: (String, String) -> Unit) = Page {
    var name by remember { mutableStateOf("") }
    var selectedSlug by remember(preferred) { mutableStateOf(preferred) }
    var expanded by remember { mutableStateOf(false) }
    val choices = state.areas.map {
        val title = when (it.slug) {
            "family" -> "Family"
            "children" -> "Children"
            "immigration" -> "Immigration"
            else -> it.title
        }
        EnquiryArea(it.slug, title, it.description)
    } + EnquiryArea("other", "Other / General enquiry", "Choose this if you’re unsure which service you need.")
    val selected = choices.firstOrNull { it.slug == selectedSlug }

    Heading("Start an enquiry", large = true)
    OutlinedTextField(
        value = name, onValueChange = { name = it.take(100) }, modifier = Modifier.fillMaxWidth(),
        label = { Text("Your name") }, singleLine = true,
    )
    ExposedDropdownMenuBox(expanded, { expanded = it }) {
        OutlinedTextField(
            value = selected?.title.orEmpty(), onValueChange = {}, modifier = Modifier.fillMaxWidth()
                .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
            label = { Text("Practice area") }, readOnly = true, singleLine = true,
            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
        )
        ExposedDropdownMenu(expanded, { expanded = false }) {
            choices.forEach { choice ->
                DropdownMenuItem(text = { Text(choice.title) }, onClick = {
                    selectedSlug = choice.slug
                    expanded = false
                })
            }
        }
    }
    selected?.let { Text(it.description, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    PrimaryAction("Continue", name.isNotBlank() && selected != null && !state.busy) {
        selected?.let { proceed(name.trim(), it.slug) }
    }
}

@Composable
internal fun ConversationScreen(state: ChambersState, vm: ChambersViewModel, id: String) {
    val conversation = state.current?.takeIf { it.id == id }
    if (conversation == null) {
        Page {
            Heading("Conversation")
            if (state.connectionIssue) {
                Text("We couldn’t load this conversation. Verify that you’re signed in with the account that started it.")
                SecondaryAction("Try again", action = vm::refresh)
            } else CircularProgressIndicator(Modifier.size(26.dp))
        }
        return
    }
    if (conversation.status == ConversationStatus.BOT_ACTIVE) EnquiryScreen(state, vm)
    else LiveScreen(conversation, state, vm)
}

@Composable
private fun EnquiryScreen(state: ChambersState, vm: ChambersViewModel) = Page {
    Heading("Virtual enquiry assistant", true)
    Text("Please avoid sharing highly sensitive personal information at this stage.")
    var editing by remember(state.current?.id) { mutableStateOf<String?>(null) }
    val question = state.questions.firstOrNull { it.id == editing } ?: nextQuestion(state.questions, state.answers)
    val answered = state.questions.filter { it.id in state.answers }
    answered.forEach { q ->
        val answer = state.answers.getValue(q.id)
        val label = if (q.type == QuestionType.CATEGORY) state.areas.firstOrNull { it.slug == answer }?.title ?: "Other / General enquiry" else answer
        Bubble("Virtual enquiry assistant", q.text, false)
        Bubble("Your answer", label, true)
        TextButton({ editing = q.id }, enabled = !state.busy) { Text("Edit answer") }
    }
    when {
        state.questions.isEmpty() -> Text("The enquiry questions are unavailable. You can still request a representative.")
        question == null -> {
            Heading("Review your enquiry")
            Text("Check your answers above before sending them to Chambers.")
            PrimaryAction("Submit Enquiry and Contact an Agent", !state.busy) { vm.handover(false) }
        }
        else -> key(question.id) {
            Bubble("Virtual enquiry assistant", question.text, false)
            when (question.type) {
                QuestionType.CATEGORY -> {
                    state.areas.forEach { area ->
                        SecondaryAction(area.title, !state.busy) { vm.saveAnswer(question, area.slug); editing = null }
                    }
                    SecondaryAction("Other / General enquiry", !state.busy) { vm.saveAnswer(question, "other"); editing = null }
                }
                QuestionType.CHOICE -> question.options.forEach { option ->
                    SecondaryAction(option, !state.busy) { vm.saveAnswer(question, option); editing = null }
                }
                QuestionType.TEXT -> {
                    var text by remember { mutableStateOf(state.answers[question.id].orEmpty()) }
                    OutlinedTextField(text, { text = it.take(1000) }, Modifier.fillMaxWidth(),
                        label = { Text("Brief description") }, minLines = 3, maxLines = 6,
                        supportingText = { Text("${text.length} / 1,000") })
                    PrimaryAction("Save and continue", text.isNotBlank() && !state.busy) { vm.saveAnswer(question, text); editing = null }
                }
            }
            if (editing != null) TextButton({ editing = null }) { Text("Cancel edit") }
        }
    }
    TextButton({ vm.handover(true) }, enabled = !state.busy) { Text("Speak to a Representative") }
}

@Composable
private fun LiveScreen(conversation: Conversation, state: ChambersState, vm: ChambersViewModel) {
    val list = rememberLazyListState()
    val newest = state.messages.lastOrNull()
    val pinToBottom by remember {
        derivedStateOf { !list.canScrollForward }
    }
    var hadMessages by remember(conversation.id) { mutableStateOf(false) }
    val currentNewest by rememberUpdatedState(newest)
    LaunchedEffect(conversation.id, newest?.id, state.pending?.id) {
        if ((pinToBottom || !hadMessages) && list.layoutInfo.totalItemsCount > 0) {
            list.scrollToItem(list.layoutInfo.totalItemsCount - 1)
        }
        if (newest != null) hadMessages = true
    }
    LaunchedEffect(conversation.id, state.connectionIssue) {
        snapshotFlow {
            currentNewest?.id?.takeIf { id -> list.layoutInfo.visibleItemsInfo.any { it.key == id } }
        }.distinctUntilChanged().collect { id -> if (id != null) vm.acknowledge(conversation.id, id) }
    }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = S.ContentWidth).fillMaxSize().padding(horizontal = S.Gutter)) {
            Column(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Heading(conversation.subject)
                Text(conversation.representative ?: "Westminster Chambers", style = MaterialTheme.typography.titleMedium)
                Text(conversation.status.detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list, contentPadding = PaddingValues(vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (state.moreMessages) item("history") { SecondaryAction("Load earlier messages", !state.busy, vm::olderMessages) }
                if (state.messages.isEmpty()) item("empty") { Text("Messages from Chambers will appear here.") }
                items(state.messages, key = ChatMessage::id) { message ->
                    val name = when (message.sender) {
                        Sender.CLIENT -> "You"
                        Sender.EMPLOYEE -> "Chambers representative"
                        Sender.SYSTEM -> "Conversation update"
                        Sender.BOT -> "Virtual enquiry assistant"
                    }
                    Bubble(name, message.body, message.sender == Sender.CLIENT, utcLabel(message.createdAt))
                }
                state.pending?.let { pending ->
                    item("pending") {
                        Bubble("You", pending.text, true, if (pending.retry) "Awaiting acknowledgement" else "Sending")
                        if (pending.retry) {
                            Row {
                                TextButton(vm::send, enabled = !state.busy && conversation.status.canSend) { Text("Retry") }
                                TextButton(vm::discardPending, enabled = !state.busy) { Text("Remove from outbox") }
                            }
                        }
                    }
                }
            }
            if (conversation.status.canSend) {
                OutlinedTextField(state.draft, vm::editDraft, Modifier.fillMaxWidth(), label = { Text("Message") },
                    minLines = 1, maxLines = 5, supportingText = { Text("${state.draft.length} / 4,000") })
                PrimaryAction("Send message", state.draft.isNotBlank() && state.pending == null && !state.busy, vm::send)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun Bubble(sender: String, body: String, isClient: Boolean, detail: String? = null) {
    Box(Modifier.fillMaxWidth(), contentAlignment = if (isClient) Alignment.CenterEnd else Alignment.CenterStart) {
        val colours = MaterialTheme.colorScheme
        val background = if (isClient) colours.primaryContainer else colours.surfaceVariant
        Column(Modifier.fillMaxWidth(.87f).background(background, MaterialTheme.shapes.medium)
            .padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(sender, style = MaterialTheme.typography.labelMedium, color = colours.primary)
            Text(body, style = MaterialTheme.typography.bodyMedium)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = colours.onSurfaceVariant) }
        }
    }
}

private fun utcLabel(iso: String): String =
    if (iso.length >= 16) "${iso.take(10)} · ${iso.substring(11, 16)} UTC" else iso
