package com.example.memorybridge

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope

@Composable
fun TalkScreen(
    store: Store,
    conversation: ConversationController,
    appScope: CoroutineScope,
    onBack: () -> Unit,
    go: (String) -> Unit,
    autoListenToken: Int = 0
) {
    val context = LocalContext.current
    val language = store.getProfile("language") ?: "English"
    var input by remember { mutableStateOf("") }
    var spokenCount by remember { mutableIntStateOf(conversation.messages.size) }
    var startAfterPermission by remember { mutableStateOf(false) }

    val output = rememberSpeechOutput(
        language = language,
        onStart = { conversation.beginSpeaking() },
        onDone = { conversation.finishSpeaking() },
        onError = { conversation.reportVoiceError(it) }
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
            } else if (conversation.submit(text, appScope)) {
                input = ""
            }
        }
    }

    val voiceInput = rememberVoiceInput(
        language = language,
        onResult = submitText,
        onError = { conversation.reportVoiceError(it) },
        onFinished = { conversation.finishListening() }
    )

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) startAfterPermission = true
        else conversation.reportVoiceError("Microphone permission was denied. You can still type messages.")
    }

    fun startListening() {
        conversation.clearVoiceError()
        if (voiceInput == null) {
            conversation.reportVoiceError("Speech recognition is not available on this device. You can type instead.")
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        output.stop()
        if (conversation.beginListening()) voiceInput.start()
    }

    LaunchedEffect(startAfterPermission) {
        if (startAfterPermission) {
            startAfterPermission = false
            startListening()
        }
    }

    LaunchedEffect(autoListenToken) {
        if (autoListenToken > 0) startListening()
    }

    LaunchedEffect(conversation.messages.size) {
        if (conversation.messages.size > spokenCount) {
            conversation.messages.drop(spokenCount)
                .lastOrNull { it.role == ChatRole.ASSISTANT }
                ?.let { output.speak(it.text) }
        }
        spokenCount = conversation.messages.size
    }

    fun stopCurrentAction() {
        when (conversation.companionState) {
            CompanionState.LISTENING -> {
                voiceInput?.cancel()
                conversation.finishListening()
            }
            CompanionState.PROCESSING -> conversation.cancelPending()
            CompanionState.SPEAKING -> {
                output.stop()
                conversation.finishSpeaking()
            }
            CompanionState.ERROR -> conversation.clearVoiceError()
            CompanionState.IDLE -> Unit
        }
    }

    ScreenScaffold("Talk to Me", onBack) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Companion state: ${conversation.companionState.name.lowercase()}", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Text("Voice language: ${speechLocale(language).displayName}", fontSize = 16.sp)
                when {
                    !conversation.onlineConfigured -> Text("Online AI is not configured. The local fallback remains available.", fontSize = 18.sp)
                    conversation.onlineConsent -> {
                        Text("Online AI enabled for this app session.", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("Only bounded relevant text is sent to the configured proxy. Use fictional demonstration records only.", fontSize = 16.sp)
                        OutlinedButton(onClick = { conversation.updateOnlineConsent(false) }) { Text("Use offline fallback") }
                    }
                    else -> {
                        Text("Online AI is off", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text("For fictional demo data only: relevant profile, memory, and family text is sent when enabled. No photos or recordings are sent.", fontSize = 16.sp)
                        Button(onClick = { conversation.updateOnlineConsent(true) }) { Text("Enable online AI for this session") }
                    }
                }
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(
                onClick = { startListening() },
                enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded,
                modifier = Modifier.weight(1f).height(72.dp)
            ) { Text("🎤 Speak", fontSize = 23.sp) }
            OutlinedButton(
                onClick = { stopCurrentAction() },
                enabled = conversation.companionState != CompanionState.IDLE,
                modifier = Modifier.weight(1f).height(72.dp)
            ) { Text("■ Stop", fontSize = 23.sp) }
        }
        Text("The microphone listens only after you tap Speak and stops after one message.", fontSize = 16.sp)

        conversation.messages.forEach { message ->
            Box(Modifier.fillMaxWidth()) {
                Card(
                    modifier = Modifier.align(if (message.role == ChatRole.USER) Alignment.CenterEnd else Alignment.CenterStart)
                        .fillMaxWidth(0.9f)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(messageLabel(message), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(message.text, fontSize = 22.sp, lineHeight = 30.sp)
                        if (message.role == ChatRole.ASSISTANT) {
                            OutlinedButton(onClick = { output.speak(message.text) }) { Text("🔊 Read aloud", fontSize = 18.sp) }
                        }
                    }
                }
            }
        }

        conversation.lastError?.let { error -> Card(Modifier.fillMaxWidth()) { Text(error, Modifier.padding(16.dp), fontSize = 18.sp) } }

        if (conversation.isProcessing) {
            FilledTonalButton(onClick = { stopCurrentAction() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Processing… Tap to stop", fontSize = 20.sp)
            }
        }

        if (conversation.pendingRoute != null) {
            Text("Would you like me to open it? You can say yes or no.", fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { submitText("Yes") }, Modifier.weight(1f).height(64.dp)) { Text("Yes, open it", fontSize = 20.sp) }
                OutlinedButton(onClick = { submitText("No") }, Modifier.weight(1f).height(64.dp)) { Text("No thanks", fontSize = 20.sp) }
            }
        }

        conversation.pendingStory?.let { story ->
            Text("Story to save: $story", fontSize = 18.sp)
            Text("Say yes to save it locally, or no to discard it.", fontSize = 16.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { submitText("Yes") }, Modifier.weight(1f).height(64.dp)) { Text("Yes, save it", fontSize = 20.sp) }
                OutlinedButton(onClick = { submitText("No") }, Modifier.weight(1f).height(64.dp)) { Text("No, don't save", fontSize = 20.sp) }
            }
        }

        BigText("Or tap one:")
        listOf(
            "Suggest something for me", "Tell me about my family", "Show my working life memories",
            "I would like to play a game", "I miss making kopi", "Help me call my daughter",
            "I want to share a story"
        ).forEach { prompt ->
            OutlinedButton(
                onClick = { submitText(prompt) },
                enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded,
                modifier = Modifier.fillMaxWidth().height(64.dp)
            ) { Text(prompt, fontSize = 19.sp) }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded,
            label = { Text("Type here", fontSize = 18.sp) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { submitText(input) },
            enabled = conversation.companionState == CompanionState.IDLE && !conversation.hasEnded && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) { Text("Send", fontSize = 26.sp) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { output.stop(); voiceInput?.cancel(); conversation.endConversation() },
                enabled = !conversation.hasEnded,
                modifier = Modifier.weight(1f).height(64.dp)
            ) { Text("End", fontSize = 20.sp) }
            OutlinedButton(onClick = { conversation.reset() }, Modifier.weight(1f).height(64.dp)) {
                Text("New conversation", fontSize = 18.sp)
            }
        }
    }
}

private fun messageLabel(message: ChatMessage): String = when {
    message.role == ChatRole.USER -> "You"
    message.source == ReplySource.ONLINE -> "Companion (AI · online)"
    message.source == ReplySource.OFFLINE_FALLBACK -> "Companion (offline fallback)"
    else -> "Companion (AI)"
}
