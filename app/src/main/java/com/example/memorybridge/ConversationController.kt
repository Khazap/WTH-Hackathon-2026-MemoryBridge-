package com.example.memorybridge

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** App-scoped conversation state. MemoryBridgeApp retains one instance while screens change. */
class ConversationController(
    private val store: Store,
    private val inferenceClient: InferenceClient,
    private val initialName: String?,
    private val screenContext: () -> AppScreenContext = { AssistantContextHolder.current }
) {
    val messages = mutableStateListOf<ChatMessage>()

    var companionState by mutableStateOf(CompanionState.IDLE)
        private set
    var hasEnded by mutableStateOf(false)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set
    var onlineConsent by mutableStateOf(
        inferenceClient.isConfigured && store.getProfile("online_ai_enabled") != "false"
    )
        private set
    var pendingRoute by mutableStateOf<String?>(null)
        private set

    /**
     * A screen the user directly asked for ("open my games"). The surface navigates once the
     * spoken reply ("Opening Games for you") finishes. Suggestions still use [pendingRoute].
     */
    var autoRoute by mutableStateOf<String?>(null)
        private set

    fun takeAutoRoute(): String? = autoRoute.also { autoRoute = null }
    var pendingSmartphoneAction by mutableStateOf<SmartphoneAction?>(null)
        private set
    var pendingClarification by mutableStateOf<SmartphoneResolution.Ambiguous?>(null)
        private set
    var awaitingStory by mutableStateOf(false)
        private set
    var pendingStory by mutableStateOf<String?>(null)
        private set

    /**
     * Hardware dock conversation state. True while a dock-initiated conversation session is
     * active. Distinguished from a microphone recording: the session persists between
     * recording turns (context kept), while [RecordingBus.active] tracks the actual mic.
     * While a hardware session is active, surfaces suppress automatic relistening: every
     * recording turn must be started by an explicit button press.
     */
    var hardwareSessionActive by mutableStateOf(false)
        private set

    /** One-shot request from the hardware start flow: listen once the greeting speech ends. */
    var listenAfterSpeech by mutableStateOf(false)
        private set

    private var activeJob: Job? = null

    val onlineConfigured: Boolean get() = inferenceClient.isConfigured
    val isProcessing: Boolean get() = companionState == CompanionState.PROCESSING

    init {
        addGreeting()
    }

    fun updateOnlineConsent(enabled: Boolean) {
        onlineConsent = enabled && onlineConfigured
        store.setProfile("online_ai_enabled", onlineConsent.toString())
        lastError = null
    }

    fun submit(rawInput: String, scope: CoroutineScope): Boolean {
        val input = rawInput.trim()
        if (input.isEmpty()) {
            lastError = "Please type a message first."
            return false
        }
        if (isProcessing || hasEnded) return false

        lastError = null
        pendingRoute = null
        autoRoute = null
        val clarification = pendingClarification
        if (clarification != null) {
            pendingClarification = null
            // The previous assistant message asked which saved person the user meant.
            val clarified = SmartphoneActionResolver.matchPerson(input, clarification.options)
            if (clarified.size == 1) {
                messages += ChatMessage(ChatRole.USER, input)
                val resolution = SmartphoneActionResolver.resolveCall(clarified.first().name, store.people())
                applySmartphoneResolution(resolution)
                return true
            }
        }
        messages += ChatMessage(ChatRole.USER, input)

        if (awaitingStory) {
            awaitingStory = false
            pendingStory = input
            messages += ChatMessage(
                ChatRole.ASSISTANT,
                "Thank you for sharing that. Would you like me to save this story?",
                ReplySource.LOCAL
            )
            scope.launch(Dispatchers.IO) { store.bump("talk") }
            return true
        }

        val historySource = messages.dropLast(1)
        companionState = CompanionState.PROCESSING
        activeJob = scope.launch {
            try {
                val preamble = withContext(Dispatchers.IO) {
                    store.bump("talk")
                    val fresh = store.personalSnapshot()
                    RequestPreamble(
                        snapshot = fresh,
                        context = LocalRetriever.retrieve(input, fresh),
                        screen = screenContext(),
                        reminders = store.reminders()
                    )
                }
                val snapshot = preamble.snapshot
                val context = preamble.context
                val screen = preamble.screen
                // Phase 9: simple orientation, back, and today's plan requests are answered locally
                // and deterministically, without a model call or network round trip.
                val quickReply = QuickReplies.resolve(input, screen, preamble.reminders)
                if (quickReply != null) {
                    applyResponse(quickReply)
                    return@launch
                }
                val history = ConversationHistory.bounded(historySource)
                val contextWithScreen = context.let {
                    RetrievedContext(
                        it.items,
                        it.promptText + "\n- [screen] " + screen.promptLine,
                        it.hasPersonalData
                    )
                }
                if (!onlineConfigured || !onlineConsent) {
                    val key = if (!onlineConfigured) AssistantMessages.NOT_SET_UP else AssistantMessages.TURNED_OFF
                    applyResponse(StructuredReply(AssistantMessages.get(key, snapshot.language), source = ReplySource.LOCAL))
                    return@launch
                }
                val response = try {
                    AnnouncedAction.repair(
                        inferenceClient.generate(
                            InferenceRequest(input, snapshot.language, history, contextWithScreen)
                        )
                    )
                } catch (error: InferenceException) {
                    MemoryKakiAiLog.warn("Online inference failed code=${error.code} retryable=${error.retryable}", error)
                    applyResponse(
                        StructuredReply(AssistantMessages.get(AssistantMessages.CANNOT_CONNECT, snapshot.language), source = ReplySource.LOCAL)
                    )
                    return@launch
                }
                applyResponse(response)
                resolveSmartphoneAction(response, snapshot.people)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                MemoryKakiAiLog.error("Unexpected conversation failure")
                val language = store.getProfile("language") ?: "English"
                applyResponse(
                    StructuredReply(AssistantMessages.get(AssistantMessages.CANNOT_CONNECT, language), source = ReplySource.LOCAL)
                )
            } finally {
                activeJob = null
                if (companionState == CompanionState.PROCESSING || companionState == CompanionState.ERROR) {
                    companionState = CompanionState.IDLE
                }
            }
        }
        return true
    }

    fun cancelPending() {
        if (!isProcessing) return
        activeJob?.cancel()
        activeJob = null
        companionState = CompanionState.IDLE
        lastError = null
        messages += ChatMessage(ChatRole.ASSISTANT, "I stopped that request.", ReplySource.LOCAL)
    }

    fun endConversation() {
        activeJob?.cancel()
        activeJob = null
        pendingRoute = null
        pendingSmartphoneAction = null
        pendingClarification = null
        awaitingStory = false
        pendingStory = null
        hardwareSessionActive = false
        listenAfterSpeech = false
        hasEnded = true
        companionState = CompanionState.IDLE
        messages += ChatMessage(
            ChatRole.ASSISTANT,
            "Okay. I will stop now. Start a new conversation whenever you want.",
            ReplySource.LOCAL
        )
    }

    fun reset() {
        activeJob?.cancel()
        activeJob = null
        messages.clear()
        pendingRoute = null
        autoRoute = null
        pendingSmartphoneAction = null
        pendingClarification = null
        awaitingStory = false
        pendingStory = null
        hardwareSessionActive = false
        listenAfterSpeech = false
        lastError = null
        hasEnded = false
        companionState = CompanionState.IDLE
        addGreeting()
    }

    /**
     * Hardware dock session start (first press, no active session). Initialises the session,
     * gathers personal and current-screen context, and queues a short personalised opening
     * line. The active surface speaks it; the microphone opens only when the speech ends
     * (see [consumeListenAfterSpeech]) so the user never has to press the button again
     * after the initial greeting. Subsequent presses go straight to the microphone
     * ([ConversationController.beginListening]); the greeting is never repeated.
     */
    fun beginHardwareSession() {
        if (hardwareSessionActive || isProcessing) return
        if (hasEnded) reset() // a fresh session reuses the existing conversation reset path
        hardwareSessionActive = true
        val name = store.getProfile("name")?.trim()?.takeIf { it.isNotBlank() }
        val screen = screenContext()
        val screenLine = if (screen.route == Routes.TALK) "" else "You are on ${screen.screenName}. "
        messages += ChatMessage(
            ChatRole.ASSISTANT,
            "Hello${name?.let { " $it" } ?: ""}. $screenLine" +
                "I will listen when I finish speaking, so just tell me what you would like.",
            ReplySource.LOCAL
        )
        requestListenAfterSpeech()
    }

    /** Ends the hardware session (mic turns stay manual-by-press until this is called). */
    fun endHardwareSession() {
        hardwareSessionActive = false
        listenAfterSpeech = false
    }

    /** Hardware start flow: the microphone should open as soon as the greeting speech ends. */
    fun requestListenAfterSpeech() { listenAfterSpeech = true }

    /** The active surface consumes this exactly once when its speech finishes. */
    fun consumeListenAfterSpeech(): Boolean = listenAfterSpeech.also { listenAfterSpeech = false }

    fun acceptPendingRoute(): String? = pendingRoute.also { pendingRoute = null }

    fun declinePendingRoute() {
        pendingRoute = null
        messages += ChatMessage(ChatRole.ASSISTANT, "Okay, we can stay here.", ReplySource.LOCAL)
    }

    fun savePendingStory(scope: CoroutineScope) {
        val story = pendingStory ?: return
        pendingStory = null
        companionState = CompanionState.PROCESSING
        activeJob = scope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val title = story.take(30).trimEnd() + if (story.length > 30) "…" else ""
                    store.addMemory("Stories", title, story)
                }
                messages += ChatMessage(
                    ChatRole.ASSISTANT,
                    "I saved your story locally. Your family can find it in Caregiver mode.",
                    ReplySource.LOCAL
                )
            } finally {
                activeJob = null
                companionState = CompanionState.IDLE
            }
        }
    }

    fun declinePendingStory() {
        pendingStory = null
        messages += ChatMessage(ChatRole.ASSISTANT, "Okay, I did not save it.", ReplySource.LOCAL)
    }

    data class PendingActionResult(val handled: Boolean, val route: String? = null, val action: SmartphoneAction? = null)

    /** Handles short spoken/touch confirmations without sending a second model request. */
    fun respondToPendingAction(rawInput: String, scope: CoroutineScope): PendingActionResult {
        val text = rawInput.trim().lowercase()
        val hasPending = pendingSmartphoneAction != null || pendingRoute != null || pendingStory != null
        val answer = if (hasPending) ConfirmationWords.classify(text) else null
        val yes = answer == true
        val no = answer == false
        if (text in setOf("stop", "end", "stop conversation")) {
            messages += ChatMessage(ChatRole.USER, rawInput.trim())
            endConversation()
            return PendingActionResult(true)
        }
        if (!yes && !no) return PendingActionResult(false)

        messages += ChatMessage(ChatRole.USER, rawInput.trim())
        val action = pendingSmartphoneAction
        if (action != null) {
            return if (yes) {
                messages += ChatMessage(ChatRole.ASSISTANT, "Okay, opening it now.", ReplySource.LOCAL)
                PendingActionResult(true, action = takeSmartphoneAction())
            } else {
                declineSmartphoneAction()
                PendingActionResult(true)
            }
        }
        pendingRoute?.let { route ->
            return if (yes) {
                pendingRoute = null
                messages += ChatMessage(ChatRole.ASSISTANT, "Okay, opening it now.", ReplySource.LOCAL)
                PendingActionResult(true, route)
            } else {
                declinePendingRoute()
                PendingActionResult(true)
            }
        }
        if (pendingStory != null) {
            if (yes) savePendingStory(scope) else declinePendingStory()
            return PendingActionResult(true)
        }
        return PendingActionResult(false)
    }

    /**
     * Phase 7: after an online or offline reply, resolve any requested smartphone action
     * against the user's actual saved data. Missing or ambiguous requests are explained
     * rather than guessed; valid actions always require explicit confirmation.
     */
    private fun resolveSmartphoneAction(response: StructuredReply, people: List<Person>) {
        when (response.intent) {
            CompanionIntent.CALL_PERSON -> {
                val name = response.parameters["personName"]
                    ?: response.parameters["person"]
                applySmartphoneResolution(SmartphoneActionResolver.resolveCall(name, people))
            }
            CompanionIntent.OPEN_APP -> {
                val entry = AppCatalog.resolve(response.parameters["app"] ?: response.parameters["appName"])
                if (entry == null) {
                    messages += ChatMessage(
                        ChatRole.ASSISTANT,
                        "I cannot open that app from here. I can open the phone, messages, WhatsApp, the camera, your photos, YouTube, music, the clock, or the weather. Which one would you like?",
                        ReplySource.LOCAL
                    )
                } else {
                    pendingSmartphoneAction = SmartphoneAction.OpenApp(entry)
                    messages += ChatMessage(
                        ChatRole.ASSISTANT,
                        entry.confirmQuestion,
                        ReplySource.LOCAL
                    )
                }
            }
            else -> Unit
        }
    }

    /** Applies a resolved call request: ask for confirmation, or explain what is missing. */    private fun applySmartphoneResolution(resolution: SmartphoneResolution) {
        when (resolution) {
            is SmartphoneResolution.Ready -> {
                pendingSmartphoneAction = resolution.action
                messages += ChatMessage(ChatRole.ASSISTANT, resolution.explanation, ReplySource.LOCAL)
            }
            is SmartphoneResolution.Ambiguous -> {
                pendingClarification = resolution
                messages += ChatMessage(ChatRole.ASSISTANT, resolution.question, ReplySource.LOCAL)
            }
            is SmartphoneResolution.NotAvailable ->
                messages += ChatMessage(ChatRole.ASSISTANT, resolution.message, ReplySource.LOCAL)
        }
    }

    /** Consumes the confirmed smartphone action exactly once (duplicate prevention). */
    fun takeSmartphoneAction(): SmartphoneAction? {
        val action = pendingSmartphoneAction ?: return null
        pendingSmartphoneAction = null
        return action
    }

    fun declineSmartphoneAction() {
        pendingSmartphoneAction = null
        messages += ChatMessage(ChatRole.ASSISTANT, "Okay, I will not do that.", ReplySource.LOCAL)
    }

    /** Reports the outcome of a confirmed action after the UI attempted to execute it. */
    fun reportActionExecution(message: String) {
        messages += ChatMessage(ChatRole.ASSISTANT, message, ReplySource.LOCAL)
    }

    /**
     * Cross-screen assistant activation requests (dock button, pet, debug shortcut). Host
     * screens observe this counter and start listening — no second assistant is created.
     */
    var activationRequest by mutableStateOf(0)
        private set

    /** Cross-screen stop requests: the active voice session stops wherever it is running. */
    var stopRequest by mutableStateOf(0)
        private set

    fun requestActivation() { activationRequest++ }

    fun requestStop() {
        if (companionState == CompanionState.PROCESSING) cancelPending()
        stopRequest++
    }

    private fun applyResponse(response: StructuredReply) {
        messages += ChatMessage(ChatRole.ASSISTANT, response.reply, response.source)
        when (response.intent) {
            CompanionIntent.STOP -> {
                hasEnded = true
                companionState = CompanionState.IDLE
            }
            CompanionIntent.START_STORYTELLING -> awaitingStory = true
            else -> {
                val dispatched = ConversationalIntentDispatcher.dispatch(response)
                val route = dispatched.route
                if (route != null) {
                    if (dispatched.requiresConfirmation) pendingRoute = route else autoRoute = route
                }
            }
        }
    }

    fun beginListening(): Boolean {
        if (hasEnded || isProcessing || companionState == CompanionState.SPEAKING) return false
        lastError = null
        companionState = CompanionState.LISTENING
        return true
    }

    fun finishListening() {
        if (companionState == CompanionState.LISTENING) companionState = CompanionState.IDLE
    }

    fun beginSpeaking() {
        if (!hasEnded && companionState != CompanionState.LISTENING) companionState = CompanionState.SPEAKING
    }

    fun finishSpeaking() {
        if (companionState == CompanionState.SPEAKING) companionState = CompanionState.IDLE
    }

    fun reportVoiceError(message: String) {
        lastError = message
        companionState = CompanionState.ERROR
    }

    fun clearVoiceError() {
        if (companionState == CompanionState.ERROR) companionState = CompanionState.IDLE
    }

    /** The most recent assistant message, for compact assistance surfaces. */
    fun lastAssistantMessage(): String =
        messages.lastOrNull { it.role == ChatRole.ASSISTANT }?.text.orEmpty()

    private fun addGreeting() {
        messages += ChatMessage(ChatRole.ASSISTANT, Companion.greeting(initialName), ReplySource.LOCAL)
    }

}

/** Fresh data gathered off the main thread before each conversation turn. */
private data class RequestPreamble(
    val snapshot: PersonalSnapshot,
    val context: RetrievedContext,
    val screen: AppScreenContext,
    val reminders: List<Reminder>
)
