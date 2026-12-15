package com.westminsterchambers.features

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.ExposedDropdownMenuAnchorType
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.westminsterchambers.core.theme.WestminsterColours as C
import com.westminsterchambers.data.PublicContent
import androidx.compose.runtime.rememberCoroutineScope
import com.westminsterchambers.domain.ConsultationEnquiry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

private val consultationAreas = PublicContent.services.map { it.slug to it.title } + ("other" to "Other enquiry")
private val emailPattern = Regex("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")

@OptIn(ExperimentalMaterial3Api::class, ExperimentalUuidApi::class)
@Composable
internal fun ConsultationRequestScreen(
    preferred: String?,
    configured: Boolean,
    submit: suspend (ConsultationEnquiry) -> Int,
) = Page {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf("") }
    var phone by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var practice by remember(preferred) { mutableStateOf(consultationAreas.firstOrNull { it.first == preferred }) }
    var menuOpen by remember { mutableStateOf(false) }
    var attempted by remember { mutableStateOf(false) }
    var sending by remember { mutableStateOf(false) }
    var accepted by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var previous by remember { mutableStateOf<ConsultationEnquiry?>(null) }

    val invalidName = attempted && name.isBlank()
    val validPhone = Regex("^[+0-9 ()\\-.]{7,40}$").matches(phone.trim()) && phone.count(Char::isDigit) >= 7
    val invalidPhone = attempted && !validPhone
    val invalidEmail = attempted && !emailPattern.matches(email.trim())
    val missingPractice = attempted && practice == null
    val missingMessage = attempted && message.isBlank()

    Heading("Request a consultation", large = true)
    if (accepted) {
        Panel {
            Heading("Request sent")
            Text("The clerks will contact you to discuss availability.")
        }
        return@Page
    }
    Text("Tell the clerks how Chambers can help. They’ll contact you to discuss your request.")
    Text("Please keep your message brief and avoid including sensitive documents or personal details.")

    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = C.Link, onPrimary = C.White, onSurface = C.White, onSurfaceVariant = C.White,
            error = androidx.compose.ui.graphics.Color(0xFFFFB4AB),
        ),
        typography = MaterialTheme.typography,
        shapes = MaterialTheme.shapes,
    ) {
        Column(
            Modifier.fillMaxWidth().background(C.SecondaryText, MaterialTheme.shapes.medium).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading("Get in touch")
            val fields = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = C.White, unfocusedContainerColor = C.White,
                errorContainerColor = C.White,
                focusedTextColor = C.Text, unfocusedTextColor = C.Text, errorTextColor = C.Text,
                focusedLabelColor = C.Link, unfocusedLabelColor = C.SecondaryText, errorLabelColor = C.SecondaryText,
                focusedTrailingIconColor = C.Link, unfocusedTrailingIconColor = C.SecondaryText,
                focusedBorderColor = C.Blue, unfocusedBorderColor = C.Border,
            )
            OutlinedTextField(name, { name = it.take(120) }, Modifier.fillMaxWidth(),
                label = { Text("Name") }, singleLine = true, colors = fields, isError = invalidName,
                supportingText = if (invalidName) {{ Text("Enter your name.") }} else null)
            OutlinedTextField(phone, { phone = it.take(40) }, Modifier.fillMaxWidth(),
                label = { Text("Phone") }, singleLine = true, colors = fields, isError = invalidPhone,
                supportingText = if (invalidPhone) {{ Text("Enter a valid phone number.") }} else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone))
            OutlinedTextField(email, { email = it.take(254) }, Modifier.fillMaxWidth(),
                label = { Text("Email") }, singleLine = true, colors = fields, isError = invalidEmail,
                supportingText = if (invalidEmail) {{ Text("Enter a valid email address.") }} else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
            ExposedDropdownMenuBox(menuOpen, { menuOpen = it }) {
                OutlinedTextField(practice?.second.orEmpty(), {}, Modifier.fillMaxWidth()
                    .menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable), readOnly = true, singleLine = true,
                    label = { Text("Practice area") }, colors = fields, isError = missingPractice,
                    supportingText = if (missingPractice) {{ Text("Choose a practice area.") }} else null,
                    trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(menuOpen) })
                ExposedDropdownMenu(menuOpen, { menuOpen = false },
                    containerColor = C.White) {
                    consultationAreas.forEach { area ->
                        DropdownMenuItem(text = { Text(area.second, color = C.Navy) }, onClick = {
                            practice = area
                            menuOpen = false
                        })
                    }
                }
            }
            OutlinedTextField(message, { message = it.take(1000) }, Modifier.fillMaxWidth(),
                label = { Text("Message") }, minLines = 4, maxLines = 8, colors = fields, isError = missingMessage,
                supportingText = { Text(if (missingMessage) "Enter a short message." else "${message.length} / 1,000") })
            PrimaryAction(if (sending) "Sending request…" else "Send consultation request", configured && !sending) {
                attempted = true
                error = null
                val area = practice
                if (area != null && name.isNotBlank() && validPhone && emailPattern.matches(email.trim()) && message.isNotBlank()) {
                    val draft = ConsultationEnquiry(Uuid.random().toString(), name.trim(), phone.trim(),
                        email.trim(), area.first, message.trim())
                    val request = previous?.takeIf { it.copy(id = draft.id) == draft } ?: draft
                    previous = request
                    sending = true
                    scope.launch {
                        try {
                            val response = submit(request)
                            if (response == 200) {
                                accepted = true
                                previous = null
                                name = ""
                                phone = ""
                                email = ""
                                message = ""
                            } else {
                                error = when (response) {
                                    400 -> "Review your details and try again."
                                    429 -> "Please wait before sending another request."
                                    503 -> "In-app delivery is temporarily unavailable. You can try again or contact Chambers."
                                    else -> "We couldn’t send your request. Please try again."
                                }
                            }
                        } catch (e: CancellationException) {
                            if (e !is TimeoutCancellationException) throw e
                            error = "We couldn’t confirm delivery. Try again with the same details."
                        } catch (_: Exception) {
                            error = "We couldn’t send your request. Check your connection and try again."
                        } finally {
                            sending = false
                        }
                    }
                }
            }
            Text("An appointment is confirmed when Chambers contacts you.")
        }
    }
    if (!configured) Text("In-app delivery is unavailable in this build.")
    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
    ExternalLink("Use the Chambers website form", "${PublicContent.website}/contact-us/#:~:text=GET%20IN%20TOUCH")
}
