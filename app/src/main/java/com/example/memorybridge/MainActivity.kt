package com.example.memorybridge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.compose.material3.Card
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.memorybridge.ui.theme.MemoryBridgeTheme

/** One name per screen. Everyone links to features through these. */
object Routes {
    const val HOME = "home"
    const val TALK = "talk"
    const val GAMES = "games"
    const val MEMORIES = "memories"
    const val FAMILY = "family"
    const val PHONE_HELP = "phone_help"
    const val CAREGIVER = "caregiver"
    const val HAWKER = "hawker"
    const val REMINISCENCE = "reminiscence"
    const val REMINDERS = "reminders"
    const val KOPITIAM = "kopitiam"
}

private data class ActivationRequest(
    val route: String = Routes.TALK,
    val startListening: Boolean = false,
    val sequence: Int = 0
)

class MainActivity : ComponentActivity() {
    private var activation by mutableStateOf(ActivationRequest())
    private var activationSequence = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        activation = activationFrom(intent)
        setContent {
            MemoryBridgeTheme {
                MemoryBridgeApp(activation)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        activation = activationFrom(intent)
    }

    private fun activationFrom(intent: Intent?): ActivationRequest = ActivationRequest(
        route = intent?.getStringExtra("route") ?: Routes.TALK,
        startListening = intent?.getBooleanExtra(CompanionActivation.EXTRA_START_LISTENING, false) == true,
        sequence = ++activationSequence
    )
}

@Composable
private fun MemoryBridgeApp(activation: ActivationRequest = ActivationRequest()) {
    val context = LocalContext.current
    val store = remember { Store(context) }
    val appScope = rememberCoroutineScope()
    val conversation = remember {
        ConversationController(
            store = store,
            inferenceClient = if (BuildConfig.TUAS_API_KEY.isNotBlank()) {
                DirectInferenceClient(BuildConfig.TUAS_ENDPOINT, BuildConfig.TUAS_API_KEY, BuildConfig.TUAS_MODEL)
            } else {
                ProxyInferenceClient(BuildConfig.MEMORYBRIDGE_PROXY_URL)
            },
            initialName = store.getProfile("name")
        )
    }
    var screen by rememberSaveable {
        mutableStateOf(if (activation.route == Routes.HOME) Routes.TALK else activation.route)
    }
    var returnToConversation by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(activation.sequence) {
        if (activation.sequence > 0) screen = if (activation.route == Routes.HOME) Routes.TALK else activation.route
    }

    val back: () -> Unit = {
        screen = Routes.TALK
        returnToConversation = false
    }
    BackHandler(enabled = screen != Routes.TALK) { back() }
    val go: (String) -> Unit = { screen = it }
    val goFromConversation: (String) -> Unit = {
        returnToConversation = true
        screen = it
    }
    val openManual: (String) -> Unit = {
        returnToConversation = false
        screen = it
    }

    // Phase 9: the assistant always knows where the user is (single shared state, one writer per navigation).
    var showAssistant by rememberSaveable { mutableStateOf(false) }
    var sheetAutoListen by remember { mutableStateOf(false) }

    // Hardware dock (confirmed BLE contract — see HARDWARE_DOCK_SPEC.md). One connection
    // for the whole app. The physical button starts a hardware conversation session in the
    // SAME ConversationController (no second assistant), and the dock's blue LED mirrors
    // the shared RecordingBus — the genuine microphone state — for hardware and
    // touchscreen alike.
    val dock = remember { DockConnection(context.applicationContext) }
    var activeVoiceHost by remember { mutableStateOf<VoiceHost?>(null) }
    LaunchedEffect(Unit) { if (store.getProfile("dock_enabled") == "true") dock.enable() }
    DisposableEffect(dock) {
        RecordingBus.onStateChanged = { recording ->
            if (recording) dock.sendRecordingOn() else dock.sendRecordingOff()
        }
        // A pending recording request cannot be fulfilled — resolve it with ERROR.
        RecordingBus.onFailure = { dock.reportError() }
        onDispose {
            RecordingBus.onStateChanged = null
            RecordingBus.onFailure = null
            dock.disable()
            activeVoiceHost = null
        }
    }
    dock.onStartRecordingRequest = {
        when (conversation.companionState) {
            // Second press while listening: finalise the recognizer and submit the captured
            // speech through the existing conversation path (context is kept between turns).
            CompanionState.LISTENING -> activeVoiceHost?.stopListeningAndSubmit()
            // Press while speaking: interrupt the TTS and open the microphone immediately.
            CompanionState.SPEAKING -> activeVoiceHost?.startListening()
            // A reply is being processed: the recording request cannot be fulfilled now —
            // resolve the firmware's pending request with ERROR instead of ignoring it.
            CompanionState.PROCESSING -> dock.reportError()
            // Idle or recoverable error: first press opens the hardware session (short
            // personalised greeting, then the microphone opens by itself); subsequent
            // presses go straight to the microphone. In an activity, help arrives through
            // the contextual sheet without navigating away or resetting progress.
            CompanionState.IDLE, CompanionState.ERROR -> {
                if (!conversation.hardwareSessionActive) conversation.beginHardwareSession()
                if (activeVoiceHost != null) activeVoiceHost?.startListening()
                else if (screen != Routes.TALK) { showAssistant = true; sheetAutoListen = true }
            }
        }
    }
    // Firmware-initiated stop (STOP_RECORDING_REQUEST from the ESP32): stop recording now.
    // Not recording → send the true state (RECORDING_OFF) so the firmware's pending request
    // is resolved rather than left hanging.
    dock.onStopRecordingRequest = {
        if (conversation.companionState == CompanionState.LISTENING) {
            activeVoiceHost?.stopListeningAndSubmit()
        } else {
            dock.sendRecordingOff()
        }
    }

    LaunchedEffect(screen) {
        AssistantContextHolder.current = when {
            screen.startsWith("${Routes.FAMILY}:") -> AppScreenContext(screen, activity = "family profile")
            else -> AppScreenContext(screen)
        }
        if (screen != Routes.CAREGIVER) showAssistant = false
    }

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().systemBarsPadding()) {
            when {
                screen == Routes.TALK -> TalkScreen(
                    store, conversation, appScope, back, goFromConversation,
                    autoListenToken = if (activation.startListening) activation.sequence else 0,
                    registerVoiceHost = { activeVoiceHost = it }
                )
                screen == Routes.GAMES -> GamesScreen(back, store)
                screen == Routes.HAWKER -> GamesScreen(back, store, initialGame = "hawker")
                screen == Routes.REMINISCENCE -> GamesScreen(back, store, initialGame = "move")
                screen == Routes.MEMORIES -> MemoriesScreen(store, back)
                screen.startsWith("${Routes.FAMILY}:") -> FamilyScreen(
                    store, back, go, android.net.Uri.decode(screen.substringAfter(':'))
                )
                screen == Routes.FAMILY -> FamilyScreen(store, back, go)
                screen == Routes.PHONE_HELP -> PhoneHelpScreen(store, back)
                screen == Routes.REMINDERS -> RemindersScreen(store, back)
                screen == Routes.KOPITIAM -> KopitiamScreen(store, back)
                screen == Routes.CAREGIVER -> CaregiverScreen(store, back, dock)
                else -> HomeScreen(store, openManual)
            }
            }

            // Contextual help entry point. Hidden on the main assistant screen, in Caregiver
            // mode and on full-screen game activities, where it would cover game controls;
            // there, the hardware dock button (or Back) is the assistance path.
            if (screen !in setOf(
                    Routes.TALK, Routes.CAREGIVER, Routes.GAMES,
                    Routes.HAWKER, Routes.REMINISCENCE, Routes.KOPITIAM
                )
            ) {
                OutlinedButton(
                    onClick = { showAssistant = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 18.dp, bottom = 24.dp)
                ) { IconLabel(Icons.AutoMirrored.Rounded.HelpOutline, "Help", 19.sp) }
            }
        }
    }

    // Phase 9: the shared assistance sheet, reusing the one ConversationController.
    if (showAssistant) {
        ContextAssistantSheet(
            store = store,
            conversation = conversation,
            appScope = appScope,
            go = goFromConversation,
            onDismiss = {
                showAssistant = false
                sheetAutoListen = false
            },
            autoListen = sheetAutoListen,
            registerVoiceHost = { activeVoiceHost = it }
        )
    }
}

@Composable
fun HomeScreen(store: Store, onOpen: (String) -> Unit) {
    val context = LocalContext.current
    val zh = store.zh()
    val name = store.getProfile("name") ?: ""
    var petOn by remember { mutableStateOf(PetService.running) }
    val idea = remember { Suggestions.today(store) }
    LaunchedEffect(Unit) {
        if (store.getProfile("invitations_enabled") == "true") ProactiveCompanion.schedule(context, store)
        if (store.getProfile("pet_enabled") == "true" && Settings.canDrawOverlays(context) && !PetService.running) {
            context.startForegroundService(Intent(context, PetService::class.java))
            petOn = true
        }
    }
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (zh) "你好，$name！" else "Hello, $name!",
                fontSize = 32.sp, lineHeight = 40.sp, modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { onOpen(Routes.CAREGIVER) }) { Text("Caregiver") }
        }

        GentlePanel {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CompanionAvatar(CompanionState.IDLE, Modifier.size(112.dp))
                Column(Modifier.weight(1f)) {
                    Text("A friendly chat, whenever you want", fontSize = 24.sp, lineHeight = 30.sp)
                    Text("I can chat, remember, and help you enjoy familiar things.", fontSize = 17.sp)
                }
            }
        }

        // Main control: big and first
        Button(
            onClick = { onOpen(Routes.TALK) },
            modifier = Modifier.fillMaxWidth().height(130.dp)
        ) { Text(if (zh) "🎤  和我聊天" else "🎤  Talk to Me", fontSize = 32.sp) }

        BigButton(if (zh) "🎮  玩游戏" else "🎮  Play Games") { onOpen(Routes.GAMES) }
        BigButton(if (zh) "📷  我的回忆" else "📷  My Memories") { onOpen(Routes.MEMORIES) }
        BigButton(if (zh) "👪  我的家人" else "👪  My Family") { onOpen(Routes.FAMILY) }
        BigButton(if (zh) "🔔  我的提醒" else "🔔  My Reminders") { onOpen(Routes.REMINDERS) }
        BigButton(if (zh) "📱  手机帮助" else "📱  Phone Help") { onOpen(Routes.PHONE_HELP) }

        // C7: one optional suggestion linked to a saved memory
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (zh) "今天的建议" else "An idea for today", fontSize = 18.sp)
                Text(idea, fontSize = 22.sp, lineHeight = 30.sp)
            }
        }

        BigButton(if (petOn) "🐱  Hide my pet buddy" else "🐱  Show my pet buddy") {
            if (petOn) {
                context.stopService(Intent(context, PetService::class.java))
                store.setProfile("pet_enabled", "false")
                petOn = false
            } else if (!Settings.canDrawOverlays(context)) {
                store.setProfile("pet_enabled", "true")
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:" + context.packageName))
                )
            } else {
                store.setProfile("pet_enabled", "true")
                context.startForegroundService(Intent(context, PetService::class.java))
                petOn = true
            }
        }

    }
}
