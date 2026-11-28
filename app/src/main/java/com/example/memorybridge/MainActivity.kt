package com.example.memorybridge

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.compose.material3.Card
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
            inferenceClient = ProxyInferenceClient(BuildConfig.MEMORYBRIDGE_PROXY_URL),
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

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            when {
                screen == Routes.TALK -> TalkScreen(
                    store, conversation, appScope, back, goFromConversation,
                    autoListenToken = if (activation.startListening) activation.sequence else 0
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
                screen == Routes.CAREGIVER -> CaregiverScreen(store, back)
                else -> HomeScreen(store, openManual)
            }
        }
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
