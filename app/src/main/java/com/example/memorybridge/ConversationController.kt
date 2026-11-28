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

enum class ConversationStatus { IDLE, PROCESSING, ERROR, ENDED }

/** App-scoped conversation state. MemoryBridgeApp retains one instance while screens change. */
class ConversationController(
    private val store: Store,
    private val inferenceClient: InferenceClient,
    private val initialName: String?
) {
    val messages = mutableStateListOf<ChatMessage>()

    var status by mutableStateOf(ConversationStatus.IDLE)
        private set
    var lastError by mutableStateOf<String?>(null)
        private set
    var onlineConsent by mutableStateOf(false)
        private set
    var pendingRoute by mutableStateOf<String?>(null)
        private set
    var awaitingStory by mutableStateOf(false)
        private set
    var pendingStory by mutableStateOf<String?>(null)
        private set

    private var activeJob: Job? = null

    val onlineConfigured: Boolean get() = inferenceClient.isConfigured
    val isProcessing: Boolean get() = status == ConversationStatus.PROCESSING
    val hasEnded: Boolean get() = status == ConversationStatus.ENDED

    init {
        addGreeting()
    }

    fun updateOnlineConsent(enabled: Boolean) {
        onlineConsent = enabled && onlineConfigured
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
        status = ConversationStatus.PROCESSING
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
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                lastError = "Something went wrong. I will stay in offline mode."
                val fallback = withContext(Dispatchers.IO) {
                    val fresh = store.personalSnapshot()
                    Companion.reply(input, fresh)
                }
                applyResponse(fallback)
                status = ConversationStatus.ERROR
            } finally {
                activeJob = null
                if (status == ConversationStatus.PROCESSING || status == ConversationStatus.ERROR) {
                    status = ConversationStatus.IDLE
                }
            }
        }
        return true
    }

    fun cancelPending() {
        if (!isProcessing) return
        activeJob?.cancel()
        activeJob = null
        status = ConversationStatus.IDLE
        lastError = null
        messages += ChatMessage(ChatRole.ASSISTANT, "I stopped that request.", ReplySource.LOCAL)
    }

    fun endConversation() {
        activeJob?.cancel()
        activeJob = null
        pendingRoute = null
        awaitingStory = false
        pendingStory = null
        status = ConversationStatus.ENDED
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
        awaitingStory = false
        pendingStory = null
        lastError = null
        status = ConversationStatus.IDLE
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
        status = ConversationStatus.PROCESSING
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
                status = ConversationStatus.IDLE
            }
        }
    }

    fun declinePendingStory() {
        pendingStory = null
        messages += ChatMessage(ChatRole.ASSISTANT, "Okay, I did not save it.", ReplySource.LOCAL)
    }

    private fun applyResponse(response: StructuredReply) {
        messages += ChatMessage(ChatRole.ASSISTANT, response.reply, response.source)
        when (response.intent) {
            CompanionIntent.STOP -> status = ConversationStatus.ENDED
            CompanionIntent.START_STORYTELLING -> awaitingStory = true
            else -> routeFor(response.intent)?.let { pendingRoute = it }
        }
    }

    private fun addGreeting() {
        messages += ChatMessage(ChatRole.ASSISTANT, Companion.greeting(initialName), ReplySource.LOCAL)
    }

    private fun routeFor(intent: CompanionIntent): String? = when (intent) {
        CompanionIntent.OPEN_GAMES,
        CompanionIntent.OPEN_HAWKER_GAME,
        CompanionIntent.OPEN_REMINISCENCE -> Routes.GAMES
        CompanionIntent.OPEN_FAMILY -> Routes.FAMILY
        CompanionIntent.OPEN_MEMORIES -> Routes.MEMORIES
        CompanionIntent.OPEN_PHONE_HELP -> Routes.PHONE_HELP
        else -> null
    }
}
