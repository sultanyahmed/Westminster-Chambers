package com.westminsterchambers.features

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.westminsterchambers.data.PublicContent

private const val formUrl = "${PublicContent.website}/contact-us/#form-field-name"

// Apply the app's required fields to the existing form. The website still owns validation,
// its CAPTCHA, submission and the response shown to the visitor.
private val requiredFieldsScript = """
    (() => {
      if (location.origin !== 'https://westminsterchambers.com' ||
          location.pathname.replace(/\/$/, '') !== '/contact-us') return;
      const name = document.getElementById('form-field-name');
      if (!name || !name.form) return;
      const phone = name.form.querySelector('#form-field-field_f8af202');
      const message = name.form.querySelector('#form-field-message');
      name.required = true;
      if (phone) {
        phone.required = true;
        phone.type = 'tel';
      }
      if (message) message.required = true;
    })();
""".trimIndent()

@Composable
internal fun ConsultationRequestScreen(
    preferred: String?,
    openForm: (String, String) -> Boolean,
) = Page {
    var opened by rememberSaveable { mutableStateOf(false) }
    var failed by rememberSaveable { mutableStateOf(false) }
    fun launchForm() {
        opened = true
        failed = !openForm(formUrl, requiredFieldsScript)
    }
    LaunchedEffect(Unit) { if (!opened) launchForm() }

    Heading("Request a consultation", large = true)
    Text("Use the official Westminster Chambers form to contact the clerks. Chambers will contact you to discuss availability.")
    PublicContent.services.firstOrNull { it.slug == preferred }?.let {
        Text("Select ${it.title} in the form.", style = MaterialTheme.typography.titleMedium)
    }
    PrimaryAction("Open consultation form", action = ::launchForm)
    if (failed) {
        Text("The consultation form could not be opened.", color = MaterialTheme.colorScheme.error)
        ExternalLink("Open the Chambers website", formUrl)
    }
}
