package com.westminsterchambers

import com.westminsterchambers.core.navigation.LastScreen
import kotlin.test.Test
import kotlin.test.assertEquals

class LastScreenTest {
    @Test
    fun restoresConsultationWithItsServiceAsBackDestination() {
        val screen = LastScreen("consultation-request/immigration", "service/immigration", null)
        assertEquals(listOf("service/immigration", "consultation-request/immigration"), screen.routesFor(null))
    }

    @Test
    fun restoresPrivateRouteOnlyForTheSameUser() {
        val route = "conversation/00000000-0000-0000-0000-000000000001"
        val screen = LastScreen(route, "chat", "guest")
        assertEquals(listOf("chat", route), screen.routesFor("guest"))
        assertEquals(listOf("chat"), screen.routesFor(null))
        assertEquals(listOf("chat"), screen.routesFor("another-guest"))
    }

    @Test
    fun ignoresObsoleteOrMalformedRoutes() {
        assertEquals(emptyList(), LastScreen("service/obsolete", null, null).routesFor(null))
        assertEquals(emptyList(), LastScreen("conversation/not-an-id", "chat", "guest").routesFor("guest"))
    }
}
