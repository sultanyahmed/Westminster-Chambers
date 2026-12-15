package com.westminsterchambers.core.navigation

import androidx.navigation.NavBackStackEntry
import androidx.savedstate.read
import com.westminsterchambers.core.security.SessionVault
import com.westminsterchambers.data.PublicContent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class LastScreen(val route: String, val previous: String?, val owner: String?) {
    fun routesFor(user: String?): List<String> {
        val current = usableRoute(route, user) ?: return emptyList()
        if (current == "home") return emptyList()
        val parent = previous?.let { usableRoute(it, user) }
        return listOfNotNull(parent?.takeUnless { it == "home" || it == current }, current)
    }

    private fun usableRoute(route: String, user: String?): String? {
        val valid = validRoute(route) ?: return null
        if (valid.substringBefore('/') in privateScreens && (user == null || user != owner)) return "chat"
        return valid
    }
}

private val publicScreens = setOf(
    "home", "services", "chat", "contact", "about", "instruct", "approach", "fees",
    "complaints", "regulation", "settings", "privacy",
)
private val privateScreens = setOf("conversation", "enquiry-details", "consultations")
private val serviceSlugs = PublicContent.services.map { it.slug }.toSet()
private val enquirySlugs = serviceSlugs + setOf("all", "other")
internal val conversationIdPattern = Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}")

private fun validRoute(route: String): String? {
    if (route in publicScreens) return route
    val argument = route.substringAfter('/', "")
    val valid = when (route.substringBefore('/')) {
        "service" -> argument in serviceSlugs
        "consultation-request", "consultations", "enquiry", "enquiry-details" -> argument in enquirySlugs
        "conversation" -> conversationIdPattern.matches(argument)
        else -> false
    }
    return route.takeIf { valid }
}

internal fun NavBackStackEntry.screenRoute(): String? {
    val pattern = destination.route ?: return null
    val expanded = arguments?.read {
        pattern.replace("{slug}", getStringOrNull("slug").orEmpty())
            .replace("{id}", getStringOrNull("id").orEmpty())
    } ?: pattern
    return validRoute(expanded)
}

internal fun SessionVault.readLastScreen(): LastScreen? =
    runCatching { read()?.let { Json.decodeFromString<LastScreen>(it) } }.getOrNull()

internal fun SessionVault.writeLastScreen(route: String, previous: String?, user: String?) {
    val screen = LastScreen(route, previous?.let { if (it.startsWith("conversation/")) "chat" else it }, user)
    val routes = screen.routesFor(user)
    val current = routes.lastOrNull() ?: "home"
    val parent = routes.getOrNull(routes.size - 2)
    val owner = user.takeIf {
        current.substringBefore('/') in privateScreens || parent?.substringBefore('/') in privateScreens
    }
    runCatching { store(Json.encodeToString(LastScreen(current, parent, owner))) }
}
