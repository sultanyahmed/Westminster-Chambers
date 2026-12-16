package com.westminsterchambers.domain

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonPrimitive

@Serializable
enum class ConversationStatus(val label: String, val detail: String) {
    BOT_ACTIVE("Draft enquiry", "Continue your enquiry with the virtual assistant."),
    WAITING_FOR_AGENT("Waiting for a representative", "Your enquiry has been submitted. A Westminster Chambers representative will respond when available."),
    AGENT_ASSIGNED("Representative assigned", "A Westminster Chambers representative has joined the conversation."),
    ACTIVE("Open", "You can send a private message to your representative."),
    CLOSED("Closed", "This conversation has ended. Start a new enquiry if you need further assistance.");

    val canSend: Boolean get() = this == AGENT_ASSIGNED || this == ACTIVE
}

@Serializable
enum class Sender { CLIENT, BOT, EMPLOYEE, SYSTEM }

@Serializable
enum class GuestDeletionStatus { PENDING, DELETED, LEGAL_RECORDS_RETAINED }

@Serializable
data class GuestDeletionRequest(val receipt: String, val status: GuestDeletionStatus)

@Serializable
data class PracticeArea(val id: String, val slug: String, val title: String, val description: String)

@Serializable
enum class QuestionType { CATEGORY, TEXT, CHOICE }

@Serializable
data class ChatbotQuestion(
    val id: String,
    @SerialName("question_key") val key: String,
    @SerialName("question_text") val text: String,
    @SerialName("input_type") val type: QuestionType,
    val options: List<String>,
)

@Serializable
data class ChatbotAnswer(@SerialName("question_id") val questionId: String, val answer: JsonPrimitive)

@Serializable
data class Conversation(
    val id: String,
    val subject: String,
    val status: ConversationStatus,
    @SerialName("updated_at") val updatedAt: String,
    val representative: String? = null,
    val preview: String? = null,
    val unread: Boolean = false,
)

@Serializable
data class ChatMessage(
    val id: String,
    @SerialName("conversation_id") val conversationId: String,
    @SerialName("sender_type") val sender: Sender,
    val body: String,
    @SerialName("created_at") val createdAt: String,
)

data class PendingMessage(val id: String, val text: String, val retry: Boolean = false)

@Serializable
enum class ConsultationType(val label: String) { TELEPHONE("Telephone"), VIDEO("Video"), IN_PERSON("In person") }

@Serializable
enum class AppointmentStatus(val label: String) {
    PENDING("Pending"), UNDER_REVIEW("Under review"), CONFIRMED("Confirmed"), DECLINED("Declined"), CANCELLED("Cancelled")
}

@Serializable
data class Appointment(
    val id: String,
    @SerialName("practice_area_id") val practiceAreaId: String,
    @SerialName("preferred_date") val date: String,
    @SerialName("preferred_time_window") val window: String,
    @SerialName("consultation_type") val type: ConsultationType,
    val status: AppointmentStatus,
)

@Serializable
data class Profile(val email: String? = null, @SerialName("full_name") val name: String? = null, val phone: String? = null)

@Serializable
data class NotificationPreference(@SerialName("push_enabled") val enabled: Boolean)

data class PushRegistration(val platform: String, val token: String)

fun validAnswer(question: ChatbotQuestion, input: String, categories: Set<String>): Boolean = when (question.type) {
    QuestionType.CATEGORY -> input in categories || input == "other"
    QuestionType.CHOICE -> input in question.options
    QuestionType.TEXT -> input.trim().length in 1..1000
}

fun nextQuestion(questions: List<ChatbotQuestion>, answers: Map<String, String>): ChatbotQuestion? =
    questions.firstOrNull { it.id !in answers }


@Serializable
data class ChatSessionInfo(
    val available: Boolean,
    val guest: Boolean,
    @SerialName("expires_at") val expiresAt: String? = null,
    @SerialName("sign_out_required") val signOutRequired: Boolean = false,
)

@Serializable
data class ConsultationEnquiry(
    val id: String,
    val name: String,
    val phone: String,
    val email: String,
    val practice: String,
    val message: String,
)
