package com.example.memorybridge

enum class CompanionIntent {
    CHAT,
    OPEN_GAMES,
    OPEN_HAWKER_GAME,
    OPEN_KOPITIAM,
    OPEN_REMINISCENCE,
    OPEN_FAMILY,
    OPEN_MEMORIES,
    OPEN_PHONE_HELP,
    START_STORYTELLING,
    SUGGEST_ACTIVITY,
    RETURN_TO_CONVERSATION,
    CALL_PERSON,
    OPEN_APP,
    VIEW_REMINDERS,
    STOP;

    companion object {
        fun fromWire(value: String?): CompanionIntent =
            entries.firstOrNull { it.name == value?.trim()?.uppercase() } ?: CHAT
    }
}

/** Observable state for the UI and future single-colour ESP32 LED integration. */
enum class CompanionState {
    IDLE,
    LISTENING,
    PROCESSING,
    SPEAKING,
    ERROR
}

enum class ReplySource {
    ONLINE,
    OFFLINE_FALLBACK,
    LOCAL
}

data class StructuredReply(
    val reply: String,
    val intent: CompanionIntent = CompanionIntent.CHAT,
    val parameters: Map<String, String> = emptyMap(),
    val requiresConfirmation: Boolean = false,
    val source: ReplySource = ReplySource.LOCAL
)

enum class ChatRole(val wireName: String) {
    USER("user"),
    ASSISTANT("assistant")
}

data class ChatMessage(
    val role: ChatRole,
    val text: String,
    val source: ReplySource? = null
)

data class HistoryMessage(val role: String, val content: String)

data class InferenceRequest(
    val message: String,
    val language: String,
    val history: List<HistoryMessage>,
    val context: RetrievedContext
)

data class ConversationLimits(
    val maxHistoryMessages: Int = 10,
    val maxHistoryCharacters: Int = 4_000
)

object ConversationHistory {
    fun bounded(messages: List<ChatMessage>, limits: ConversationLimits = ConversationLimits()): List<HistoryMessage> {
        if (limits.maxHistoryMessages <= 0 || limits.maxHistoryCharacters <= 0) return emptyList()

        val selected = ArrayDeque<HistoryMessage>()
        var remaining = limits.maxHistoryCharacters
        messages.asReversed().forEach { message ->
            if (selected.size >= limits.maxHistoryMessages || remaining <= 0) return@forEach
            val content = message.text.trim()
            if (content.isEmpty()) return@forEach
            val bounded = content.take(remaining)
            selected.addFirst(HistoryMessage(message.role.wireName, bounded))
            remaining -= bounded.length
        }
        return selected.toList()
    }
}
