package com.westminsterchambers.features

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.westminsterchambers.data.PublicContent
import com.westminsterchambers.domain.ConsultationType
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
internal fun SettingsScreen(state: ChambersState, vm: ChambersViewModel, notifications: () -> Unit,
                            versionName: String, privacy: () -> Unit, contact: () -> Unit) = Page {
    Heading("Settings", true)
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
    ExternalLink("Request account closure or access to personal data", "mailto:${PublicContent.email}?subject=Account%20and%20personal%20data%20request")
    if (versionName.isNotEmpty()) {
        Text("Version $versionName", style = MaterialTheme.typography.bodySmall)
    }
}
