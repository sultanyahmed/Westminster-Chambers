package com.westminsterchambers.features

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.westminsterchambers.core.theme.WestminsterColours as C
import com.westminsterchambers.core.theme.WestminsterSpacing as S
import com.westminsterchambers.data.PublicContent
import com.westminsterchambers.data.ServiceInfo
import com.westminsterchambers.resources.*
import org.jetbrains.compose.resources.painterResource

@Composable
internal fun Page(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = S.ContentWidth).fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(horizontal = S.Gutter, vertical = S.Section),
            verticalArrangement = Arrangement.spacedBy(S.Gap),
            content = content,
        )
    }
}

@Composable
internal fun Heading(text: String, large: Boolean = false) {
    Text(text, style = if (large) MaterialTheme.typography.headlineLarge else MaterialTheme.typography.headlineSmall,
        modifier = Modifier.semantics { heading() })
}

@Composable
internal fun BrandLogo(modifier: Modifier = Modifier) {
    val logoBackground = if (MaterialTheme.colorScheme.surface.luminance() < 0.5f) {
        Modifier.background(C.White, MaterialTheme.shapes.small).padding(6.dp)
    } else Modifier
    Image(painterResource(Res.drawable.chambers_logo), "Westminster Chambers Barrister",
        modifier.widthIn(max = 260.dp).then(logoBackground).aspectRatio(592f / 123f), contentScale = ContentScale.Fit)
}

@Composable
internal fun PrimaryAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    Button(action, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = enabled,
        shape = MaterialTheme.shapes.small) { Text(label) }
}

@Composable
internal fun SecondaryAction(label: String, enabled: Boolean = true, action: () -> Unit) {
    OutlinedButton(action, Modifier.fillMaxWidth().heightIn(min = 50.dp), enabled = enabled,
        shape = MaterialTheme.shapes.small) { Text(label) }
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceVariant, MaterialTheme.shapes.medium)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
}

@Composable
internal fun HomeScreen(openService: (String) -> Unit, browse: () -> Unit, about: () -> Unit,
                        assistance: () -> Unit, chat: () -> Unit, contact: () -> Unit, instruct: () -> Unit,
                        privacy: () -> Unit) = Page {
    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.large).background(C.Navy)) {
        Image(painterResource(Res.drawable.chambers_hero), null,
            Modifier.fillMaxWidth().heightIn(min = 120.dp).aspectRatio(2.9f), contentScale = ContentScale.Crop)
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Legal advice and representation", style = MaterialTheme.typography.headlineLarge, color = C.White,
                modifier = Modifier.semantics { heading() })
            Text("A London barristers’ practice advising and representing clients in courts and tribunals across England and Wales.",
                style = MaterialTheme.typography.bodyLarge, color = C.White)
            PrimaryAction("Request Legal Assistance", action = assistance)
            OutlinedButton(chat, Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = MaterialTheme.shapes.small, border = androidx.compose.foundation.BorderStroke(1.dp, C.Blue),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = C.White)) { Text("Chat with Chambers") }
        }
    }
    Spacer(Modifier.height(8.dp))
    Heading("Practice areas")
    PublicContent.services.forEach { ServiceCard(it) { openService(it.slug) } }
    SecondaryAction("Browse legal services", action = browse)
    Spacer(Modifier.height(8.dp))
    Panel {
        Heading("Why Westminster Chambers")
        Text("Established in 2014, Westminster Chambers is regulated by the Bar Standards Board. Barrister Ahmed Malik leads the practice and accepts Public Access instructions where appropriate.")
        TextButton(about) { Text("About Westminster Chambers") }
    }
    Panel {
        Heading("Working with Chambers")
        Text("Find out how to instruct us and what to expect during your legal matter.")
        SecondaryAction("How to instruct us", action = instruct)
    }
    Panel {
        Heading("Contact the clerks")
        Text(PublicContent.phones.first().first)
        Text(PublicContent.email)
        TextButton(contact) { Text("Contact and directions") }
    }
    TextButton(privacy) { Text("Privacy, regulation and complaints") }
}

@Composable
internal fun ServicesScreen(
    open: (String) -> Unit,
    otherEnquiry: () -> Unit,
    instruct: () -> Unit,
    fees: () -> Unit,
) = Page {
    Heading("Legal Services", large = true)
    Text("Explore Westminster Chambers’ main practice areas.")
    PublicContent.services.forEach { ServiceCard(it) { open(it.slug) } }
    Panel {
        Heading("Other legal work")
        Text("Ahmed Malik also advises and represents clients in other common law matters, including wills, inheritance claims and probate disputes. He assists with both disputed and non-disputed probate work.")
        Text("For civil and commercial disputes, he can represent clients in mediation and advise on negotiation.")
        SecondaryAction("Ask about other legal work", action = otherEnquiry)
    }
    Heading("Before you instruct us")
    SecondaryAction("How to instruct us", action = instruct)
    SecondaryAction("Fees and Public Access", action = fees)
    Heading("Common questions")
    PublicContent.questions.forEach { (question, answer) ->
        ExpandableInformation(question) { Text(answer) }
    }
    ExternalLink("Legal services on the Chambers website", "${PublicContent.website}/our-services/")
}

private fun serviceIcon(slug: String): ImageVector = when (slug) {
    "family" -> Icons.Filled.FavoriteBorder
    "children" -> Icons.Filled.Person
    "property-trusts" -> Icons.Filled.Home
    else -> Icons.Filled.Place
}

@Composable
private fun ServiceCard(service: ServiceInfo, action: () -> Unit) {
    val shape = MaterialTheme.shapes.medium
    Row(Modifier.fillMaxWidth().clip(shape).background(MaterialTheme.colorScheme.surfaceVariant)
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
        .clickable(role = Role.Button, onClick = action).testTag("service-${service.slug}").padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).background(MaterialTheme.colorScheme.primaryContainer, MaterialTheme.shapes.small),
            contentAlignment = Alignment.Center) {
            Icon(serviceIcon(service.slug), null, tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(service.title, style = MaterialTheme.typography.titleMedium)
            Text(service.introduction, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.primary)
    }
}

@Composable
internal fun ServiceScreen(service: ServiceInfo, book: () -> Unit, talk: () -> Unit) = Page {
    Icon(serviceIcon(service.slug), null, Modifier.size(40.dp), tint = MaterialTheme.colorScheme.primary)
    Heading(service.title, large = true)
    Text(service.introduction, style = MaterialTheme.typography.bodyLarge)
    Panel {
        Heading("Areas of assistance")
        service.assistance.forEach { Text("•  $it") }
    }
    PrimaryAction("Request Consultation", action = book)
    SecondaryAction("Speak to Chambers", action = talk)
    Heading("Common questions")
    service.questions.forEach { (question, answer) ->
        ExpandableInformation(question) { Text(answer) }
    }
}

@Composable
internal fun AboutScreen(
    book: () -> Unit,
    instruct: () -> Unit,
    approach: () -> Unit,
    regulation: () -> Unit,
) = Page {
    Heading("About Westminster Chambers", large = true)
    Text(PublicContent.companyName, style = MaterialTheme.typography.titleMedium)
    Text("Practising as ‘${PublicContent.tradingName}’")
    Text("Established in 2014 by Ahmed Malik, Westminster Chambers is a specialist barristers’ practice regulated by the Bar Standards Board. Its work centres on civil litigation, including family and children law, property and trusts, immigration and other common law matters.")
    Text("Ahmed Malik leads the practice. He handles work personally or supervises it directly, supported by qualified lawyers and experienced administrative staff.")
    Panel {
        Heading("Our aim")
        Text("We aim to help clients understand their legal options and provide practical advice, clear strategy and effective representation.")
        SecondaryAction("Our approach to representation", action = approach)
    }
    Panel {
        Heading("Ahmed Malik")
        Image(painterResource(Res.drawable.ahmed_malik), "Barrister Ahmed Malik",
            Modifier.widthIn(max = 220.dp).fillMaxWidth().aspectRatio(1f)
                .clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Fit)
        Text("Barrister and Head of Practice", style = MaterialTheme.typography.titleMedium)
        Text("Ahmed appears regularly before courts and tribunals across England and Wales. He began practising as a solicitor in 1998, was called to the Bar in 2008 and has practised full-time as a barrister since 2010.")
        Text("He is authorised for Public Access work and to conduct litigation. Chambers says he may accept instructions at reduced fees for people of moderate means where appropriate.")
        Text("He is a qualified civil and commercial mediator and a member of the Family Law Bar Association (FLBA) and the Chartered Institute of Arbitrators.")
        Text("Languages spoken", style = MaterialTheme.typography.titleMedium)
        Text("Arabic, Bengali, English, Hindi and Urdu")
        ExternalLink("Ahmed Malik’s entry on the Barristers’ Register", PublicContent.barristerRegister)
    }
    PrimaryAction("Request a free initial consultation", action = book)
    SecondaryAction("How to instruct us", action = instruct)
    SecondaryAction("Regulatory information", action = regulation)
    ExternalLink("Read the Chambers factsheet (PDF)", PublicContent.factsheet)
    ExternalLink("About Us on the Chambers website", "${PublicContent.website}/about-us/")
}

@Composable
internal fun ContactScreen(
    book: () -> Unit,
    chat: () -> Unit,
    about: () -> Unit,
    complaints: () -> Unit,
    directions: (String) -> Boolean,
) = Page {
    Heading("Contact Westminster Chambers", true)
    Text("Contact the clerks about an enquiry, a fee quote or a consultation. A short outline of the matter and the help you need will help us respond.")
    Panel {
        Heading("Telephone and email")
        PublicContent.phones.forEach { (label, number) -> ExternalLink(label, "tel:$number") }
        EmailLink(PublicContent.email, "mailto:${PublicContent.email}", book)
    }
    PublicContent.addresses.forEachIndexed { index, address ->
        var issue by remember { mutableStateOf(false) }
        Panel {
            Text(address, style = MaterialTheme.typography.titleMedium)
            TextButton(
                { issue = !directions(address) },
                Modifier.testTag("directions-$index").semantics { contentDescription = "Directions to $address" },
            ) { Text("Directions") }
            if (issue) Text("Your device could not open directions.")
        }
    }
    Panel {
        Heading("Office hours")
        InformationRows(PublicContent.openingHours)
    }
    PrimaryAction("Request Consultation", action = book)
    SecondaryAction("Chat with Chambers", action = chat)
    SecondaryAction("Complaints handling policy", action = complaints)
    TextButton(about) { Text("About Westminster Chambers") }
}

internal val LocalExternalAction = staticCompositionLocalOf<(String) -> Boolean> { { false } }
internal val LocalCopyEmailAddress = staticCompositionLocalOf<(String) -> Unit> { {} }

@Composable
private fun EmailLink(label: String, url: String, requestConsultation: (() -> Unit)? = null) {
    val open = LocalExternalAction.current
    val copy = LocalCopyEmailAddress.current
    val address = url.removePrefix("mailto:").substringBefore('?')
    var showOptions by remember(url) { mutableStateOf(false) }
    var feedback by remember(url) { mutableStateOf<String?>(null) }
    TextButton({ feedback = null; showOptions = true }, Modifier.heightIn(min = 48.dp)) { Text(label) }
    if (showOptions) AlertDialog(
        onDismissRequest = { showOptions = false },
        title = { Text("Email options") },
        text = {
            Column {
                Text(address)
                TextButton({
                    if (open(url)) showOptions = false
                    else feedback = "Copy the address to use it in webmail or another email app."
                }) { Text("Open email app") }
                requestConsultation?.let { request ->
                    TextButton({ showOptions = false; request() }) { Text("Request consultation in the app") }
                }
                feedback?.let { Text(it, Modifier.semantics { liveRegion = LiveRegionMode.Polite }) }
            }
        },
        confirmButton = {
            TextButton({ copy(address); feedback = "Email address copied." }) { Text("Copy email address") }
        },
        dismissButton = { TextButton({ showOptions = false }) { Text("Close") } },
    )
}

@Composable
internal fun ExternalLink(label: String, url: String) {
    if (url.startsWith("mailto:")) {
        EmailLink(label, url)
        return
    }
    val open = LocalExternalAction.current
    var issue by remember(url) { mutableStateOf(false) }
    TextButton({ issue = !open(url) }, Modifier.heightIn(min = 48.dp)) { Text(label) }
    if (issue) Text(
        when {
            url.startsWith("tel:") -> "No phone app is available to open this number."
            else -> "Your device could not open this link."
        },
        color = MaterialTheme.colorScheme.error,
    )
}

@Composable
internal fun PrivacyScreen(
    complaints: () -> Unit,
    regulation: () -> Unit,
    privacyPolicyUrl: String,
    state: ChambersState,
    vm: ChambersViewModel,
) = Page {
    Heading("Privacy, regulation and complaints", true)
    Panel {
        Heading("How this app handles information")
        Text("Guest chat uses a temporary session stored securely on this device. You and the assigned Chambers representative can open the conversation. The consultation form sends your details to the Chambers inbox so the clerks can respond.")
        Text("Avoid including unnecessary sensitive information. Optional notifications contain general alerts. You can request deletion of your guest account below. Contact the clerks for access, correction or other personal data requests.")
    }
    if (state.configured) GuestDeletionPanel(state.guestSession, vm)
    if (privacyPolicyUrl.startsWith("https://")) ExternalLink("App privacy policy", privacyPolicyUrl)
    SecondaryAction("Complaints handling policy", action = complaints)
    SecondaryAction("Regulatory information", action = regulation)
    ExternalLink("Contact Chambers about privacy or terms", "mailto:${PublicContent.email}")
}
