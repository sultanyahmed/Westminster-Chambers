package com.westminsterchambers.data

data class ServiceInfo(
    val slug: String,
    val title: String,
    val introduction: String,
    val assistance: List<String>,
    val questions: List<Pair<String, String>>,
)

object PublicContent {
    const val website = "https://westminsterchambers.com"
    const val factsheet = "$website/wp-content/uploads/2026/05/Westminster-Chambers-Limited-Factsheet.pdf"
    const val email = "info@westminsterchambers.co.uk"
    const val companyName = "Westminster Chambers Limited"
    const val tradingName = "Westminster Chambers Barrister"
    const val holbornAddress = "330 High Holborn, London WC1V 7QH"
    const val bsb = "https://www.barstandardsboard.org.uk"
    const val barristerRegister = "$bsb/barristers-register/2978FF556156299E449F0DACE4FB6B95.html"
    const val entityRegister = "$bsb/for-the-public/search-a-barristers-record/the-entities-register.html"
    const val publicAccessGuide = "$bsb/for-the-public/using-a-barrister/how-to-hire-a-barrister.html"
    const val ombudsman = "https://www.legalombudsman.org.uk"
    const val ombudsmanHelp = "$ombudsman/for-consumers/faqs/"
    const val ombudsmanDecisions = "$ombudsman/information-centre/data-centre/ombudsman-decision-data/"

    val phones = listOf("020 7247 8458" to "+442072478458", "0771 347 1905" to "+447713471905")
    val addresses = listOf("First Floor, 214 Whitechapel Road, London E1 1BJ", holbornAddress)
    val openingHours = listOf(
        "Monday to Friday" to "9 am to 6 pm",
        "Saturday" to "By appointment",
        "Sunday" to "Closed",
    )

    val services = listOf(
        ServiceInfo(
            "family",
            "Family Law",
            "Advice and representation in divorce, financial settlements and disputes following separation.",
            listOf(
                "Divorce and financial remedy proceedings",
                "Division of assets between married couples",
                "Spousal maintenance claims",
                "Financial disputes between unmarried or separating partners",
                "Third-party claims concerning an interest in family assets",
            ),
            listOf(
                "Can Chambers assist with financial settlement negotiations?" to
                    "Ahmed Malik advises on settlement options and represents clients at Financial Dispute Resolution (FDR) hearings.",
                "Can I enquire if we were never married?" to
                    "Yes. Chambers advises on financial disputes involving unmarried or separating partners.",
            ),
        ),
        ServiceInfo(
            "children",
            "Children Law",
            "Advice and representation in Children Act proceedings for parents, guardians and local authorities.",
            listOf(
                "Child arrangements, including where a child lives and time spent with each parent",
                "Prohibited steps orders",
                "Parental responsibility and applications to relocate with a child",
                "Care proceedings and adoption",
                "Domestic abuse matters, including applications for non-molestation orders",
            ),
            listOf(
                "Who can enquire about Children Act work?" to
                    "Chambers acts for parents, guardians and local authorities.",
                "Can Chambers assist with a dispute about moving with a child?" to
                    "Yes. Chambers advises and represents clients in relocation proceedings.",
            ),
        ),
        ServiceInfo(
            "property-trusts",
            "Property & Trusts",
            "Advice and representation in property disputes, including landlord and tenant matters and claims about ownership.",
            listOf(
                "Residential and commercial landlord and tenant disputes",
                "Possession proceedings",
                "Service charge disputes and housing disrepair claims",
                "Planning breaches and enforcement matters",
                "Claims under the Trusts of Land and Appointment of Trustees Act 1996 (TOLATA)",
                "Claims about beneficial interests in property under equity and trust law",
            ),
            listOf(
                "Does Chambers handle commercial property disputes?" to
                    "Yes. The practice covers both residential and commercial landlord and tenant disputes.",
                "Where does Chambers represent property clients?" to
                    "Ahmed Malik appears in the County Court, High Court and First-tier Tribunal (Property Chamber).",
            ),
        ),
        ServiceInfo(
            "immigration",
            "Immigration Law",
            "Advice and representation on visas, permission to stay, asylum, appeals and nationality matters.",
            listOf(
                "Asylum and human rights applications and appeals",
                "Deportation appeals and immigration bail applications",
                "Visa and permission to stay applications",
                "Citizenship and nationality matters",
                "Judicial review in the Upper Tribunal and High Court",
            ),
            listOf(
                "Can Chambers assist with an immigration appeal?" to
                    "Chambers advises and represents clients in immigration appeals, including asylum, human rights and deportation matters.",
                "Can I enquire about permission to stay or nationality?" to
                    "Yes. Chambers takes enquiries about visas, permission to stay, citizenship and nationality.",
            ),
        ),
    )

    val approach = listOf(
        "Initial advice and case assessment" to
            "Chambers reviews your situation, explains the available options and discusses a strategy suited to your matter.",
        "Preparation and legal strategy" to
            "Chambers organises the documents and evidence, prepares any required drafts and develops the legal arguments.",
        "Representation and resolution" to
            "Chambers represents clients before courts and tribunals in England and Wales and advises on negotiation or settlement where appropriate.",
    )

    val questions = listOf(
        "How do I get started?" to "Send the clerks a short outline of your matter and explain what help you need.",
        "Can I instruct Ahmed Malik directly?" to "Yes, where the work is suitable for Public Access. The clerks can help you discuss whether this is appropriate.",
        "Can Chambers represent me in court?" to "Chambers provides advocacy before courts and tribunals across England and Wales.",
        "How are fees agreed?" to "Chambers agrees the fee structure in advance and sets out the terms in a client care letter.",
        "How long will it take?" to "Timescales depend on the work, the complexity of the matter and any court or tribunal listings. Chambers discusses expected timescales at the outset.",
    )

    val publicAccessWork = listOf(
        "Initial case assessment", "Written and oral advice", "Document drafting",
        "Conferences", "Representation at hearings", "Settlement and negotiation advice",
    )

    val publicAccessStages = listOf(
        "Initial assessment" to "Check whether the work is suitable for Public Access.",
        "Advice and strategy" to "Discuss the merits, available options and procedure.",
        "Preparation" to "Review the evidence, draft documents and prepare for hearings.",
        "Representation or resolution" to "Represent you at a hearing or assist with settlement.",
    )

    val publicAccessTimes = listOf(
        "Initial assessment" to "3–5 working days",
        "Written advice" to "5–10 working days",
        "Drafting" to "5–15 working days",
        "Hearings" to "Subject to court listings",
    )

    val publicAccessFees = listOf(
        "Written advice" to "£750–£2,500",
        "Conference" to "£500–£1,500",
        "Drafting documents" to "£750–£3,500",
        "Short hearing, half day" to "£1,250–£2,500",
        "Final hearing, per day" to "£2,000–£4,000",
    )
}
