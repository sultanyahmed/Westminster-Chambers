package com.westminsterchambers.features

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.westminsterchambers.data.PublicContent
import com.westminsterchambers.data.complaintsSections

@Composable
internal fun InstructScreen(book: () -> Unit, fees: () -> Unit, approach: () -> Unit) = Page {
    Heading("How to instruct us", large = true)
    Text("Contact the clerks with a short outline of your matter and what help you need. You can use the consultation form to make your initial enquiry.")
    PrimaryAction("Request a consultation", action = book)
    Panel {
        Heading("Instructing the practice")
        Text("As a Bar Standards Board authorised entity, Westminster Chambers Limited can accept instructions in a similar way to a firm of solicitors, from pre-action advice through to the conclusion of litigation.")
        Text("Before work begins, Chambers sets out the scope and agreed fees in a client care letter for you to review and sign.")
    }
    Panel {
        Heading("Instructing Ahmed Malik directly")
        Text("The Public Access scheme lets you instruct a barrister directly without a solicitor where the work is suitable. Ahmed Malik takes Public Access instructions in his individual capacity. The clerks can help you identify the route for your enquiry.")
        ExternalLink("BSB guidance on hiring a barrister", PublicContent.publicAccessGuide)
    }
    SecondaryAction("Fees and Public Access", action = fees)
    SecondaryAction("Our approach to representation", action = approach)
    ExternalLink("Email the clerks for a quote", "mailto:${PublicContent.email}")
}

@Composable
internal fun ApproachScreen(book: () -> Unit) = Page {
    Heading("Our approach to representation", large = true)
    Text("Chambers combines practical legal advice, careful preparation and advocacy, from the first assessment through to a hearing or settlement.")
    PublicContent.approach.forEach { (title, body) ->
        Panel {
            Heading(title)
            Text(body)
        }
    }
    Panel {
        Heading("Keeping you informed")
        Text("Chambers discusses likely timescales at the outset, lets you know about delays and responds to reasonable requests for updates.")
    }
    PrimaryAction("Request legal advice", action = book)
}

@Composable
internal fun FeesScreen(book: () -> Unit) = Page {
    Heading("Fees and Public Access", large = true)
    Panel {
        Heading("How fees are agreed")
        Text("Written advice, conferences and drafting are usually charged hourly. Chambers may agree a fixed fee for a defined piece of work. Advocacy usually carries a brief fee, with a refresher fee for each additional hearing day.")
        Text("Complexity, urgency, the volume of papers and novel or difficult points of law can affect the quote. Chambers confirms fees in advance in the client care letter.")
        Text("Fees exclude VAT unless stated otherwise. Expenses such as court fees, expert fees and travel are charged separately unless included by agreement.")
    }
    Panel {
        Heading("Public Access work")
        Text("Ahmed Malik accepts suitable Public Access work in his individual capacity.")
        PublicContent.publicAccessWork.forEach { Text("•  $it") }
        ExternalLink("BSB guidance on hiring a barrister", PublicContent.publicAccessGuide)
    }
    Panel {
        Heading("Key stages of Public Access work")
        InformationRows(PublicContent.publicAccessStages)
    }
    Panel {
        Heading("Indicative Public Access timescales")
        Text("These estimates vary with the work involved. Ask Chambers for a timescale for your matter.")
        InformationRows(PublicContent.publicAccessTimes)
    }
    Panel {
        Heading("Indicative Public Access fees")
        Text("These guide ranges exclude VAT. Ask for a current written quote. Urgent, complex or document-heavy work, or work added later, may change the fee.")
        InformationRows(PublicContent.publicAccessFees)
        ExternalLink("Read the Chambers factsheet (PDF)", PublicContent.factsheet)
    }
    PrimaryAction("Request a consultation", action = book)
    ExternalLink("Email the clerks for a quote", "mailto:${PublicContent.email}")
}

@Composable
internal fun ComplaintsScreen() = Page {
    Heading("Complaints handling policy", large = true)
    Text("Westminster Chambers Limited handles service complaints under its policy, which follows the Bar Standards Board’s Rule C103 and its complaints handling and transparency guidance.")
    Panel {
        Heading("What to expect")
        InformationRows(listOf(
            "Acknowledgement" to "Within 7 days",
            "Written response" to "Within 8 weeks",
            "Cost" to "Free",
        ))
    }
    Panel {
        Heading("Contact the Head of Practice")
        Text("Ahmed Malik")
        Text(PublicContent.companyName)
        Text(PublicContent.holbornAddress)
        Text("Confirm the postal address with the clerks before sending a complaint by post.")
        ExternalLink("Email ${PublicContent.email}", "mailto:${PublicContent.email}?subject=Complaints%20enquiry")
        val (label, number) = PublicContent.phones.first()
        ExternalLink("Call $label", "tel:$number")
    }
    Heading("How the policy works")
    complaintsSections.forEach { (title, paragraphs) ->
        ExpandableInformation(title) { paragraphs.forEach { Text(it) } }
    }
    Panel {
        Heading("Legal Ombudsman contact details")
        Text("PO Box 6167, Slough SL1 0EH")
        ExternalLink("Call 0300 555 0333", "tel:+443005550333")
        ExternalLink("Email enquiries@legalombudsman.org.uk", "mailto:enquiries@legalombudsman.org.uk")
        ExternalLink("Eligibility and complaints deadlines", PublicContent.ombudsmanHelp)
        ExternalLink("Ombudsman decision data", PublicContent.ombudsmanDecisions)
    }
    ExternalLink("Report misconduct to the Bar Standards Board", "${PublicContent.bsb}/for-the-public/problems-with-a-barrister/reporting-a-concern.html")
    ExternalLink("Read the published complaints policy", "${PublicContent.website}/#make-complaint")
}

@Composable
internal fun RegulationScreen(complaints: () -> Unit) = Page {
    Heading("Regulatory information", large = true)
    Text("${PublicContent.companyName} practises as ‘${PublicContent.tradingName}’. The Bar Standards Board (BSB) regulates the practice.")
    Panel {
        Heading("Check a barrister’s record")
        Text("The Barristers’ Register lists practising status and authorisations, including Public Access. You can also use the BSB website to search for disciplinary findings.")
        ExternalLink("Ahmed Malik’s Barristers’ Register entry", PublicContent.barristerRegister)
        ExternalLink("Search barristers and disciplinary records", "${PublicContent.bsb}/for-the-public/search-a-barristers-record.html")
    }
    Panel {
        Heading("Check an authorised practice")
        Text("The BSB Entities Register lists authorised legal services businesses and the reserved legal activities they can undertake.")
        ExternalLink("BSB Entities Register", PublicContent.entityRegister)
        ExternalLink("Bar Standards Board website", PublicContent.bsb)
    }
    Panel {
        Heading("Concerns about service")
        Text("Start by contacting Chambers if you are unhappy with its service. The Legal Ombudsman provides an independent route for eligible complaints.")
        SecondaryAction("Complaints handling policy", action = complaints)
        ExternalLink("Legal Ombudsman guidance", PublicContent.ombudsmanHelp)
        ExternalLink("Ombudsman decision data", PublicContent.ombudsmanDecisions)
    }
}

@Composable
internal fun ExpandableInformation(title: String, body: @Composable () -> Unit) {
    var expanded by rememberSaveable(title) { mutableStateOf(false) }
    Panel {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .clickable(
                    role = Role.Button,
                    onClickLabel = if (expanded) "Hide details" else "Show details",
                    onClick = { expanded = !expanded },
                )
                .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" },
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown, null)
        }
        if (expanded) body()
    }
}

@Composable
internal fun InformationRows(rows: List<Pair<String, String>>) {
    rows.forEachIndexed { index, (label, description) ->
        if (index > 0) HorizontalDivider()
        Text(label, style = MaterialTheme.typography.titleMedium)
        Text(description)
    }
}
