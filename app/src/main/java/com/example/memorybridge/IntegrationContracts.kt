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
        return DispatchedIntent(route, route != null)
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
