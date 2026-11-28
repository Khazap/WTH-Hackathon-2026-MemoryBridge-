package com.example.memorybridge

import android.speech.tts.TextToSpeech
import android.media.ToneGenerator
import android.media.AudioManager
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.RepeatMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Switch
import androidx.compose.ui.Alignment
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import java.util.Locale

/**
 * Page layout used by every screen: a clear Back button, one big title, scrollable content,
 * all on the warm MemoryKaki background.
 */
@Composable
fun ScreenScaffold(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MemoryKakiColors.WarmCream)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        FilledTonalButton(
            onClick = onBack,
            modifier = Modifier.height(56.dp),
            shape = RoundedCornerShape(18.dp),
            contentPadding = PaddingValues(horizontal = 20.dp)
        ) { IconLabel(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 20.sp) }
        Text(
            title, fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
            color = MemoryKakiColors.Ink
        )
        content()
    }
}

/** A large, calm choice tile: white card, soft border, left-aligned label. */
@Composable
fun BigButton(label: String, icon: ImageVector? = null, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, MemoryKakiColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = MemoryKakiColors.Ink),
        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                IconBadge(icon)
                Spacer(Modifier.width(16.dp))
            }
            Text(
                label, fontSize = 23.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f)
            )
            Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MemoryKakiColors.InkSoft)
        }
    }
}

/** An icon in a soft teal circle: the app's standard way to illustrate a choice. */
@Composable
fun IconBadge(icon: ImageVector, size: Dp = 48.dp, tint: Color = MemoryKakiColors.Teal, background: Color = MemoryKakiColors.TealContainer) {
    Box(
        Modifier.size(size).clip(CircleShape).background(background),
        contentAlignment = Alignment.Center
    ) { Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(size * 0.52f)) }
}

/** Icon + text for use inside buttons. */
@Composable
fun IconLabel(icon: ImageVector, text: String, fontSize: TextUnit = 20.sp, fontWeight: FontWeight = FontWeight.SemiBold) {
    Icon(icon, contentDescription = null, modifier = Modifier.size((fontSize.value * 1.25f).dp))
    Spacer(Modifier.width(10.dp))
    Text(text, fontSize = fontSize, fontWeight = fontWeight)
}

/** A menu tile: icon badge above a short label, on a white card. */
@Composable
fun IconTile(icon: ImageVector, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.5.dp, MemoryKakiColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = MemoryKakiColors.Ink),
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 14.dp)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBadge(icon, size = 52.dp)
            Text(label, fontSize = 19.sp, lineHeight = 24.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
        }
    }
}

/** A person's initials in a coloured circle, used when there is no photo. */
@Composable
fun InitialsAvatar(name: String, size: Dp = 64.dp) {
    val initials = name.split(" ").filter { it.isNotBlank() }.take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    val palette = listOf(
        Color(0xFFCFE8E2) to Color(0xFF00504E),
        Color(0xFFFFE6BF) to Color(0xFF6B4A00),
        Color(0xFFFFDAD3) to Color(0xFF7A2A1E),
        Color(0xFFDDE3F6) to Color(0xFF2E3F73)
    )
    val (bg, fg) = palette[(name.hashCode() and 0x7fffffff) % palette.size]
    Box(Modifier.size(size).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
        Text(initials, fontSize = (size.value * 0.38f).sp, fontWeight = FontWeight.Bold, color = fg)
    }
}

/** The standard choice button on elderly screens: white tile, soft border, rounded corners. */
@Composable
fun TileButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.5.dp, MemoryKakiColors.Line),
        colors = ButtonDefaults.outlinedButtonColors(containerColor = Color.White, contentColor = MemoryKakiColors.Ink),
        content = content
    )
}

@Composable
fun BigText(text: String) {
    Text(text, fontSize = 22.sp, lineHeight = 31.sp, color = MemoryKakiColors.Ink)
}

/** A titled white card that groups related settings (caregiver mode). */
@Composable
fun SettingsSection(title: String, note: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .background(Color.White, RoundedCornerShape(22.dp))
            .border(1.dp, MemoryKakiColors.LineSoft, RoundedCornerShape(22.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(title, fontSize = 21.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal)
        note?.let { Text(it, fontSize = 16.sp, lineHeight = 22.sp, color = MemoryKakiColors.InkSoft) }
        content()
    }
}

/** One labelled on/off setting with a plain-language explanation. */
@Composable
fun SettingSwitch(title: String, detail: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, color = MemoryKakiColors.Ink)
            Text(detail, fontSize = 16.sp, lineHeight = 22.sp, color = MemoryKakiColors.InkSoft)
        }
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

/** Shared elderly-facing visual language: warm, high contrast, generous spacing. */
object MemoryKakiColors {
    val WarmCream = Color(0xFFFFF8EC)
    val Teal = Color(0xFF006B68)
    val TealContainer = Color(0xFFCFE8E2)
    val Gold = Color(0xFFE7A63A)
    val Coral = Color(0xFFB4402F)
    val Ink = Color(0xFF1F2933)
    val InkSoft = Color(0xFF4B5563)
    val Line = Color(0xFFDCD2C1)
    val LineSoft = Color(0xFFEAE2D3)
}

@Composable
fun CompanionAvatar(state: CompanionState, modifier: Modifier = Modifier) {
    val active = state == CompanionState.LISTENING || state == CompanionState.SPEAKING
    val scale by animateFloatAsState(
        if (active) 1.05f else 1f,
        animationSpec = if (active) infiniteRepeatable(tween(700), RepeatMode.Reverse) else tween(250),
        label = "companionPulse"
    )
    val alpha by animateFloatAsState(if (state == CompanionState.PROCESSING) .62f else 1f, label = "companionAlpha")
    Image(
        painter = painterResource(R.drawable.memorykaki_otter),
        contentDescription = "MemoryKaki companion, ${state.name.lowercase()}",
        modifier = modifier.scale(scale).alpha(alpha)
    )
}

@Composable
fun GentlePanel(content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxWidth().background(MemoryKakiColors.WarmCream, RoundedCornerShape(24.dp)).padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

fun playGentleCue(kind: Int = ToneGenerator.TONE_PROP_BEEP2) {
    ToneGenerator(AudioManager.STREAM_MUSIC, 35).startTone(kind, 90)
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
