package com.example.memorybridge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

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
    var showTyping by rememberSaveable { mutableStateOf(false) }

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
            delay(SpeechTiming.RELISTEN_DELAY_MS) // the recognizer must never hear our own speech
            if (conversation.companionState == CompanionState.IDLE) startListening()
        }
    }
    // Hardware dock greeting: the opening line finished speaking, so the microphone opens
    // now (the greeting itself asked the user to talk when it ends).
    LaunchedEffect(hwListenSignal) {
        if (hwListenSignal > 0 && !conversation.hasEnded) {
            delay(SpeechTiming.HARDWARE_LISTEN_DELAY_MS)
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

    // A screen the user directly asked for opens once MemoryKaki has said so out loud.
    LaunchedEffect(conversation.autoRoute) {
        if (conversation.autoRoute == null) return@LaunchedEffect
        withTimeoutOrNull(2_500) { snapshotFlow { conversation.companionState }.first { it == CompanionState.SPEAKING } }
        withTimeoutOrNull(12_000) { snapshotFlow { conversation.companionState }.first { it != CompanionState.SPEAKING } }
        voiceSessionActive = false
        conversation.takeAutoRoute()?.let(go)
    }

    val state = conversation.companionState
    val pendingQuestion = conversation.pendingRoute != null || conversation.pendingSmartphoneAction != null
    val lastAssistantIndex = conversation.messages.indexOfLast { it.role == ChatRole.ASSISTANT }
    // C7: one personal, optional idea, shown only while the conversation is fresh.
    val ideaForToday = remember { Suggestions.today(store) }
    val showIdea = conversation.messages.size <= 1 && !conversation.hasEnded && state == CompanionState.IDLE

    Column(
        Modifier.fillMaxSize().background(MemoryKakiColors.WarmCream).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // Header: the product name and the one way out to caregiver mode.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("MemoryKaki", fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal, modifier = Modifier.weight(1f))
            TextButton(onClick = { go(Routes.CAREGIVER) }) { Text("Caregiver", fontSize = 16.sp, color = MemoryKakiColors.Ink) }
        }

        // Companion and what is happening right now, in words.
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AssistantOrb(state, Modifier.size(96.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(personalGreeting(store), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Ink)
                Text(
                    if (conversation.hasEnded) "Tap the big button when you want to talk again." else stateGuidance(state),
                    fontSize = 19.sp, lineHeight = 25.sp, color = MemoryKakiColors.Ink
                )
            }
        }

        // The conversation. Only the newest reply carries "Read again".
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(conversation.messages) { index, message ->
                val mine = message.role == ChatRole.USER
                Box(Modifier.fillMaxWidth()) {
                    Column(
                        Modifier
                            .align(if (mine) Alignment.CenterEnd else Alignment.CenterStart)
                            .fillMaxWidth(if (mine) .82f else .94f)
                            .background(
                                if (mine) Color(0xFFDCEFEA) else Color.White,
                                RoundedCornerShape(20.dp)
                            )
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Text(
                            if (mine) "You said" else "MemoryKaki",
                            fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            color = if (mine) MemoryKakiColors.Ink else MemoryKakiColors.Teal
                        )
                        Text(
                            message.text,
                            fontSize = if (mine) 19.sp else 22.sp,
                            lineHeight = if (mine) 26.sp else 30.sp,
                            color = MemoryKakiColors.Ink
                        )
                        if (index == lastAssistantIndex) {
                            TextButton(onClick = { output.speak(message.text) }, contentPadding = PaddingValues(0.dp)) {
                                Text("Read it again", fontSize = 17.sp, color = MemoryKakiColors.Teal)
                            }
                        }
                    }
                }
            }
            if (showIdea) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .background(Color(0xFFFFEFD2), RoundedCornerShape(20.dp))
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Lightbulb, contentDescription = null, tint = Color(0xFF8A5A00), modifier = Modifier.size(20.dp))
                            Text("  An idea for today", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF6B4A00))
                        }
                        Text(ideaForToday, fontSize = 20.sp, lineHeight = 27.sp, color = MemoryKakiColors.Ink)
                        TextButton(onClick = { submitText("I like your idea: $ideaForToday") }, contentPadding = PaddingValues(0.dp)) {
                            Text("Let's talk about it", fontSize = 17.sp, color = MemoryKakiColors.Teal, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        conversation.lastError?.let {
            Text(it, fontSize = 18.sp, lineHeight = 24.sp, color = MemoryKakiColors.Coral)
        }

        // One decision at a time: a pending question gets two big, plain answers.
        if (pendingQuestion) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { submitText("Yes") },
                    modifier = Modifier.weight(1f).height(68.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) { Text("Yes", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
                OutlinedButton(onClick = { submitText("No") }, modifier = Modifier.weight(1f).height(68.dp)) {
                    Text("No, thanks", fontSize = 22.sp, color = MemoryKakiColors.Ink)
                }
            }
        }
        conversation.pendingStory?.let {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { submitText("Yes") },
                    modifier = Modifier.weight(1f).height(68.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) { Text("Save my story", fontSize = 21.sp) }
                OutlinedButton(onClick = { submitText("No") }, modifier = Modifier.weight(1f).height(68.dp)) {
                    Text("Don't save", fontSize = 21.sp, color = MemoryKakiColors.Ink)
                }
            }
        }

        // The one primary action. Its label always says what tapping it will do now.
        val listening = state == CompanionState.LISTENING
        Button(
            onClick = {
                when {
                    conversation.hasEnded -> {
                        conversation.reset()
                        spokenCount = 0
                    }
                    listening -> voiceInput?.stop() // finish now and send what was said
                    else -> {
                        playGentleCue()
                        output.stop()
                        conversation.finishSpeaking()
                        conversation.consumeListenAfterSpeech() // a manual press supersedes the greeting flow
                        voiceSessionActive = true
                        startListening()
                    }
                }
            },
            enabled = state != CompanionState.PROCESSING,
            modifier = Modifier.fillMaxWidth().height(92.dp),
            shape = RoundedCornerShape(28.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = if (listening) MemoryKakiColors.Coral else MemoryKakiColors.Teal,
                disabledContainerColor = Color(0xFFB9CFCB),
                disabledContentColor = Color.White
            )
        ) {
            if (state == CompanionState.PROCESSING) {
                CircularProgressIndicator(Modifier.size(28.dp), color = Color.White, strokeWidth = 3.dp)
                Spacer(Modifier.width(14.dp))
            }
            if (state != CompanionState.PROCESSING) {
                Icon(
                    when {
                        listening -> Icons.Rounded.Check
                        state == CompanionState.ERROR -> Icons.Rounded.Refresh
                        else -> Icons.Rounded.Mic
                    },
                    contentDescription = null,
                    modifier = Modifier.size(34.dp)
                )
                Spacer(Modifier.width(12.dp))
            }
            Text(
                when {
                    conversation.hasEnded -> "Start talking again"
                    listening -> "Done talking"
                    state == CompanionState.PROCESSING -> "Thinking…"
                    state == CompanionState.SPEAKING -> "Tap to talk"
                    state == CompanionState.ERROR -> "Try again"
                    else -> "Tap to talk"
                },
                fontSize = 28.sp, fontWeight = FontWeight.Bold
            )
        }

        // Four things we can do together (spec 7.1), or the typing box when asked for.
        if (showTyping) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    enabled = !conversation.isProcessing && !conversation.hasEnded,
                    placeholder = { Text("Type your message", fontSize = 18.sp) },
                    textStyle = LocalTextStyle.current.copy(fontSize = 20.sp),
                    modifier = Modifier.weight(1f)
                )
                Button(
                    onClick = { submitText(input) },
                    enabled = input.isNotBlank() && !conversation.isProcessing,
                    modifier = Modifier.height(60.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) { Text("Send", fontSize = 19.sp) }
            }
        } else if (!pendingQuestion && conversation.pendingStory == null) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShortcutTile(Icons.Rounded.SportsEsports, "Games", Modifier.weight(1f)) { go(Routes.GAMES) }
                    ShortcutTile(Icons.Rounded.PhotoLibrary, "Memories", Modifier.weight(1f)) { go(Routes.MEMORIES) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    ShortcutTile(Icons.Rounded.People, "Family", Modifier.weight(1f)) { go(Routes.FAMILY) }
                    ShortcutTile(Icons.Rounded.PhoneInTalk, "Phone help", Modifier.weight(1f)) { go(Routes.PHONE_HELP) }
                }
            }
        }

        // Quiet secondary controls.
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { showTyping = !showTyping }) {
                Text(if (showTyping) "Hide typing" else "Type instead", fontSize = 17.sp, color = MemoryKakiColors.Ink)
            }
            if (voiceSessionActive || (state != CompanionState.IDLE && state != CompanionState.ERROR)) {
                TextButton(onClick = { playGentleCue(ToneGenerator.TONE_PROP_NACK); stopSession() }) {
                    Text("Stop", fontSize = 17.sp, color = MemoryKakiColors.Coral)
                }
            }
            if (!conversation.hasEnded) {
                TextButton(onClick = { stopSession(endConversation = true) }) {
                    Text("End chat", fontSize = 17.sp, color = MemoryKakiColors.Ink)
                }
            }
        }
    }
}

@Composable
private fun ShortcutTile(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, modifier: Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(68.dp),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, MemoryKakiColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = MemoryKakiColors.Ink),
        contentPadding = PaddingValues(horizontal = 12.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MemoryKakiColors.Teal, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(10.dp))
        Text(label, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun personalGreeting(store: Store): String {
    val name = store.getProfile("name")?.takeIf { it.isNotBlank() } ?: "friend"
    return "Hello, $name"
}

private fun stateGuidance(state: CompanionState): String = when (state) {
    CompanionState.IDLE -> "Tap the big button and talk to me."
    CompanionState.LISTENING -> "I'm listening. Take your time, then tap Done."
    CompanionState.PROCESSING -> "Let me think about that."
    CompanionState.SPEAKING -> "I'm talking. Tap the button if you want to speak."
    CompanionState.ERROR -> "That didn't work. Tap Try again."
}
