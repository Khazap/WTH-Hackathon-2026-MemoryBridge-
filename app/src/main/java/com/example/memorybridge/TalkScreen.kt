package com.example.memorybridge

import android.Manifest
import android.content.pm.PackageManager
import android.media.ToneGenerator
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay

/** The primary elderly-facing screen: one companion, one conversation, no developer controls. */
@Composable
fun TalkScreen(
    store: Store,
    conversation: ConversationController,
    appScope: CoroutineScope,
    onBack: () -> Unit,
    go: (String) -> Unit,
    autoListenToken: Int = 0,
    registerVoiceHost: (VoiceHost?) -> Unit = {}
) {
    val context = LocalContext.current
    val language = store.getProfile("language") ?: "English"
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }
    var spokenCount by remember { mutableIntStateOf(conversation.messages.size) }
    var voiceSessionActive by rememberSaveable { mutableStateOf(false) }
    var startAfterPermission by remember { mutableStateOf(false) }
    var relistenSignal by remember { mutableIntStateOf(0) }
    // Hardware dock greeting flow: set when the greeting speech finishes, consumed delayed below.
    var hwListenSignal by remember { mutableIntStateOf(0) }
    var showAlternatives by rememberSaveable { mutableStateOf(false) }

    val output = rememberSpeechOutput(
        language = language,
        onStart = { conversation.beginSpeaking() },
        onDone = {
            conversation.finishSpeaking()
            // Hardware start flow: the greeting just finished — open the microphone now so
            // the user never has to press the button again after the initial greeting.
            if (conversation.consumeListenAfterSpeech() && !conversation.hasEnded) hwListenSignal++
            // Touch flow only: continuous mode relistens. Hardware sessions stay idle
            // until the next explicit button press.
            else if (!conversation.hardwareSessionActive && voiceSessionActive && !conversation.hasEnded) relistenSignal++
        },
        onError = {
            voiceSessionActive = false
            conversation.reportVoiceError(it)
        }
    )

    val submitText: (String) -> Unit = { raw ->
        val text = raw.trim()
        if (text.isNotEmpty()) {
            output.stop()
            conversation.finishSpeaking()
            val pending = conversation.respondToPendingAction(text, appScope)
            if (pending.handled) {
                input = ""
                pending.route?.let(go)
                pending.action?.let { action ->
                    val executed = SmartphoneActionExecutor.execute(context, action)
                    if (!executed) {
                        conversation.reportActionExecution(
                            "I could not open that just now. You can try again, or ask me for phone help."
                        )
                    }
                }
            } else if (conversation.submit(text, appScope)) input = ""
        }
    }

    val voiceInput = rememberVoiceInput(
        language = language,
        onResult = submitText,
        onError = {
            voiceSessionActive = false
            conversation.reportVoiceError(it)
        },
        onFinished = { conversation.finishListening() }
    )

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startAfterPermission = true
        else {
            voiceSessionActive = false
            conversation.reportVoiceError("Microphone permission was denied. You can still type below.")
        }
    }

    LaunchedEffect(Unit) {
        conversation.updateOnlineConsent(store.getProfile("online_ai_enabled") != "false")
    }

    fun startListening() {
        conversation.clearVoiceError()
        if (voiceInput == null) {
            voiceSessionActive = false
            conversation.reportVoiceError("Voice input is unavailable on this phone. You can still type below.")
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        output.stop()
        if (conversation.beginListening()) voiceInput.start()
    }

    fun stopSession(endConversation: Boolean = false) {
        voiceSessionActive = false
        voiceInput?.cancel()
        output.stop()
        when (conversation.companionState) {
            CompanionState.PROCESSING -> conversation.cancelPending()
            CompanionState.LISTENING -> conversation.finishListening()
            CompanionState.SPEAKING -> conversation.finishSpeaking()
            CompanionState.ERROR -> conversation.clearVoiceError()
            CompanionState.IDLE -> Unit
        }
        if (endConversation) conversation.endConversation()
    }

    LaunchedEffect(startAfterPermission) {
        if (startAfterPermission) {
            startAfterPermission = false
            startListening()
        }
    }
    LaunchedEffect(autoListenToken) {
        if (autoListenToken > 0) {
            voiceSessionActive = true
            startListening()
        }
    }
    // Hardware dock button: routes into this surface (start/stop/stop-and-submit) while
    // composed. stopListeningAndSubmit finalizes the recognizer so the captured speech is
    // submitted through the normal conversation path.
    DisposableEffect(Unit) {
        registerVoiceHost(
            VoiceHost(
                startListening = { startListening() },
                stopListeningAndSubmit = { if (conversation.companionState == CompanionState.LISTENING) voiceInput?.stop() },
                stopSession = { stopSession() }
            )
        )
        onDispose { registerVoiceHost(null) }
    }
    LaunchedEffect(relistenSignal) {
        if (relistenSignal > 0 && voiceSessionActive && !conversation.hasEnded) {
            delay(700) // ensures the recognizer never captures the final TTS audio
            if (conversation.companionState == CompanionState.IDLE) startListening()
        }
    }
    // Hardware dock greeting: the opening line finished speaking, so the microphone opens
    // now (the greeting itself asked the user to talk when it ends).
    LaunchedEffect(hwListenSignal) {
        if (hwListenSignal > 0 && !conversation.hasEnded) {
            delay(400)
            if (conversation.companionState == CompanionState.IDLE) startListening()
        }
    }
    LaunchedEffect(conversation.messages.size) {
        if (conversation.messages.size > spokenCount) {
            conversation.messages.drop(spokenCount)
                .lastOrNull { it.role == ChatRole.ASSISTANT }
                ?.let { output.speak(it.text) }
        }
        spokenCount = conversation.messages.size
        if (conversation.messages.isNotEmpty()) listState.animateScrollToItem(conversation.messages.lastIndex)
    }

    Column(
        Modifier.fillMaxSize().padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("MemoryKaki", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal, modifier = Modifier.weight(1f))
            TextButton(onClick = { showAlternatives = !showAlternatives }) { Text("More") }
            TextButton(onClick = { go(Routes.CAREGIVER) }) { Text("Caregiver") }
        }

        GentlePanel {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                AssistantOrb(conversation.companionState, Modifier.size(126.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(personalGreeting(store), fontSize = 25.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Ink)
                    Text(stateGuidance(conversation.companionState), fontSize = 18.sp, lineHeight = 24.sp)
                    if (conversation.companionState == CompanionState.PROCESSING) CircularProgressIndicator(Modifier.size(26.dp), strokeWidth = 3.dp)
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = {
                    playGentleCue()
                    conversation.consumeListenAfterSpeech() // a manual press supersedes the greeting flow
                    voiceSessionActive = true
                    startListening()
                },
                enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded,
                modifier = Modifier.weight(1f).height(72.dp)
            ) { Text(if (voiceSessionActive) "🎤 Continue" else "🎤 Start talking", fontSize = 22.sp) }
            OutlinedButton(
                onClick = { playGentleCue(ToneGenerator.TONE_PROP_NACK); stopSession() },
                enabled = voiceSessionActive || conversation.companionState != CompanionState.IDLE,
                modifier = Modifier.weight(.55f).height(72.dp)
            ) { Text("■ Stop", fontSize = 21.sp) }
        }

        // Phase 9: contextual suggested actions; submitting one uses the normal conversation path.
        if (conversation.pendingRoute == null && conversation.pendingSmartphoneAction == null) {
            ScreenCatalog.suggestions(AssistantContextHolder.current.route).take(2).forEach { suggestion ->
                OutlinedButton(
                    onClick = { submitText(suggestion.message) },
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded
                ) { Text(suggestion.label, fontSize = 16.sp) }
            }
        }

        if (showAlternatives) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Other ways to continue", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { go(Routes.GAMES) }) { Text("Games") }
                        TextButton(onClick = { go(Routes.MEMORIES) }) { Text("Memories") }
                        TextButton(onClick = { go(Routes.FAMILY) }) { Text("Family") }
                        TextButton(onClick = { go(Routes.REMINDERS) }) { Text("Reminders") }
                        TextButton(onClick = { go(Routes.PHONE_HELP) }) { Text("Phone help") }
                    }
                    Text("Online conversations may send relevant profile, memory, and family text to the configured private proxy. Photos and recordings are not sent.", fontSize = 13.sp)
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(conversation.messages) { message ->
                Box(Modifier.fillMaxWidth()) {
                    Card(
                        modifier = Modifier.align(if (message.role == ChatRole.USER) Alignment.CenterEnd else Alignment.CenterStart)
                            .fillMaxWidth(.9f)
                    ) {
                        Column(Modifier.padding(13.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                            Text(if (message.role == ChatRole.USER) "You" else "MemoryKaki", fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal)
                            Text(message.text, fontSize = 21.sp, lineHeight = 28.sp)
                            if (message.role == ChatRole.ASSISTANT) TextButton(onClick = { output.speak(message.text) }) { Text("🔊 Read again") }
                        }
                    }
                }
            }
        }

        conversation.lastError?.let { Text(it, fontSize = 17.sp, color = MemoryKakiColors.Coral) }

        if (conversation.pendingRoute != null || conversation.pendingSmartphoneAction != null) {
            FilledTonalButton(onClick = { submitText("Yes") }, Modifier.fillMaxWidth().height(56.dp)) { Text("Yes, let's do that", fontSize = 20.sp) }
            TextButton(onClick = { submitText("No") }, Modifier.fillMaxWidth()) { Text("No thanks — let's keep talking", fontSize = 18.sp) }
        }
        conversation.pendingStory?.let { story ->
            Text("Your story: $story", fontSize = 17.sp, maxLines = 3)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { submitText("Yes") }, Modifier.weight(1f)) { Text("Save my story") }
                OutlinedButton(onClick = { submitText("No") }, Modifier.weight(1f)) { Text("Don't save") }
            }
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded,
                placeholder = { Text("Or type a message") },
                modifier = Modifier.weight(1f)
            )
            Button(onClick = { submitText(input) }, enabled = input.isNotBlank() && !conversation.isProcessing, modifier = Modifier.height(56.dp)) {
                Text("Send")
            }
        }
        TextButton(onClick = { stopSession(endConversation = true) }, Modifier.align(Alignment.CenterHorizontally)) {
            Text("End conversation")
        }
    }
}

private fun personalGreeting(store: Store): String {
    val name = store.getProfile("name")?.takeIf { it.isNotBlank() } ?: "friend"
    return "Hello, $name"
}

private fun stateGuidance(state: CompanionState): String = when (state) {
    CompanionState.IDLE -> "Tap the microphone and talk naturally."
    CompanionState.LISTENING -> "I'm listening. Take your time."
    CompanionState.PROCESSING -> "I'm thinking about what you said."
    CompanionState.SPEAKING -> "I'm speaking. You can stop me anytime."
    CompanionState.ERROR -> "That did not work. You can try again or type below."
}
