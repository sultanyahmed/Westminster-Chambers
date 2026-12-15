package com.westminsterchambers

import com.westminsterchambers.domain.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WorkflowTest {
    private val category = ChatbotQuestion("category", "category", "Select a service", QuestionType.CATEGORY, emptyList())
    private val note = ChatbotQuestion("note", "description", "Write a summary", QuestionType.TEXT, emptyList())
    private val urgency = ChatbotQuestion("urgency", "urgency", "Choose urgency", QuestionType.CHOICE, listOf("Urgent"))
    private val questions = listOf(category, note, urgency)

    @Test fun skipsPreselectedAndPreviouslySavedAnswers() {
        assertEquals(note, nextQuestion(questions, mapOf("category" to "family")))
        assertEquals(urgency, nextQuestion(questions, mapOf("category" to "family", "note" to "Enquiry")))
        assertNull(nextQuestion(questions, mapOf("category" to "family", "note" to "Enquiry", "urgency" to "Urgent")))
    }

    @Test fun validatesOptionsAndTrimmedText() {
        assertTrue(validAnswer(category, "other", setOf("family")))
        assertFalse(validAnswer(category, "disabled", setOf("family")))
        assertTrue(validAnswer(note, " a ", emptySet()))
        assertFalse(validAnswer(note, " ", emptySet()))
        assertFalse(validAnswer(note, "a".repeat(1001), emptySet()))
        assertFalse(validAnswer(urgency, "unlisted", emptySet()))
    }

    @Test fun onlyAssignedAndActiveChatsCanSend() {
        assertEquals(listOf(ConversationStatus.AGENT_ASSIGNED, ConversationStatus.ACTIVE), ConversationStatus.entries.filter { it.canSend })
    }

    @Test fun linksOnlySelectRecognisedLocalDestinations() {
        val events = MobileEvents()
        events.openLink("westminster://conversation/not-a-uuid")
        assertNull(events.destination.value)
        events.openLink("https://example.invalid/consultations")
        assertNull(events.destination.value)
        events.openLink("westminster://conversation/00000000-0000-4000-8000-000000000011")
        assertEquals("conversation/00000000-0000-4000-8000-000000000011", events.destination.value)
        events.openLink("westminster://consultations")
        assertEquals("consultations/all", events.destination.value)
    }
}
