package com.example.memorybridge

import android.content.Context
import android.content.Intent

enum class ActivationSource { TALK_BUTTON, PET, SCHEDULED_INVITATION, FUTURE_HARDWARE }

/**
 * One public entry point for external companion activation. Activating the screen never starts the
 * microphone unless the caller explicitly requests it; permission is still checked in TalkScreen.
 */
object CompanionActivation {
    const val EXTRA_SOURCE = "companion_activation_source"
    const val EXTRA_START_LISTENING = "companion_start_listening"

    fun intent(
        context: Context,
        source: ActivationSource,
        startListening: Boolean = false
    ): Intent = Intent(context, MainActivity::class.java).apply {
        putExtra("route", Routes.TALK)
        putExtra(EXTRA_SOURCE, source.name)
        putExtra(EXTRA_START_LISTENING, startListening)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
    }

    fun open(context: Context, source: ActivationSource, startListening: Boolean = false) {
        context.startActivity(intent(context, source, startListening))
    }
}

/**
 * The voice controls the currently on-screen assistant surface (TalkScreen or the contextual
 * assistant sheet) publishes to the rest of the app. External triggers — the hardware dock
 * button — route through this single registry, so they always reach the one shared
 * ConversationController and can never create a second assistant.
 */
class VoiceHost(
    val startListening: () -> Unit,
    val stopListeningAndSubmit: () -> Unit,
    val stopSession: () -> Unit
)

data class DispatchedIntent(
    val route: String?,
    val requiresConfirmation: Boolean
)

/** Strict allow-list between model output and app navigation. */
object ConversationalIntentDispatcher {
    fun dispatch(reply: StructuredReply): DispatchedIntent {
        val route = when (reply.intent) {
            CompanionIntent.OPEN_GAMES -> Routes.GAMES
            CompanionIntent.OPEN_HAWKER_GAME -> Routes.HAWKER
            CompanionIntent.OPEN_KOPITIAM -> Routes.KOPITIAM
            CompanionIntent.OPEN_REMINISCENCE -> SensoryReminiscenceContract.route
            CompanionIntent.OPEN_FAMILY -> {
                val name = reply.parameters["personName"]?.trim()?.takeIf { it.isNotBlank() && it.length <= 80 }
                if (name == null) Routes.FAMILY else "${Routes.FAMILY}:${encodeRouteParameter(name)}"
            }
            CompanionIntent.OPEN_MEMORIES -> Routes.MEMORIES
            CompanionIntent.OPEN_PHONE_HELP -> Routes.PHONE_HELP
            CompanionIntent.VIEW_REMINDERS -> Routes.REMINDERS
            CompanionIntent.RETURN_TO_CONVERSATION -> Routes.TALK
            CompanionIntent.SUGGEST_ACTIVITY -> routeForSuggestion(reply.parameters)
            else -> null
        }
        // A direct request ("open my games") is the user's consent: navigate after saying so.
        // The AI's own suggestions, and anything the model flags, still ask first.
        val direct = reply.intent != CompanionIntent.SUGGEST_ACTIVITY && !reply.requiresConfirmation
        return DispatchedIntent(route, route != null && !direct)
    }

    private fun routeForSuggestion(parameters: Map<String, String>): String = when (
        parameters["activity"]?.trim()?.lowercase()
    ) {
        "hawker", "hawker_game" -> Routes.HAWKER
        "kopitiam", "kopitiam game", "memory shop" -> Routes.KOPITIAM
        "reminiscence", "kopi", "movement" -> Routes.REMINISCENCE
        "family" -> Routes.FAMILY
        "memories", "memory" -> Routes.MEMORIES
        "phone", "phone_help" -> Routes.PHONE_HELP
        else -> Routes.GAMES
    }

    private fun encodeRouteParameter(value: String): String =
        java.net.URLEncoder.encode(value, Charsets.UTF_8.name()).replace("+", "%20")
}

/** Raphael can call this route after recognising a gesture; recognition remains out of scope. */
object SensoryReminiscenceContract {
    const val route = Routes.REMINISCENCE
    const val GESTURE_KOPI_POUR = "kopi_pour"
    const val GESTURE_STIR = "stir"
    const val GESTURE_WATER = "water"
}

/**
 * Natural yes/no answers to a pending question ("yes please", "ok lah", "not now", "不要").
 * Returns null when the reply is neither, so it goes to the AI as a normal message.
 */
object ConfirmationWords {
    private val no = listOf(
        "no", "nope", "not now", "not yet", "later", "don't", "do not", "dont", "cancel", "never mind",
        "nevermind", "no thanks", "不要", "不用", "不", "算了"
    )
    private val yes = listOf(
        "yes", "yeah", "yep", "yah", "ya", "ok", "okay", "sure", "alright", "all right", "please",
        "go ahead", "let's", "lets", "can", "of course", "good idea", "why not", "do it", "open it",
        "好", "可以", "要", "行", "对"
    )

    fun classify(raw: String): Boolean? {
        val text = raw.lowercase().replace(Regex("[^\\p{L}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()
        if (text.isEmpty() || text.split(' ').size > 8) return null
        fun matches(word: String) = if (word.any { it.code > 0x2E80 }) text.contains(word)
            else Regex("(^| )" + Regex.escape(word) + "( |$)").containsMatchIn(text)
        if (no.any(::matches)) return false
        if (yes.any(::matches)) return true
        return null
    }
}

/**
 * Safety net for model replies that announce an action in words ("Opening your games now")
 * but forget to attach the intent. Only plain announcements of the fixed, allow-listed
 * screens are repaired; questions and anything else stay as chat.
 */
object AnnouncedAction {
    private val announcement = Regex(
        "\\b(opening|i('ll| will) open|let me open|let's open|taking you to|bringing up|here (are|is) your)\\b",
        RegexOption.IGNORE_CASE
    )
    private val targets = listOf(
        Regex("\\bkopitiam|memory shop\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_KOPITIAM,
        Regex("\\bhawker\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_HAWKER_GAME,
        Regex("\\bgames?\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_GAMES,
        Regex("\\bmemor(y|ies)\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_MEMORIES,
        Regex("\\bfamily\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_FAMILY,
        Regex("\\breminders?\\b", RegexOption.IGNORE_CASE) to CompanionIntent.VIEW_REMINDERS,
        Regex("\\bphone help\\b", RegexOption.IGNORE_CASE) to CompanionIntent.OPEN_PHONE_HELP
    )

    fun repair(reply: StructuredReply): StructuredReply {
        if (reply.intent != CompanionIntent.CHAT || reply.reply.trimEnd().endsWith("?")) return reply
        val match = announcement.find(reply.reply) ?: return reply
        val rest = reply.reply.substring(match.range.first)
        val intent = targets.firstOrNull { it.first.containsMatchIn(rest) }?.second ?: return reply
        return reply.copy(intent = intent, requiresConfirmation = false)
    }
}

