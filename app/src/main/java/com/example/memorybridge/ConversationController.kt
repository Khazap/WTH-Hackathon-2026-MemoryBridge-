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
    private val initialName: String?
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
    var pendingSmartphoneAction by mutableStateOf<SmartphoneAction?>(null)
        private set
    var pendingClarification by mutableStateOf<SmartphoneResolution.Ambiguous?>(null)
        private set
    var awaitingStory by mutableStateOf(false)
        private set
    var pendingStory by mutableStateOf<String?>(null)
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
                val (snapshot, context) = withContext(Dispatchers.IO) {
                    store.bump("talk")
                    val fresh = store.personalSnapshot()
                    fresh to LocalRetriever.retrieve(input, fresh)
                }
                val history = ConversationHistory.bounded(historySource)
                val response = if (onlineConsent && onlineConfigured) {
                    try {
                        inferenceClient.generate(
                            InferenceRequest(input, snapshot.language, history, context)
                        )
                    } catch (error: InferenceException) {
                        MemoryKakiAiLog.warn("Online inference fallback code=${error.code} retryable=${error.retryable}", error)
                        lastError = error.userMessage
                        val fallback = Companion.reply(input, snapshot, context)
                        fallback.copy(
                            reply = "${error.userMessage} I will use the offline helper instead. ${fallback.reply}",
                            source = ReplySource.OFFLINE_FALLBACK
                        )
                    }
                } else {
                    Companion.reply(input, snapshot, context)
                }
                applyResponse(response)
                resolveSmartphoneAction(response, snapshot.people)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                MemoryKakiAiLog.error("Unexpected conversation failure; using deterministic fallback")
                lastError = "Something went wrong. I will stay in offline mode."
                val fallback = withContext(Dispatchers.IO) {
                    val fresh = store.personalSnapshot()
                    Companion.reply(input, fresh)
                }
                applyResponse(fallback)
                companionState = CompanionState.ERROR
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
        pendingSmartphoneAction = null
        pendingClarification = null
        awaitingStory = false
        pendingStory = null
        lastError = null
        hasEnded = false
        companionState = CompanionState.IDLE
        addGreeting()
    }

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
        val yes = text in setOf("yes", "yes please", "okay", "ok", "sure", "please do", "好", "可以")
        val no = text in setOf("no", "no thanks", "cancel", "not now", "不要", "不用")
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

    /** Applies a resolved call request: ask for confirmation, or explain what is missing. */
    private fun applySmartphoneResolution(resolution: SmartphoneResolution) {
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

    private fun applyResponse(response: StructuredReply) {
        messages += ChatMessage(ChatRole.ASSISTANT, response.reply, response.source)
        when (response.intent) {
            CompanionIntent.STOP -> {
                hasEnded = true
                companionState = CompanionState.IDLE
            }
            CompanionIntent.START_STORYTELLING -> awaitingStory = true
            else -> ConversationalIntentDispatcher.dispatch(response).route?.let { pendingRoute = it }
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

    private fun addGreeting() {
        messages += ChatMessage(ChatRole.ASSISTANT, Companion.greeting(initialName), ReplySource.LOCAL)
    }

}
