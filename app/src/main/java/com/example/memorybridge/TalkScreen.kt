package com.example.memorybridge

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private data class Msg(val fromUser: Boolean, val text: String)

@Composable
fun TalkScreen(store: Store, onBack: () -> Unit, go: (String) -> Unit) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    val msgs = remember { mutableStateListOf(Msg(false, Companion.greeting(store))) }
    var input by remember { mutableStateOf("") }
    var suggestion by remember { mutableStateOf<String?>(null) }
    var awaitingStory by remember { mutableStateOf(false) }
    var pendingStory by remember { mutableStateOf<String?>(null) }

    fun say(text: String) {
        msgs.add(Msg(false, text))
        speak(text)
    }

    fun send() {
        val text = input.trim()
        if (text.isEmpty()) return
        input = ""
        msgs.add(Msg(true, text))
        store.bump("talk")
        suggestion = null
        if (awaitingStory) {
            awaitingStory = false
            pendingStory = text
            say("Thank you for sharing that. Would you like me to save this story?")
            return
        }
        val r = Companion.reply(text, store)
        say(r.text)
        suggestion = r.routeSuggestion
        awaitingStory = r.wantsStory
    }

    ScreenScaffold("Talk to Me", onBack) {
        msgs.forEach { m ->
            Box(Modifier.fillMaxWidth()) {
                Card(
                    modifier = Modifier
                        .align(if (m.fromUser) Alignment.CenterEnd else Alignment.CenterStart)
                        .fillMaxWidth(0.9f)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            if (m.fromUser) "You" else "Companion (AI)",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Text(m.text, fontSize = 22.sp, lineHeight = 30.sp)
                        if (!m.fromUser) {
                            OutlinedButton(onClick = { speak(m.text) }) { Text("🔊 Read aloud", fontSize = 18.sp) }
                        }
                    }
                }
            }
        }

        // Permission before anything is opened or saved
        val route = suggestion
        if (route != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = { suggestion = null; go(route) },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Yes, open it", fontSize = 20.sp) }
                OutlinedButton(
                    onClick = { suggestion = null },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("No thanks", fontSize = 20.sp) }
            }
        }
        val story = pendingStory
        if (story != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(
                    onClick = {
                        val title = story.take(30).trimEnd() + if (story.length > 30) "…" else ""
                        store.addMemory("Stories", title, story)
                        pendingStory = null
                        say("I have saved your story. Your family can find it in Caregiver mode.")
                    },
                    modifier = Modifier.weight(1f).height(64.dp)
                ) { Text("Yes, save it", fontSize = 20.sp) }
                OutlinedButton(
                    onClick = { pendingStory = null; say("Okay, I have not saved it.") },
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
        ).forEach { q ->
            OutlinedButton(
                onClick = { input = q; send() },
                modifier = Modifier.fillMaxWidth().height(64.dp)
            ) { Text(q, fontSize = 20.sp) }
        }

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text("Type here", fontSize = 18.sp) },
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 22.sp),
            modifier = Modifier.fillMaxWidth()
        )
        Button(onClick = { send() }, modifier = Modifier.fillMaxWidth().height(72.dp)) {
            Text("Send", fontSize = 26.sp)
        }
    }
}
