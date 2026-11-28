package com.example.memorybridge

import java.util.Locale

/** Deterministic local companion used whenever online inference is disabled or unavailable. */
object Companion {
    private fun hasAny(text: String, vararg words: String) = words.any { text.contains(it) }

    fun greeting(name: String?): String =
        "Hello ${name?.takeIf { it.isNotBlank() } ?: "friend"}! " +
            "I am your AI companion, not a person. How are you today?"

    fun reply(
        input: String,
        snapshot: PersonalSnapshot,
        context: RetrievedContext = LocalRetriever.retrieve(input, snapshot)
    ): StructuredReply {
        val text = input.lowercase(Locale.ROOT).trim()
        if (text.isEmpty()) return StructuredReply("I'm listening.", source = ReplySource.OFFLINE_FALLBACK)

        if (hasAny(text, "stop", "no more", "leave me alone", "end conversation")) {
            return StructuredReply(
                "Okay. I will stop now. You can start a new conversation whenever you want.",
                CompanionIntent.STOP,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "suggest", "bored", "what can i do", "what should i do")) {
            return StructuredReply(
                deterministicSuggestion(snapshot),
                CompanionIntent.SUGGEST_ACTIVITY,
                parameters = suggestionParameters(snapshot),
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "sad", "lonely", "alone", "tired")) {
            return StructuredReply(
                "I'm sorry you feel that way. I am an AI and cannot replace your family. Would you like to look at your family together?",
                CompanionIntent.OPEN_FAMILY,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "story", "tell you", "let me tell")) {
            return StructuredReply(
                "I would like to hear it. Please share one story. I will ask before saving it.",
                CompanionIntent.START_STORYTELLING,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "making kopi", "make kopi", "miss kopi", "movement memory", "reminiscence")) {
            return StructuredReply(
                "Making kopi sounds familiar. Would you like to open Movement Memories?",
                CompanionIntent.OPEN_REMINISCENCE,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "hawker game", "hawker centre game", "chicken rice game")) {
            return StructuredReply(
                "Would you like to open the Hawker Centre game?",
                CompanionIntent.OPEN_HAWKER_GAME,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "game", "play", "puzzle")) {
            return StructuredReply(
                "Would you like to open Play Games?",
                CompanionIntent.OPEN_GAMES,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "show my memories", "working life memories", "life memory", "memory tree")) {
            return StructuredReply(
                "Would you like to open your life memories?",
                CompanionIntent.OPEN_MEMORIES,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "call", "phone", "message", "whatsapp")) {
            return StructuredReply(
                "I can show you the phone steps. Would you like to open Phone Help?",
                CompanionIntent.OPEN_PHONE_HELP,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }

        val namedPerson = snapshot.people.firstOrNull { text.contains(it.name.lowercase(Locale.ROOT)) }
        if (namedPerson != null) {
            return StructuredReply(
                "${namedPerson.name} is your ${namedPerson.relation}. ${namedPerson.note} Would you like to look at your family?",
                CompanionIntent.OPEN_FAMILY,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }

        if (hasAny(text, "what did i do", "my job", "my work", "occupation", "career")) {
            val occupation = snapshot.occupation
            if (!occupation.isNullOrBlank()) {
                val workMemory = context.items.firstOrNull { it.kind == ContextKind.MEMORY }
                val detail = workMemory?.let { " You also saved this memory: ${it.content}" }.orEmpty()
                return StructuredReply(
                    "Your saved profile says you were a $occupation.$detail",
                    source = ReplySource.OFFLINE_FALLBACK
                )
            }
        }

        context.items.firstOrNull { it.kind == ContextKind.MEMORY }?.let { memory ->
            return StructuredReply(
                "I found this in your saved memories, \"${memory.label.substringAfter(": ")}\": ${memory.content}",
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        context.items.firstOrNull { it.kind == ContextKind.PERSON }?.let { person ->
            return StructuredReply(
                "I found this saved family information: ${person.label}. ${person.content}",
                source = ReplySource.OFFLINE_FALLBACK
            )
        }

        if (hasAny(text, "memory", "remember", "when did i", "did i", "my past")) {
            return StructuredReply(
                "I do not have an approved memory about that. I will not guess. Would you like to tell me one story?",
                CompanionIntent.START_STORYTELLING,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "family", "daughter", "son", "grand", "wife", "husband")) {
            return StructuredReply(
                "I do not have enough saved information to answer that. Would you like to look at your family list?",
                CompanionIntent.OPEN_FAMILY,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "hello", "hi", "good morning", "good evening")) {
            return StructuredReply("Hello! How are you feeling today?", source = ReplySource.OFFLINE_FALLBACK)
        }

        return StructuredReply(
            "I cannot reach the full online conversation right now, but I am here with you. Would you like a game, a saved memory, or Phone Help?",
            source = ReplySource.OFFLINE_FALLBACK
        )
    }

    private fun deterministicSuggestion(snapshot: PersonalSnapshot): String {
        val hobby = snapshot.memories.firstOrNull { it.category.equals("Hobbies", ignoreCase = true) }
        if (hobby != null) return "You saved a memory called \"${hobby.title}\". Would you like to talk about it today?"
        val person = snapshot.people.firstOrNull()
        if (person != null) return "Would you like to call ${person.name} or look at your family together?"
        return "Would you like to play a short game today?"
    }

    private fun suggestionParameters(snapshot: PersonalSnapshot): Map<String, String> {
        val hobbyText = snapshot.memories
            .firstOrNull { it.category.equals("Hobbies", ignoreCase = true) }
            ?.let { "${it.title} ${it.story}" }?.lowercase().orEmpty()
        return when {
            "kopi" in hobbyText || "garden" in hobbyText -> mapOf("activity" to "reminiscence")
            snapshot.memories.any { "hawker" in (it.title + it.story).lowercase() } -> mapOf("activity" to "hawker")
            else -> mapOf("activity" to "games")
        }
    }
}
