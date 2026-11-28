package com.example.memorybridge

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ---------------------------------------------------------------------------
// Phone Help: step-by-step INSTRUCTIONS, read aloud. This is not live on-screen
// guidance inside other apps (that needs an Accessibility Service, not built yet).
// ---------------------------------------------------------------------------
@Composable
fun PhoneHelpScreen(store: Store, onBack: () -> Unit) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    val tasks = remember {
        mapOf(
            "Call a family member" to listOf(
                "Find the green phone icon on your home screen and tap it.",
                "Tap Contacts at the bottom.",
                "Tap the name of the person you want to call.",
                "Tap the green call button. Wait for them to answer.",
                "To finish, tap the red button."
            ),
            "Send a message" to listOf(
                "Find the Messages icon on your home screen and tap it.",
                "Tap the Start chat button.",
                "Choose the person you want to message.",
                "Tap the box at the bottom and type or speak your message.",
                "Tap the arrow button to send."
            ),
            "See my photos" to listOf(
                "Find the Photos icon on your home screen and tap it.",
                "Scroll up and down to see your pictures.",
                "Tap a picture to make it bigger.",
                "Tap the back arrow to return."
            )
        )
    }
    var task by remember { mutableStateOf<String?>(null) }
    var step by remember { mutableIntStateOf(0) }
    val t = task

    if (t == null) {
        ScreenScaffold("Phone Help", onBack) {
            BigText("What would you like to do?")
            val taskIcons = mapOf(
                "Call a family member" to Icons.Rounded.Call,
                "Send a message" to Icons.Rounded.Sms,
                "See my photos" to Icons.Rounded.PhotoLibrary
            )
            tasks.keys.forEach { name -> BigButton(name, taskIcons[name]) { task = name; step = 0 } }
        }
    } else {
        val steps = tasks.getValue(t)
        ScreenScaffold(t, onBack = { task = null }) {
            BigText("Step ${step + 1} of ${steps.size}")
            Text(steps[step], fontSize = 30.sp, lineHeight = 40.sp)
            Button(
                onClick = { speak(steps[step]) },
                modifier = Modifier.fillMaxWidth().height(72.dp)
            ) { IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Read it to me", 22.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                TileButton(
                    onClick = { if (step > 0) step-- },
                    modifier = Modifier.weight(1f).height(72.dp)
                ) { Text("Previous", fontSize = 22.sp) }
                Button(
                    onClick = { if (step < steps.size - 1) step++ },
                    modifier = Modifier.weight(1f).height(72.dp)
                ) { Text("Next", fontSize = 22.sp) }
            }
            if (step == steps.size - 1) BigText("That's all the steps. Well done!")
        }
    }
}

// ---------------------------------------------------------------------------
// Reminders, routines and appointments added by the caregiver. Read-only for
// the elderly user; nothing here is invented by the app.
// ---------------------------------------------------------------------------
@Composable
fun RemindersScreen(store: Store, onBack: () -> Unit) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    val items by remember { mutableStateOf(store.reminders()) }

    ScreenScaffold("My Reminders", onBack) {
        if (items.isEmpty()) {
            BigText("You have no reminders yet.")
            Text(
                "Your family can add reminders, routines and appointments for you in Caregiver mode.",
                fontSize = 20.sp, lineHeight = 28.sp
            )
        } else {
            items.forEach { item ->
                val title = when (item.kind) {
                    "routine" -> "🕰  ${item.title}"
                    "appointment" -> "📅  ${item.title}"
                    else -> "🔔  ${item.title}"
                }
                BigButton(title) { speak("${item.title}. ${item.detail}") }
                if (item.detail.isNotBlank()) {
                    Text(item.detail, fontSize = 20.sp, lineHeight = 28.sp)
                }
                item.dateTime?.takeIf { it.isNotBlank() }?.let {
                    Text(it, fontSize = 17.sp, color = MemoryKakiColors.Coral)
                }
            }
        }
    }
}
