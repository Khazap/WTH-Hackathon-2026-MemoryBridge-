package com.example.memorybridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Phase 9 (context-aware assistance): a tiny, deterministic description of where the user
 * currently is. It names screens in friendly language and never contains private data,
 * so it is safe to include in prompts and to log.
 */
data class AppScreenContext(
    val route: String,
    val activity: String? = null,
    val step: String? = null
) {
    val screenName: String get() = ScreenCatalog.nameFor(route)
    /** One-line, screen-aware context for prompts; no personal data is included. */
    val promptLine: String
        get() = buildString {
            append("Current screen: ").append(screenName)
            if (!activity.isNullOrBlank()) append("; current activity: ").append(activity)
            if (!step.isNullOrBlank()) append("; current step: ").append(step)
            append(". ")
            append(ScreenCatalog.orientation(route))
        }
}

/** Single source of truth for where the user is. One writer per navigation, one reader per request. */
object AssistantContextHolder {
    var current by mutableStateOf(AppScreenContext(Routes.TALK))
}

object ScreenCatalog {
    fun nameFor(route: String): String = when (route) {
        Routes.TALK -> "the Talk to Me screen"
        Routes.GAMES -> "the Play Games screen"
        Routes.HAWKER -> "the Hawker Centre game"
        Routes.KOPITIAM -> "the Kopitiam Memory Shop"
        Routes.REMINISCENCE -> "Movement Memories"
        Routes.MEMORIES -> "the My Memories screen"
        Routes.FAMILY -> "the My Family screen"
        Routes.REMINDERS -> "the My Reminders screen"
        Routes.PHONE_HELP -> "the Phone Help screen"
        Routes.CAREGIVER -> "Caregiver mode"
        else -> "the Home screen"
    }

    /** What this screen is for, in one short sentence. */
    fun orientation(route: String): String = when (route) {
        Routes.TALK -> "This is where you talk to me. Tap the big microphone and speak naturally."
        Routes.GAMES -> "This is where you choose a game to play. There are no timers and no scores."
        Routes.HAWKER -> "This is the Hawker Centre game. You take a customer's order and serve it."
        Routes.KOPITIAM -> "This is the Kopitiam Memory Shop. You make kopi and toast with your hands or by touch."
        Routes.REMINISCENCE -> "This is Movement Memories. Gentle familiar movements help you remember."
        Routes.MEMORIES -> "These are your saved memories, with your family's photos."
        Routes.FAMILY -> "This is your family list. Tap a name to see their card."
        Routes.REMINDERS -> "These are your daily routines, reminders, and appointments."
        Routes.PHONE_HELP -> "This shows simple steps for using your phone."
        Routes.CAREGIVER -> "This is the caregiver's area."
        else -> "This is the Home screen."
    }

    /**
     * Deterministic, screen-aware suggestions shown as large chips. They reuse the normal
     * conversation submission path, so all validation, confirmation, and routing still apply.
     */
    fun suggestions(route: String): List<AssistantSuggestion> = when (route) {
        Routes.TALK, Routes.HOME -> listOf(
            AssistantSuggestion("I'm bored", "I'm bored"),
            AssistantSuggestion("What am I doing today?", "What am I doing today?"),
            AssistantSuggestion("Tell me about my family", "Tell me about my family")
        )
        Routes.GAMES, Routes.HAWKER -> listOf(
            AssistantSuggestion("Open the Kopitiam Memory Shop", "I want to play the Kopitiam game"),
            AssistantSuggestion("Play another game", "What games can I play?")
        )
        Routes.KOPITIAM -> listOf(
            AssistantSuggestion("Guide me", "Guide me through this game"),
            AssistantSuggestion("What can I do?", "I don't know what to do")
        )
        Routes.REMINISCENCE -> listOf(
            AssistantSuggestion("I miss making kopi", "I miss making kopi"),
            AssistantSuggestion("What can I do?", "I don't know what to do")
        )
        Routes.MEMORIES -> listOf(
            AssistantSuggestion("Tell me a story", "Tell me a story"),
            AssistantSuggestion("I want to save a memory", "I want to tell you a story")
        )
        Routes.FAMILY -> listOf(
            AssistantSuggestion("Call my family", "I want to call my family"),
            AssistantSuggestion("Who is in my family?", "Tell me about my family")
        )
        Routes.REMINDERS -> listOf(
            AssistantSuggestion("What am I doing today?", "What am I doing today?"),
            AssistantSuggestion("What can I do?", "I don't know what to do")
        )
        Routes.PHONE_HELP -> listOf(
            AssistantSuggestion("Call my family", "I want to call my family"),
            AssistantSuggestion("Open WhatsApp", "Open WhatsApp")
        )
        Routes.CAREGIVER -> emptyList()
        else -> listOf(AssistantSuggestion("I'm bored", "I'm bored"))
    }
}

/** A suggested action shown to the user; submitting it uses the normal conversation path. */
data class AssistantSuggestion(val label: String, val message: String)

/**
 * Deterministic, local handling for a small set of orientation and navigation requests.
 * These are answered without any network request so simple guidance never depends on the
 * AI, and never triggers a model call for a one-tap navigation event.
 */
object QuickReplies {
    private val ORIENTATION = setOf(
        "what is this", "what is this screen", "where am i", "what can i do here",
        "what can i do", "i don't know what to do", "i do not know what to do",
        "i dont know what to do", "what should i do", "what should i do here",
        "help me", "i am confused", "i'm confused", "im confused", "confused",
        "guide me", "guide me through this game"
    )
    private val BACK = setOf(
        "take me back", "go back", "bring me back", "back", "take me home",
        "go home", "home", "back to talk", "go back to talking"
    )
    private val TODAY = setOf(
        "what am i doing today", "what's on today", "whats on today", "what is on today",
        "what do i have today", "what have i got today", "today's plan", "todays plan",
        "what is my plan today", "my day"
    )

    /**
     * Resolves a small set of simple requests locally. `reminders` comes from the saved
     * caregiver data; nothing is invented.
     */
    fun resolve(
        input: String,
        screen: AppScreenContext,
        reminders: List<Reminder>
    ): StructuredReply? {
        val text = input.trim().lowercase().trim('?', '.', '!', ' ')
        if (text.isEmpty()) return null
        if (text in ORIENTATION) {
            return StructuredReply(
                "You are on ${screen.screenName}. ${ScreenCatalog.orientation(screen.route)}",
                source = ReplySource.LOCAL
            )
        }
        if (text in BACK && screen.route != Routes.TALK) {
            return StructuredReply(
                "Okay. Let's go back to our conversation.",
                CompanionIntent.RETURN_TO_CONVERSATION,
                requiresConfirmation = true,
                source = ReplySource.LOCAL
            )
        }
        if (text in TODAY) return todayReply(reminders)
        return null
    }

    private fun todayReply(reminders: List<Reminder>): StructuredReply {
        if (reminders.isEmpty()) {
            return StructuredReply(
                "Nothing is saved in your reminders yet. Your family can add routines and reminders in Caregiver mode. Would you like me to open your reminders anyway?",
                CompanionIntent.VIEW_REMINDERS,
                requiresConfirmation = true,
                source = ReplySource.LOCAL
            )
        }
        val lines = reminders.take(4).joinToString(separator = ". ") { reminder ->
            listOfNotNull(
                reminder.title.takeIf { it.isNotBlank() },
                reminder.detail.takeIf { it.isNotBlank() }?.take(60)
            ).joinToString(": ")
        }
        return StructuredReply(
            "Here is what is saved: $lines. Would you like me to open your reminders?",
            CompanionIntent.VIEW_REMINDERS,
            requiresConfirmation = true,
            source = ReplySource.LOCAL
        )
    }
}
