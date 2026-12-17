package com.westminsterchambers.features

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.westminsterchambers.core.navigation.conversationIdPattern
import com.westminsterchambers.domain.ConsultationType
import com.westminsterchambers.domain.GuestDeletionStatus
import kotlin.time.ExperimentalTime
import kotlin.time.Instant

@OptIn(ExperimentalMaterial3Api::class, ExperimentalTime::class)
@Composable
internal fun AppointmentScreen(state: ChambersState, vm: ChambersViewModel, preferred: String?) = Page {
    Heading("Consultation requests", true)
    Text("Choose a preferred date and time window. Chambers will review availability and update your request here.")
    if (state.appointmentSaved) {
        Panel { Text("Your request was submitted. The appointment is awaiting confirmation.") }
        SecondaryAction("Create another request", action = vm::openAppointmentForm)
    } else {
        var area by remember { mutableStateOf(preferred) }
        var type by remember { mutableStateOf(ConsultationType.TELEPHONE) }
        var window by remember { mutableStateOf("MORNING") }
        var date by remember { mutableStateOf("") }
        var notes by remember { mutableStateOf("") }
        var showDate by remember { mutableStateOf(false) }
        val picker = rememberDatePickerState()
        if (showDate) DatePickerDialog(
            onDismissRequest = { showDate = false },
            confirmButton = {
                TextButton({
                    date = picker.selectedDateMillis?.let { Instant.fromEpochMilliseconds(it).toString().take(10) }.orEmpty()
                    showDate = false
                }, enabled = picker.selectedDateMillis != null) { Text("Use date") }
            },
            dismissButton = { TextButton({ showDate = false }) { Text("Cancel") } },
        ) { DatePicker(picker) }

        Heading("Legal service")
        state.areas.forEach { item -> Choice(item.title, item.slug == area) { area = item.slug } }
        Heading("Consultation type")
        ConsultationType.entries.forEach { value -> Choice(value.label, value == type) { type = value } }
        Heading("Preferred date and time")
        SecondaryAction(if (date.isBlank()) "Choose preferred date" else "Preferred date · $date") { showDate = true }
        Choice("Morning", window == "MORNING") { window = "MORNING" }
        Choice("Afternoon", window == "AFTERNOON") { window = "AFTERNOON" }
        Text("Time windows are in UK local time.")
        OutlinedTextField(notes, { notes = it.take(1000) }, Modifier.fillMaxWidth(), label = { Text("Notes (optional)") },
            minLines = 2, supportingText = { Text("${notes.length} / 1,000") })
        val selected = state.areas.firstOrNull { it.slug == area }
        PrimaryAction("Submit consultation request", selected != null && date.isNotBlank() && !state.busy) {
            selected?.let { vm.requestAppointment(it.id, type, date, window, notes) }
        }
    }
    Heading("Your requests")
    if (state.appointments.isEmpty()) Text(if (state.inboxLoaded) "No consultation requests yet." else "Loading your requests…")
    state.appointments.forEach { request ->
        Panel {
            Text(state.areas.firstOrNull { it.id == request.practiceAreaId }?.title ?: "Consultation",
                style = MaterialTheme.typography.titleMedium)
            Text("${request.date} · ${request.window.lowercase()} · ${request.type.label}")
            Text(request.status.label)
        }
    }
}

@Composable
private fun Choice(label: String, selected: Boolean, choose: () -> Unit) {
    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        RadioButton(selected, choose)
        TextButton(choose) { Text(label) }
    }
}

@Composable
internal fun SettingsScreen(
    state: ChambersState,
    vm: ChambersViewModel,
    notifications: () -> Unit,
    versionName: String,
    darkMode: Boolean,
    onDarkModeChanged: (Boolean) -> Unit,
    privacy: () -> Unit,
    contact: () -> Unit,
) = Page {
    Heading("Settings", true)
    Panel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .toggleable(darkMode, role = Role.Switch, onValueChange = onDarkModeChanged),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text("Dark mode", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Switch(checked = darkMode, onCheckedChange = null)
        }
    }
    if (state.userId != null) {
        LaunchedEffect(state.userId) { vm.loadSettings() }
        state.profile?.let { profile ->
            var name by remember(profile) { mutableStateOf(profile.name.orEmpty()) }
            var phone by remember(profile) { mutableStateOf(profile.phone.orEmpty()) }
            Panel {
                Heading("Profile")
                profile.email?.let { Text(it) }
                OutlinedTextField(name, { name = it.take(120) }, Modifier.fillMaxWidth(), label = { Text("Full name") }, singleLine = true)
                OutlinedTextField(phone, { phone = it.take(40) }, Modifier.fillMaxWidth(), label = { Text("Telephone") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), singleLine = true)
                SecondaryAction("Save profile", !state.busy) { vm.updateProfile(name, phone) }
            }
        }
        Panel {
            Heading("Notifications")
            Text("Receive general alerts for replies, representative assignment and consultation updates.")
            if (state.pushEnabled) {
                SecondaryAction("Register this device", !state.busy, notifications)
                SecondaryAction("Disable push notifications", !state.busy) { vm.changePush(false, notifications) }
            } else SecondaryAction("Enable push notifications", !state.busy) { vm.changePush(true, notifications) }
        }
        if (state.guestSession) {
            var confirmEnd by remember { mutableStateOf(false) }
            SecondaryAction("End guest session", !state.busy) { confirmEnd = true }
            if (confirmEnd) AlertDialog(
                onDismissRequest = { confirmEnd = false },
                title = { Text("End guest session?") },
                text = { Text("This device will lose access to your guest conversations.") },
                confirmButton = { TextButton({ confirmEnd = false; vm.signOut() }) { Text("End session") } },
                dismissButton = { TextButton({ confirmEnd = false }) { Text("Keep session") } },
            )
        } else SecondaryAction("Sign out", !state.busy, vm::signOut)
    }
    TextButton(privacy) { Text("Privacy, regulation and complaints") }
    TextButton(contact) { Text("Contact support") }
    if (versionName.isNotEmpty()) {
        Text("Version $versionName", style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
internal fun GuestDeletionPanel(isGuest: Boolean, vm: ChambersViewModel) {
    val state by vm.guestDeletion.collectAsStateWithLifecycle()
    var confirm by remember { mutableStateOf(false) }
    var lookup by remember(state.receipt) { mutableStateOf(state.receipt) }
    Panel {
        Heading("Guest account and data")
        Text("Guest accounts and their app records are scheduled for deletion 90 days after creation. If Chambers needs to retain records for legal reasons, it handles them separately.")
        if (isGuest) {
            SecondaryAction("Delete guest account and data", !state.busy) { confirm = true }
        }
        state.request?.let { request ->
            val detail = when (request.status) {
                GuestDeletionStatus.PENDING -> "Request received. Chambers will review it and normally respond within one month."
                GuestDeletionStatus.DELETED -> "Chambers has confirmed deletion of your guest account and associated data."
                GuestDeletionStatus.LEGAL_RECORDS_RETAINED ->
                    "Chambers has deleted your guest account. Some records have been retained for legal reasons. Contact Chambers with your receipt if you need details."
            }
            Text(detail, modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        }
        if (state.receipt.isNotEmpty()) {
            Text(if (state.savedOnDevice) "Receipt saved on this device. Keep a copy to check the outcome after signing out."
                else "Keep a copy of this receipt. It could not be saved on this device.")
            SelectionContainer { Text(state.receipt) }
        } else if (!isGuest) {
            Text("Enter your receipt to check a deletion request. If you ended your guest session before submitting a request, contact Chambers for help.")
        }
        OutlinedTextField(
            lookup, { lookup = it.trim().take(36) }, Modifier.fillMaxWidth(),
            label = { Text("Deletion receipt") }, singleLine = true, enabled = !state.busy,
        )
        SecondaryAction("Check deletion status", !state.busy && conversationIdPattern.matches(lookup)) {
            vm.checkGuestDeletion(lookup)
        }
        if (state.busy) Text("Contacting Chambers…", modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite })
        state.error?.let { Text(it, color = MaterialTheme.colorScheme.error,
            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
    }
    if (confirm && isGuest) AlertDialog(
        onDismissRequest = { confirm = false },
        title = { Text("Delete your guest account and data?") },
        text = {
            Text("Chambers will review your request and delete your guest account and associated data, including chat history, except where there is a lawful reason to retain records. You can use your receipt to check the outcome after your guest session ends.")
        },
        confirmButton = {
            TextButton({ confirm = false; vm.requestGuestDeletion() }, enabled = !state.busy) {
                Text("Submit deletion request")
            }
        },
        dismissButton = { TextButton({ confirm = false }) { Text("Cancel") } },
    )
}
