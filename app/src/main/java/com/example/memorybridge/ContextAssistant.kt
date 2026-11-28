package com.example.memorybridge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import android.Manifest
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.math.abs
import kotlin.math.sin

/** Respect the system's reduced-motion setting: users who disable animations get a calm orb. */
@Composable
fun rememberReducedMotion(): Boolean {
    val context = LocalContext.current
    return remember {
        runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            ) == 0f
        }.getOrDefault(false)
    }
}

/**
 * Phase 9: the animated assistant orb. One shared visual identity for the companion with
 * clear differences between idle, listening, processing, and speaking:
 * idle breathes, listening pulses, processing sweeps a ring, speaking shows a waveform.
 */
@Composable
fun AssistantOrb(state: CompanionState, modifier: Modifier = Modifier) {
    val reducedMotion = rememberReducedMotion()
    val transition = rememberInfiniteTransition(label = "assistantOrb")
    val breath by transition.animateFloat(
        initialValue = 0.90f, targetValue = 1.0f,
        animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbBreath"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.72f, targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(850, easing = LinearEasing), RepeatMode.Reverse),
        label = "orbPulse"
    )
    val sweep by transition.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(1300, easing = LinearEasing), RepeatMode.Restart),
        label = "orbSweep"
    )
    val scale = when {
        reducedMotion -> 1f
        state == CompanionState.LISTENING || state == CompanionState.SPEAKING -> pulse
        else -> breath
    }
    val ringColor = when (state) {
        CompanionState.LISTENING, CompanionState.SPEAKING -> MemoryKakiColors.Teal
        CompanionState.PROCESSING -> MemoryKakiColors.Gold
        CompanionState.ERROR -> MemoryKakiColors.Coral
        CompanionState.IDLE -> MemoryKakiColors.Teal.copy(alpha = 0.35f)
    }
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val radius = size.minDimension / 2.15f * scale
            if (state == CompanionState.PROCESSING && !reducedMotion) {
                drawArc(
                    color = ringColor,
                    startAngle = sweep,
                    sweepAngle = 265f,
                    useCenter = false,
                    style = Stroke(width = size.minDimension * 0.045f)
                )
            } else {
                drawCircle(color = ringColor, radius = radius.coerceAtLeast(1f),
                    style = Stroke(width = size.minDimension * (if (state == CompanionState.IDLE) 0.025f else 0.05f)))
            }
        }
        Image(
            painter = painterResource(R.drawable.memorykaki_otter),
            contentDescription = "MemoryKaki companion, ${state.name.lowercase()}",
            modifier = Modifier.fillMaxSize(0.82f)
        )
        if (state == CompanionState.SPEAKING && !reducedMotion) {
            Row(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                repeat(5) { index ->
                    val amplitude = abs(sin((index + 1) * 1.7f + pulse * 7f))
                    Box(
                        Modifier
                            .size(width = 7.dp, height = (10 + 26 * amplitude).dp)
                            .background(MemoryKakiColors.Teal, RoundedCornerShape(4.dp))
                    )
                }
            }
        }
    }
}

/**
 * Phase 9: persistent contextual assistance. A single floating entry point shown on every
 * elderly-facing screen. It reuses the one ConversationController instance (never a second
 * assistant), understands the current screen, and offers deterministic suggestions.
 */
@Composable
fun ContextAssistantSheet(
    store: Store,
    conversation: ConversationController,
    appScope: CoroutineScope,
    go: (String) -> Unit,
    onDismiss: () -> Unit,
    autoListen: Boolean = false,
    registerVoiceHost: (VoiceHost?) -> Unit = {}
) {
    val context = LocalContext.current
    val screen = AssistantContextHolder.current
    val language = store.getProfile("language") ?: "English"
    var input by remember { mutableStateOf("") }
    var voiceSessionActive by remember { mutableStateOf(false) }
    var relistenSignal by remember { mutableIntStateOf(0) }
    // Hardware dock greeting flow: set when the greeting speech finishes, consumed delayed below.
    var hwListenSignal by remember { mutableIntStateOf(0) }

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
                pending.route?.let { go(it) }
                pending.action?.let { action ->
                    if (!SmartphoneActionExecutor.execute(context, action)) {
                        conversation.reportActionExecution(
                            "I could not open that just now. You can try again, or ask me for phone help."
                        )
                    }
                }
            } else {
                conversation.submit(text, appScope)
            }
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
        if (granted) {
            voiceSessionActive = true
            voiceInput?.let { if (conversation.beginListening()) it.start() }
        } else {
            voiceSessionActive = false
            conversation.reportVoiceError("Microphone permission was denied. You can still type below.")
        }
    }

    // Speak new assistant messages while the sheet is open (never duplicates TalkScreen: only one is composed).
    var spokenCount by remember { mutableIntStateOf(conversation.messages.size) }
    // A screen the user directly asked for opens once MemoryKaki has said so out loud.
    LaunchedEffect(conversation.autoRoute) {
        if (conversation.autoRoute == null) return@LaunchedEffect
        withTimeoutOrNull(2_500) { snapshotFlow { conversation.companionState }.first { it == CompanionState.SPEAKING } }
        withTimeoutOrNull(12_000) { snapshotFlow { conversation.companionState }.first { it != CompanionState.SPEAKING } }
        voiceSessionActive = false
        conversation.takeAutoRoute()?.let { go(it) }
    }
    LaunchedEffect(conversation.messages.size) {
        if (conversation.messages.size > spokenCount) {
            conversation.messages.drop(spokenCount)
                .lastOrNull { it.role == ChatRole.ASSISTANT }
                ?.let { output.speak(it.text) }
        }
        spokenCount = conversation.messages.size
    }

    LaunchedEffect(relistenSignal) {
        if (relistenSignal > 0 && voiceSessionActive && !conversation.hasEnded) {
            delay(SpeechTiming.RELISTEN_DELAY_MS) // ensure the recognizer never captures the final TTS audio
            if (conversation.companionState == CompanionState.IDLE) {
                voiceInput?.let { if (conversation.beginListening()) it.start() }
            }
        }
    }
    // Hardware dock greeting: the opening line finished speaking, so the microphone opens
    // now (the greeting itself asked the user to talk when it ends).
    LaunchedEffect(hwListenSignal) {
        if (hwListenSignal > 0 && !conversation.hasEnded) {
            delay(SpeechTiming.HARDWARE_LISTEN_DELAY_MS)
            if (conversation.companionState == CompanionState.IDLE) {
                voiceInput?.let { if (conversation.beginListening()) it.start() }
            }
        }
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

    fun stopSession() {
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
    }

    // Hardware dock button: route presses into this surface (start/stop/stop-and-submit)
    // while composed. stopListeningAndSubmit finalizes the recognizer so the captured speech
    // is submitted through the normal conversation path.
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
    // Hardware dock start while the sheet is opening: speak the queued opening line; the
    // microphone opens via hwListenSignal when the greeting finishes. Without a pending
    // greeting (subsequent help request inside an activity) go straight to the microphone,
    // keeping the current screen and activity progress.
    LaunchedEffect(autoListen) {
        if (autoListen && !conversation.hasEnded) {
            delay(SpeechTiming.HARDWARE_LISTEN_DELAY_MS)
            if (conversation.listenAfterSpeech) output.speak(conversation.lastAssistantMessage())
            else startListening()
        }
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.35f))
            .clickable { stopSession(); onDismiss() }
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clickable(enabled = false) { }
        ) {
            Column(
                Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AssistantOrb(conversation.companionState, Modifier.size(84.dp))
                    Column(Modifier.weight(1f).padding(start = 10.dp)) {
                        Text("How can I help?", fontSize = 24.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "You are on ${screen.screenName}.",
                            fontSize = 16.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { stopSession(); onDismiss() }) { Icon(Icons.Rounded.Close, contentDescription = "Close", modifier = Modifier.size(30.dp)) }
                }
                Text(stateGuidanceText(conversation.companionState), fontSize = 19.sp)

                Text(
                    conversation.lastAssistantMessage(),
                    fontSize = 21.sp,
                    lineHeight = 28.sp,
                    textAlign = TextAlign.Start
                )

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(
                        onClick = {
                            playGentleCue()
                            conversation.consumeListenAfterSpeech() // a manual press supersedes the greeting flow
                            voiceSessionActive = true
                            startListening()
                        },
                        enabled = (conversation.companionState == CompanionState.IDLE ||
                            conversation.companionState == CompanionState.ERROR) && !conversation.hasEnded,
                        modifier = Modifier.weight(1f).height(64.dp)
                    ) { IconLabel(Icons.Rounded.Mic, if (voiceSessionActive) "Listening…" else "Talk to me", 19.sp) }
                    OutlinedButton(
                        onClick = { playGentleCue(); stopSession() },
                        enabled = voiceSessionActive || conversation.companionState != CompanionState.IDLE,
                        modifier = Modifier.weight(0.55f).height(64.dp)
                    ) { Text("■ Stop", fontSize = 18.sp) }
                }

                if (conversation.pendingRoute != null || conversation.pendingSmartphoneAction != null) {
                    Button(onClick = { submitText("Yes") }, Modifier.fillMaxWidth().height(52.dp)) {
                        Text("Yes, let's do that", fontSize = 19.sp)
                    }
                    TextButton(onClick = { submitText("No") }, Modifier.fillMaxWidth()) {
                        Text("No thanks", fontSize = 17.sp)
                    }
                }

                ScreenCatalog.suggestions(screen.route).take(3).forEach { suggestion ->
                    OutlinedButton(
                        onClick = { submitText(suggestion.message) },
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) { Text(suggestion.label, fontSize = 18.sp) }
                }

                conversation.lastError?.let {
                    Text(it, fontSize = 16.sp, color = MaterialTheme.colorScheme.error)
                }

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = input,
                        onValueChange = { input = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("Or type a message") }
                    )
                    Button(
                        onClick = { submitText(input); input = "" },
                        enabled = input.isNotBlank() && !conversation.isProcessing,
                        modifier = Modifier.height(52.dp)
                    ) { Text("Send") }
                }
            }
        }
    }
}

private fun stateGuidanceText(state: CompanionState): String = when (state) {
    CompanionState.IDLE -> "Tap the microphone and talk naturally."
    CompanionState.LISTENING -> "I'm listening. Take your time."
    CompanionState.PROCESSING -> "I'm thinking about what you said."
    CompanionState.SPEAKING -> "I'm speaking. You can stop me anytime."
    CompanionState.ERROR -> "That did not work. You can try again or type below."
}
