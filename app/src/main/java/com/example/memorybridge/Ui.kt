package com.example.memorybridge

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale

/** Page layout used by every screen: big Back button, big title, scrollable content. */
@Composable
fun ScreenScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Button(onClick = onBack, modifier = Modifier.height(64.dp)) {
            Text("⬅  Back", fontSize = 24.sp)
        }
        Text(title, fontSize = 34.sp, lineHeight = 42.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
fun BigButton(label: String, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(80.dp)
    ) { Text(label, fontSize = 24.sp) }
}

@Composable
fun BigText(text: String) {
    Text(text, fontSize = 24.sp, lineHeight = 34.sp)
}

/**
 * Read-aloud using the phone's built-in text-to-speech (on-device).
 * English and Chinese only; Singapore Hokkien is NOT supported.
 */
@Composable
fun rememberSpeaker(language: String): (String) -> Unit {
    val context = LocalContext.current
    var ready by remember { mutableStateOf(false) }
    val holder = remember { arrayOfNulls<TextToSpeech>(1) }
    DisposableEffect(Unit) {
        holder[0] = TextToSpeech(context) { status -> ready = status == TextToSpeech.SUCCESS }
        onDispose {
            holder[0]?.stop()
            holder[0]?.shutdown()
        }
    }
    return { text ->
        val tts = holder[0]
        if (ready && tts != null) {
            tts.setLanguage(if (language == "中文") Locale.CHINA else Locale.US)
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "mb")
        }
    }
}
