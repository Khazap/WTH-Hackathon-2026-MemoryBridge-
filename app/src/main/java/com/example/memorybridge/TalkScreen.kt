package com.example.memorybridge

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope

@Composable
fun TalkScreen(
    store: Store,
    conversation: ConversationController,
    appScope: CoroutineScope,
    onBack: () -> Unit,
    go: (String) -> Unit
) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    var input by remember { mutableStateOf("") }
    var spokenCount by remember { mutableIntStateOf(conversation.messages.size) }

    LaunchedEffect(conversation.messages.size) {
        if (conversation.messages.size > spokenCount) {
            conversation.messages
                .drop(spokenCount)
                .lastOrNull { it.role == ChatRole.ASSISTANT }
                ?.let { speak(it.text) }
        }
        spokenCount = conversation.messages.size
    }

    fun send(text: String = input) {
        if (conversation.submit(text, appScope)) input = ""
    }

    ScreenScaffold("Talk to Me", onBack) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    !conversation.onlineConfigured -> {
                        Text("Online AI is not configured. The local fallback remains available.", fontSize = 18.sp)
                    }
                    conversation.onlineConsent -> {
                        Text("Online AI enabled for this app session.", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Only bounded relevant text is sent to the configured proxy. Turn this off before using real personal records.",
                            fontSize = 16.sp
                        )
                        OutlinedButton(onClick = { conversation.updateOnlineConsent(false) }) {
                            Text("Use offline fallback")
                        }
                    }
                    else -> {
                        Text("Online AI is off", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "For fictional demo data only: enabling online AI sends relevant profile, memory, and family text to the configured proxy. No photos or recordings are sent.",
                            fontSize = 16.sp
                        )
                        Button(onClick = { conversation.updateOnlineConsent(true) }) {
                            Text("Enable online AI for this session")
                        }
                    }
                }
            }
        }

        conversation.messages.forEach { message ->
            Box(Modifier.fillMaxWidth()) {
                Card(
                    modifier = Modifier
                        .align(if (message.role == ChatRole.USER) Alignment.CenterEnd else Alignment.CenterStart)
                        .fillMaxWidth(0.9f)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            messageLabel(message),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(message.text, fontSize = 22.sp, lineHeight = 30.sp)
                        if (message.role == ChatRole.ASSISTANT) {
                            OutlinedButton(onClick = { speak(message.text) }) {
                                Text("🔊 Read aloud", fontSize = 18.sp)
                            }
                        }
                    }
                }
            }
        }

        conversation.lastError?.let { error ->
            Card(Modifier.fillMaxWidth()) {
                Text(error, modifier = Modifier.padding(16.dp), fontSize = 18.sp)
            }
        }

        if (conversation.isProcessing) {
            FilledTonalButton(onClick = { conversation.cancelPending() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                Text("Processing…  Tap to stop", fontSize = 20.sp)
            }
        }

        val route = conversation.pendingRoute
        if (route != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { conversation.acceptPendingRoute()?.let(go) },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Yes, open it", fontSize = 20.sp) }
                OutlinedButton(
                    onClick = { conversation.declinePendingRoute() },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("No thanks", fontSize = 20.sp) }
            }
        }

        val story = conversation.pendingStory
        if (story != null) {
            Text("Story to save: $story", fontSize = 18.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { conversation.savePendingStory(appScope) },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Yes, save it", fontSize = 20.sp) }
                OutlinedButton(
                    onClick = { conversation.declinePendingStory() },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("No, don't save", fontSize = 20.sp) }
            }
        }

        BigText("Or tap one:")
        listOf(
            "Suggest something for me",
            "Tell me about my family",
            "Tell me about my chicken rice stall",
            "I would like to play a game",
            "I feel lonely",
            "I want to share a story"
        ).forEach { prompt ->
            OutlinedButton(
                onClick = { send(prompt) },
                enabled = !conversation.isProcessing && !conversation.hasEnded,
                modifier = Modifier.fillMaxWidth().height(64.dp)
            ) { Text(prompt, fontSize = 20.sp) }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            enabled = !conversation.isProcessing && !conversation.hasEnded,
            label = { Text("Type here", fontSize = 18.sp) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(
            onClick = { send() },
            enabled = !conversation.isProcessing && !conversation.hasEnded && input.isNotBlank(),
            modifier = Modifier.fillMaxWidth().height(72.dp)
        ) { Text("Send", fontSize = 26.sp) }

        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { conversation.endConversation() },
                enabled = !conversation.hasEnded,
                modifier = Modifier.weight(1f).height(64.dp)
            ) { Text("End", fontSize = 20.sp) }
            OutlinedButton(
                onClick = { conversation.reset() },
                modifier = Modifier.weight(1f).height(64.dp)
            ) { Text("New conversation", fontSize = 18.sp) }
        }
    }
}

private fun messageLabel(message: ChatMessage): String = when {
    message.role == ChatRole.USER -> "You"
    message.source == ReplySource.ONLINE -> "Companion (AI · online)"
    message.source == ReplySource.OFFLINE_FALLBACK -> "Companion (offline fallback)"
    else -> "Companion (AI)"
}
