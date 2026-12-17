package com.westminsterchambers

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.savedstate.read
import com.westminsterchambers.core.navigation.conversationIdPattern
import com.westminsterchambers.core.navigation.readLastScreen
import com.westminsterchambers.core.navigation.screenRoute
import com.westminsterchambers.core.navigation.writeLastScreen
import com.westminsterchambers.core.security.SessionVault
import com.westminsterchambers.core.theme.WestminsterTheme
import com.westminsterchambers.data.PublicContent
import com.westminsterchambers.data.createRepository
import com.westminsterchambers.domain.PushRegistration
import com.westminsterchambers.features.*
import kotlinx.coroutines.flow.MutableStateFlow
import org.koin.dsl.koinApplication
import org.koin.dsl.module

class MobileEvents {
    internal val token = MutableStateFlow<PushRegistration?>(null)
    internal val destination = MutableStateFlow<String?>(null)

    fun registerToken(platform: String, value: String) {
        if (platform in setOf("ANDROID", "IOS") && value.isNotBlank()) token.value = PushRegistration(platform, value)
    }

    fun openLink(link: String) {
        val match = Regex("^westminster://(conversation)/([0-9a-fA-F-]{36})$").matchEntire(link)
        if (match != null) {
            val id = match.groupValues[2]
            if (conversationIdPattern.matches(id)) {
                destination.value = "conversation/$id"
            }
        } else if (link == "westminster://consultations") destination.value = "consultations/all"
    }
}

private enum class Tab(val route: String, val label: String, val icon: ImageVector) {
    HOME("home", "Home", Icons.Filled.Home),
    SERVICES("services", "Legal Services", Icons.AutoMirrored.Filled.List),
    CHAT("chat", "Chat", Icons.Filled.Email),
    CONTACT("contact", "Contact", Icons.Filled.Call),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WestminsterApp(
    url: String,
    publishableKey: String,
    vault: SessionVault,
    screenVault: SessionVault,
    deletionVault: SessionVault,
    events: MobileEvents,
    notifications: () -> Unit,
    directions: (String) -> Boolean,
    openExternal: (String) -> Boolean,
    copyEmailAddress: (String) -> Unit,
    openConsultationForm: (String, String) -> Boolean,
    privacyPolicyUrl: String,
    versionName: String,
    initialDarkMode: Boolean,
    saveDarkMode: (Boolean) -> Unit,
) {
    val graph = remember(url, publishableKey, vault, deletionVault, events) {
        koinApplication {
            modules(module {
                factory { ChambersViewModel(createRepository(url, publishableKey, vault), events.token, deletionVault) }
            })
        }
    }
    DisposableEffect(graph) { onDispose { graph.close() } }
    val vm: ChambersViewModel = viewModel { graph.koin.get<ChambersViewModel>() }
    val state by vm.state.collectAsStateWithLifecycle()
    var darkMode by remember { mutableStateOf(initialDarkMode) }
    WestminsterTheme(darkMode) {
        val externalAction = LocalExternalAction provides openExternal
        CompositionLocalProvider(externalAction, LocalCopyEmailAddress provides copyEmailAddress) {
            Surface(Modifier.fillMaxSize()) {
                if (state.initialising) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { BrandLogo() }
                } else {
                    val nav = rememberNavController()
                    val entry by nav.currentBackStackEntryAsState()
                    val route = entry?.destination?.route ?: Tab.HOME.route
                    val link by events.destination.collectAsState()
                    var resumeReady by remember(nav) { mutableStateOf(false) }
                    val isTab = Tab.entries.any { it.route == route }
                    val currentTab = when {
                        route.startsWith("service") -> Tab.SERVICES
                        route in listOf("enquiry/{slug}", "enquiry-details/{slug}", "conversation/{id}") -> Tab.CHAT
                        route in listOf("consultations/{slug}", "consultation-request/{slug}") -> Tab.CONTACT
                        else -> Tab.entries.firstOrNull { it.route == route }
                    }
                    fun showTab(tab: Tab) {
                        if (tab == Tab.HOME) {
                            nav.popBackStack(Tab.HOME.route, inclusive = false)
                            return
                        }
                        nav.navigate(tab.route) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                            restoreState = true
                        }
                    }
                    fun showConversation(id: String) { nav.navigate("conversation/$id") { launchSingleTop = true } }
                    LaunchedEffect(link) {
                        if (!resumeReady) {
                            if (link == null && nav.currentDestination?.route == Tab.HOME.route) {
                                screenVault.readLastScreen()?.routesFor(state.userId)?.forEach { destination ->
                                    nav.navigate(destination) { launchSingleTop = true }
                                }
                            }
                            resumeReady = true
                        }
                        link?.let {
                            nav.navigate(it) { launchSingleTop = true }
                            events.destination.value = null
                        }
                    }
                    val conversationId = entry?.arguments?.read { getStringOrNull("id") }
                    val canSaveScreen = conversationId == null || state.userId == null || state.current?.id == conversationId
                    LaunchedEffect(resumeReady, entry, state.userId, canSaveScreen) {
                        if (resumeReady && canSaveScreen && entry == nav.currentBackStackEntry) {
                            entry?.screenRoute()?.let { current ->
                                screenVault.writeLastScreen(current, nav.previousBackStackEntry?.screenRoute(), state.userId)
                            }
                        }
                    }
                    LaunchedEffect(route, conversationId, state.userId) {
                        vm.visit(if (route == "conversation/{id}" && state.userId != null) conversationId else null)
                    }
                    LaunchedEffect(route, conversationId, state.unavailableConversationId) {
                        if (route == "conversation/{id}" && conversationId != null && conversationId == state.unavailableConversationId) {
                            nav.navigate(Tab.CHAT.route) {
                                popUpTo(nav.graph.findStartDestination().id)
                                launchSingleTop = true
                            }
                        }
                    }
                    LaunchedEffect(state.signedOutForClosure) {
                        if (state.signedOutForClosure && nav.currentDestination?.route != Tab.CHAT.route) {
                            nav.navigate(Tab.CHAT.route) {
                                popUpTo(nav.graph.findStartDestination().id)
                                launchSingleTop = true
                            }
                        }
                    }
                    LifecycleResumeEffect(vm) {
                        vm.refresh()
                        onPauseOrDispose { }
                    }
                    Scaffold(
                        modifier = Modifier.imePadding(),
                        topBar = {
                            TopAppBar(
                                title = { BrandLogo(Modifier.widthIn(max = 194.dp)) },
                                navigationIcon = {
                                    if (!isTab) IconButton({ if (!nav.popBackStack()) showTab(Tab.HOME) }) {
                                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                                    }
                                },
                                actions = {
                                    if (state.userId != null) IconButton({ showTab(Tab.CHAT) }) {
                                        BadgedBox(badge = { if (state.inbox.any { it.unread }) Badge() }) {
                                            Icon(Icons.Filled.Notifications,
                                                if (state.inbox.any { it.unread }) "Conversations, unread replies" else "Conversations")
                                        }
                                    }
                                    IconButton({ nav.navigate("settings") { launchSingleTop = true } }) {
                                        Icon(Icons.Filled.Settings, "Settings")
                                    }
                                },
                            )
                        },
                        bottomBar = {
                            if (isTab) NavigationBar {
                                Tab.entries.forEach { tab ->
                                    NavigationBarItem(tab == currentTab, { showTab(tab) },
                                        icon = { Icon(tab.icon, null) }, label = { Text(tab.label, maxLines = 1) })
                                }
                            }
                        },
                    ) { padding ->
                        Column(Modifier.padding(padding).fillMaxSize()) {
                            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                            state.notice?.let { notice ->
                                Banner(notice, "Dismiss", vm::dismissNotice)
                            }
                            if (state.userId != null && state.connectionIssue)
                                Banner("Connection interrupted. Showing the latest information available.", "Retry", vm::refresh)
                            val privacy = { nav.navigate("privacy") }
                            val instruct = { nav.navigate("instruct") }
                            val approach = { nav.navigate("approach") }
                            val fees = { nav.navigate("fees") }
                            val complaints = { nav.navigate("complaints") }
                            val regulation = { nav.navigate("regulation") }
                            val book: (String) -> Unit = { slug -> nav.navigate("consultation-request/$slug") }
                            val enquiry: (String) -> Unit = { slug -> nav.navigate("enquiry/$slug") }
                            val enquiryDetails: (String) -> Unit = { slug -> nav.navigate("enquiry-details/$slug") }
                            NavHost(nav, Tab.HOME.route, Modifier.weight(1f),
                                enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None }) {
                                composable("home") {
                                    HomeScreen({ nav.navigate("service/$it") }, { showTab(Tab.SERVICES) }, { nav.navigate("about") },
                                        { book("all") }, { showTab(Tab.CHAT) }, { showTab(Tab.CONTACT) }, instruct, privacy)
                                }
                                composable("services") {
                                    ServicesScreen({ nav.navigate("service/$it") }, { book("other") }, instruct, fees)
                                }
                                composable("service/{slug}") { screen ->
                                    PublicContent.services.firstOrNull { it.slug == screen.arguments?.read { getStringOrNull("slug") } }?.let {
                                        ServiceScreen(it, { book(it.slug) }, { enquiry(it.slug) })
                                    }
                                }
                                composable("about") { AboutScreen({ book("all") }, instruct, approach, regulation) }
                                composable("contact") {
                                    ContactScreen({ book("all") }, { showTab(Tab.CHAT) }, { nav.navigate("about") }, complaints, directions)
                                }
                                composable("instruct") { InstructScreen({ book("all") }, fees, approach) }
                                composable("approach") { ApproachScreen { book("all") } }
                                composable("fees") { FeesScreen { book("all") } }
                                composable("complaints") { ComplaintsScreen() }
                                composable("regulation") { RegulationScreen(complaints) }
                                composable("chat") {
                                    when {
                                        state.userId == null -> GuestChatScreen(state, vm, privacy)
                                        state.inboxLoaded && state.inbox.isEmpty() -> EnquiryWelcome(
                                            state, null,
                                            start = { enquiryDetails("all") },
                                            representative = { vm.speakToRepresentative(null, ::showConversation) },
                                        )
                                        else -> InboxScreen(state, vm, ::showConversation) { enquiryDetails("all") }
                                    }
                                }
                                composable("enquiry/{slug}") { screen ->
                                    val preferred = screen.arguments?.read { getStringOrNull("slug") }?.takeUnless { it == "all" }
                                    if (state.userId == null) GuestChatScreen(state, vm, privacy)
                                    else EnquiryWelcome(
                                        state, preferred,
                                        start = { enquiryDetails(preferred ?: "all") },
                                        representative = { vm.speakToRepresentative(preferred, ::showConversation) },
                                    )
                                }
                                composable("enquiry-details/{slug}") { screen ->
                                    val preferred = screen.arguments?.read { getStringOrNull("slug") }?.takeUnless { it == "all" }
                                    if (state.userId == null) GuestChatScreen(state, vm, privacy)
                                    else EnquiryDetails(state, preferred) { name, practice ->
                                        vm.startNamedEnquiry(name, practice, ::showConversation)
                                    }
                                }
                                composable("conversation/{id}") { screen ->
                                    val id = screen.arguments?.read { getStringOrNull("id") }.orEmpty()
                                    if (state.userId == null) GuestChatScreen(state, vm, privacy)
                                    else ConversationScreen(state, vm, id)
                                }
                                composable("consultation-request/{slug}") { screen ->
                                    ConsultationRequestScreen(screen.arguments?.read { getStringOrNull("slug") }, openConsultationForm)
                                }
                                composable("consultations/{slug}") { screen ->
                                    val preferred = screen.arguments?.read { getStringOrNull("slug") }?.takeUnless { it == "all" }
                                    if (state.userId == null) GuestChatScreen(state, vm, privacy)
                                    else AppointmentScreen(state, vm, preferred)
                                }
                                composable("settings") {
                                    SettingsScreen(state, vm, notifications, versionName, darkMode, { enabled ->
                                        darkMode = enabled
                                        saveDarkMode(enabled)
                                    }, privacy) { showTab(Tab.CONTACT) }
                                }
                                composable("privacy") { PrivacyScreen(complaints, regulation, privacyPolicyUrl, state, vm) }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Banner(message: String, label: String, action: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(message, Modifier.weight(1f).padding(vertical = 8.dp), style = MaterialTheme.typography.bodySmall)
            TextButton(action) { Text(label) }
        }
    }
}
