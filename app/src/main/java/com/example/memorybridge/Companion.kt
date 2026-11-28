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
        if (hasAny(text, "just want to talk", "just talk", "chat with me", "keep talking")) {
            return StructuredReply(
                "Of course. We can simply talk. What would you like to chat about?",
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
        // Phase 8: the teammate's Kopitiam Memory Shop (camera hand-tracking coffee game).
        if (hasAny(text, "kopitiam game", "kopitiam memory shop", "memory shop", "coffee shop game", "make breakfast game")) {
            return StructuredReply(
                "Would you like to open the Kopitiam Memory Shop? You can make kopi and toast with your hands, or by touch.",
                CompanionIntent.OPEN_KOPITIAM,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        if (hasAny(text, "reminders", "my reminders", "appointments", "my routine", "daily routine", "today's plan", "todays plan", "what's on today", "whats on today", "what is on today")) {
            return StructuredReply(
                "Let me show your reminders and appointments.",
                CompanionIntent.VIEW_REMINDERS,
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }
        // Phase 7: opening a well-known app, falling back to phone help guidance.
        val openAppMatch = Regex("open (the |my |)(\\w+)").find(text)?.groupValues?.get(2)
        if (openAppMatch != null && hasAny(text, "open", "launch", "start")) {
            val matcher = listOf(
                "whatsapp" to "whatsapp", "youtube" to "youtube", "camera" to "camera",
                "photos" to "photos", "photo" to "photos", "gallery" to "photos",
                "music" to "music", "clock" to "clock", "alarm" to "clock",
                "weather" to "weather", "calculator" to "calculator", "calendar" to "calendar",
                "messages" to "messages", "message" to "messages", "sms" to "messages",
                "phone" to "phone", "browser" to "browser"
            ).firstOrNull { (word, _) -> openAppMatch.contains(word) }
            if (matcher != null && AppCatalog.resolve(matcher.second) != null) {
                val entry = AppCatalog.resolve(matcher.second)!!
                return StructuredReply(
                    "${entry.confirmQuestion}",
                    CompanionIntent.OPEN_APP,
                    parameters = mapOf("app" to entry.key),
                    requiresConfirmation = true,
                    source = ReplySource.OFFLINE_FALLBACK
                )
            }
        }
        // Phase 7: request to call a saved family member or doctor. The controller resolves
        // the exact person, asks for confirmation, and handles missing numbers or ambiguity.
        if (hasAny(text, "call", "ring", "dial") && !hasAny(text, "game", "activity", "recall")) {
            val cleaned = text
                .replace(Regex("^(please |can you |could you |i want to |i would like to |help me |i'd like to )+"), "")
                .replace(Regex("( for me| please| now)+$"), "")
            val name = Regex("(?:call|ring|dial) (?:my |the |a |an )?([\\w' -]+)")
                .find(cleaned)?.groupValues?.get(1)?.trim()
            val matched = SmartphoneActionResolver.matchPerson(name, snapshot.people)
            return if (matched.size == 1) {
                StructuredReply(
                    "Okay, let me check ${matched.first().name}'s number.",
                    CompanionIntent.CALL_PERSON,
                    parameters = mapOf("personName" to matched.first().name),
                    requiresConfirmation = true,
                    source = ReplySource.OFFLINE_FALLBACK
                )
            } else {
                StructuredReply(
                    "Okay, let me see who you would like to call.",
                    CompanionIntent.CALL_PERSON,
                    requiresConfirmation = true,
                    source = ReplySource.OFFLINE_FALLBACK
                )
            }
        }
        if (hasAny(text, "whatsapp", "video call", "facetime")) {
            return StructuredReply(
                "I can show you the phone steps. Would you like to open Phone Help?",
                CompanionIntent.OPEN_PHONE_HELP,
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
        if (hasAny(text, "phone help", "how do i call", "how to call", "show me how to call", "help me call", "help me use the phone", "how to use the phone", "how do i use the phone", "how to use my phone", "how do i use my phone")) {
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
                parameters = mapOf("personName" to namedPerson.name),
                requiresConfirmation = true,
                source = ReplySource.OFFLINE_FALLBACK
            )
        }

        val relatedPerson = snapshot.people.firstOrNull { person ->
            val relation = person.relation.lowercase(Locale.ROOT)
            relation.split(" ").any { it.length > 3 && text.contains(it) }
        }
        if (relatedPerson != null) {
            return StructuredReply(
                "${relatedPerson.name} is your ${relatedPerson.relation}. ${relatedPerson.note} Would you like to see ${relatedPerson.name}'s profile?",
                CompanionIntent.OPEN_FAMILY,
                parameters = mapOf("personName" to relatedPerson.name),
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
