package com.example.memorybridge

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2

private data class Activity(
    val id: String, val title: String, val how: String, val emoji: String,
    val done: String, val prompt: String
)

private val ACTIVITIES = listOf(
    Activity("kopi", "☕ Making kopi", "Drag your finger DOWN the screen, like pouring.", "☕",
        "Your kopi is ready! Smells lovely.", "Did you enjoy making kopi when you were younger?"),
    Activity("cook", "🍳 Cooking", "Draw circles with your finger, like stirring a wok.", "🍳",
        "Dinner is ready!", "What did you enjoy cooking for your family?"),
    Activity("garden", "🌱 Gardening", "Drag your finger from LEFT to RIGHT, like watering.", "🌱",
        "The plants are happy and green.", "What plants did you enjoy growing?")
)

/**
 * C2 movement-based reminiscence, TOUCH VERSION. The team doc asks for camera hand tracking;
 * that is NOT built. Here the familiar movement is drawn on the touch screen. A "Skip the movement"
 * button is always there. Nothing is scored; there is no wrong response.
 */
@Composable
fun ReminiscenceGame(store: Store, onOpenKopitiam: () -> Unit = {}) {
    val speak = rememberSpeaker(store.getProfile("language") ?: "English")
    var picked by remember { mutableStateOf<Activity?>(null) }
    val a = picked
    if (a == null) {
        BigText("Pick something familiar. Move your finger like the real thing. There is no right or wrong.")
        BigButton("☕ Kopitiam Memory Shop") {
            onOpenKopitiam()
            store.bump("c2_kopitiam_entry")
        }
        ACTIVITIES.forEach { act -> BigButton(act.title) { picked = act; store.bump("c2_" + act.id) } }
        return
    }
    var progress by remember(a.id) { mutableFloatStateOf(0f) }   // 0..1
    var lastAngle by remember(a.id) { mutableFloatStateOf(0f) }
    var finished by remember(a.id) { mutableStateOf(false) }

    fun finish() {
        if (!finished) { finished = true; progress = 1f; playGentleCue(); speak(a.done + " " + a.prompt) }
    }

    GentlePanel {
        Text(
            if (a.id == "kopi") "A quiet kopitiam morning" else if (a.id == "cook") "A familiar home kitchen" else "A gentle garden moment",
            fontSize = 25.sp, color = MemoryKakiColors.Teal
        )
        Text(if (a.id == "kopi") "Pour slowly. Watch the cup fill with coffee." else "Move at your own pace. There is no wrong way.", fontSize = 18.sp)
    }
    BigText(a.how)
    if (!finished) {
        Box(
            Modifier.fillMaxWidth().height(320.dp)
                .pointerInput(a.id) {
                    detectDragGestures(
                        onDragStart = { lastAngle = 0f },
                        onDrag = { change, drag ->
                            change.consume()
                            if (finished) return@detectDragGestures
                            when (a.id) {
                                "kopi" -> progress += maxOf(0f, drag.y) / 900f
                                "garden" -> progress += maxOf(0f, drag.x) / 900f
                                else -> {
                                    // circular motion: add up the turning angle between drag steps
                                    val ang = atan2(drag.y, drag.x)
                                    if (lastAngle != 0f) {
                                        var d = abs(ang - lastAngle)
                                        if (d > PI.toFloat()) d = 2 * PI.toFloat() - d
                                        progress += d / (6 * PI.toFloat())
                                    }
                                    lastAngle = if (ang == 0f) 0.0001f else ang
                                }
                            }
                            if (progress >= 1f) finish()
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(Modifier.fillMaxWidth().height(320.dp)) {
                drawRect(Color(0xFFE8EEF7), size = size)
                drawRect(Color(0xFF8D6E63), topLeft = Offset(0f, size.height * (1f - progress.coerceIn(0f, 1f))),
                    size = Size(size.width, size.height * progress.coerceIn(0f, 1f)))
            }
            if (a.id == "kopi") {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🫖", fontSize = 58.sp)
                    Text("☕", fontSize = (54 + 34 * progress.coerceIn(0f, 1f)).sp)
                }
            } else Text(a.emoji, fontSize = (60 + 40 * progress.coerceIn(0f, 1f)).sp)
        }
        BigText("${(progress.coerceIn(0f, 1f) * 100).toInt()}%")
        OutlinedButton(onClick = { finish() }, Modifier.fillMaxWidth().height(64.dp)) {
            Text("Skip the movement", fontSize = 22.sp)
        }
    } else {
        Text(a.emoji, fontSize = 96.sp)
        BigText(a.done)
        BigText(a.prompt)
        BigText("You can tell me about it in Talk to Me, or just enjoy it.")
        Button(onClick = { picked = null }, Modifier.fillMaxWidth().height(72.dp)) {
            Text("Another activity", fontSize = 24.sp)
        }
    }
}
