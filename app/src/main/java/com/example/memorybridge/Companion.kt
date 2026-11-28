package com.example.memorybridge

/**
 * What the companion says back, plus optional follow-ups the user must agree to.
 * routeSuggestion: a screen we can open IF the user taps yes.
 * wantsStory: the next message the user types can be saved as a story IF they approve it.
 */
data class Reply(
    val text: String,
    val routeSuggestion: String? = null,
    val wantsStory: Boolean = false
)

/**
 * Local, rule-based companion. It looks up approved memories saved in the local database.
 * It is NOT a generative AI model. If nothing matches, it says so instead of inventing a memory.
 */
object Companion {

    private fun hasAny(text: String, vararg words: String) = words.any { text.contains(it) }

    fun greeting(store: Store): String {
        val name = store.getProfile("name") ?: "friend"
        return "Hello $name! I am your AI companion, not a person. How are you today?"
    }

    fun reply(input: String, store: Store): Reply {
        val t = input.lowercase().trim()
        if (t.isEmpty()) return Reply("I'm listening.")

        if (hasAny(t, "suggest", "bored", "what can i do", "what should i do")) {
            return Reply("Here is an idea. " + Suggestions.today(store))
        }
        if (hasAny(t, "sad", "lonely", "alone", "tired")) {
            return Reply(
                "I'm sorry you feel that way. I am an AI and cannot replace your family. " +
                    "Would you like to look at your family together?",
                Routes.FAMILY
            )
        }
        if (hasAny(t, "story", "tell you", "let me tell")) {
            return Reply(
                "I would love to hear it. Please type your story. I will only save it if you say yes.",
                wantsStory = true
            )
        }
        if (hasAny(t, "game", "play", "puzzle")) {
            return Reply("Would you like to play a game? I can open Play Games for you.", Routes.GAMES)
        }
        if (hasAny(t, "call", "phone", "message", "whatsapp")) {
            return Reply("I can show you how to do that step by step.", Routes.PHONE_HELP)
        }

        // A family member named in the message
        val person = store.people().firstOrNull { t.contains(it.name.lowercase()) }
        if (person != null) {
            return Reply(
                "${person.name} is your ${person.relation}. ${person.note} Shall we look at your family?",
                Routes.FAMILY
            )
        }

        // What did I do / my job
        if (hasAny(t, "what did i do", "my job", "my work", "when i was young", "younger")) {
            val job = store.getProfile("occupation")
            val jobMemory = store.memories().firstOrNull { it.category == "Working life" }
            if (job != null) {
                val extra = if (jobMemory != null) " You told me: ${jobMemory.story}" else ""
                return Reply("You are a $job.$extra")
            }
        }

        // Keyword match against saved memories
        val words = t.split(Regex("[^a-z0-9]+")).filter { it.length > 3 }.toSet()
        val best = store.memories()
            .map { m ->
                val haystack = (m.title + " " + m.story).lowercase()
                m to words.count { w -> haystack.contains(w) }
            }
            .filter { it.second > 0 }
            .maxByOrNull { it.second }
        if (best != null) {
            return Reply("This is saved in your memories, \"${best.first.title}\": ${best.first.story}")
        }

        if (hasAny(t, "memory", "memories", "photo")) {
            return Reply("Shall we look at your memories together?", Routes.MEMORIES)
        }
        if (hasAny(t, "family", "daughter", "son", "grand", "wife", "husband")) {
            return Reply("Shall we look at your family together?", Routes.FAMILY)
        }
        if (hasAny(t, "hello", "hi", "good morning", "good evening")) {
            return Reply("Hello! What would you like to do today?")
        }

        return Reply(
            "I don't have anything saved about that yet. Would you like to tell me about it?",
            wantsStory = true
        )
    }
}
