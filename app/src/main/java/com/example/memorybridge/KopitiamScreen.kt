package com.example.memorybridge

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.util.Locale

/**
 * Phase 8: the teammate's Kopitiam Memory Shop (V7), packaged as an application asset and
 * loaded through a secure local origin (https://appassets.androidplatform.net). The original
 * game mechanics, MediaPipe hand tracking, gesture recognition and touch fallback are all
 * preserved. Camera video stays inside the WebView; it is never recorded or transmitted.
 */
private const val KOPITIAM_ORIGIN = "https://appassets.androidplatform.net"
private const val KOPITIAM_PAGE = "$KOPITIAM_ORIGIN/assets/kopitiam/index.html"

/** Result of one completed Kopitiam order, reported through the narrow native bridge. */
data class KopitiamResult(val score: Int, val drink: String, val spread: String)

/**
 * Phase 9: narrowly scoped, validated activity events derived from the teammate's real game
 * state machine (listen → coffee → toast → served, plus explicit help requests). Events drive
 * timely spoken guidance; nothing is simulated and no completion is assumed.
 */
data class KopitiamGameEvent(
    val type: String,   // order | stage | help
    val stage: String?, // coffee | toast | served (stage events only)
    val drink: String?,
    val spread: String?
)

/** Parses and validates the game's completion payloads. Pure JVM for unit testing. */
object KopitiamBridgeValidator {
    /**
     * Minimal JSON field extraction for the game's known, simple payload shape
     * (flat object, string/number values). Deliberately dependency-free so the
     * validation logic runs identically in unit tests and in the app.
     */
    private fun stringField(json: String, key: String): String? {
        val match = Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])*)\"").find(json)
            ?: return null
        return match.groupValues[1]
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
            .replace("\\n", " ")
    }

    private fun intField(json: String, key: String): Int? =
        Regex("\"" + Regex.escape(key) + "\"\\s*:\\s*(-?\\d+)").find(json)?.groupValues?.get(1)?.toIntOrNull()

    fun parseCompletion(json: String): KopitiamResult? {
        if (json.length > 600) return null
        if (stringField(json, "activity") != "kopitiam") return null
        if (stringField(json, "status") != "completed") return null
        val score = intField(json, "score") ?: return null
        if (score !in 0..4) return null
        val drink = stringField(json, "drink")?.take(40) ?: return null
        val spread = stringField(json, "spread")?.take(40) ?: return null
        return KopitiamResult(score, drink, spread)
    }

    fun details(result: KopitiamResult): String = "order: ${result.drink} / ${result.spread}"

    /** Parses the game's lifecycle events with the same strict limits as completions. */
    fun parseEvent(json: String): KopitiamGameEvent? {
        if (json.length > 300) return null
        val type = stringField(json, "type") ?: return null
        return when (type) {
            "order" -> KopitiamGameEvent(
                "order", null,
                stringField(json, "drink")?.take(40),
                stringField(json, "spread")?.take(40)
            )
            "stage" -> {
                val stage = stringField(json, "stage") ?: return null
                if (stage !in setOf("coffee", "toast", "served")) return null
                KopitiamGameEvent("stage", stage, null, null)
            }
            "help" -> KopitiamGameEvent("help", null, null, null)
            else -> null
        }
    }
}

/**
 * The only native interface exposed to the game page. The content is our bundled asset, and
 * every payload is validated before it touches app data. Nothing here can navigate, read
 * personal data, or start activities.
 */
private class KopitiamBridge(
    private val context: Context,
    private val store: Store,
    private val tts: TextToSpeech,
    private val onGameEvent: (KopitiamGameEvent) -> Unit = {}
) {
    private var lastPayload: String? = null
    private var lastPayloadAt = 0L

    /** serve() reports each completed order; duplicate events are dropped. */
    @JavascriptInterface
    fun onGameComplete(json: String) {
        if (json.length > 600) return
        val now = System.currentTimeMillis()
        if (json == lastPayload && now - lastPayloadAt < 5_000) return
        val result = KopitiamBridgeValidator.parseCompletion(json) ?: return
        lastPayload = json
        lastPayloadAt = now
        android.os.Handler(context.mainLooper).post {
            store.bump("kopitiam")
            store.recordActivity("kopitiam", result.score, "completed", KopitiamBridgeValidator.details(result))
            MemoryKakiAiLog.info("Kopitiam order completed score=${result.score}")
        }
    }

    /** Native TTS fallback for game phrases when WebView speech synthesis has no voices. */
    @JavascriptInterface
    fun speak(text: String, lang: String) {
        if (text.isBlank() || text.length > 400) return
        android.os.Handler(context.mainLooper).post {
            tts.language = when (lang) {
                "zh" -> Locale.SIMPLIFIED_CHINESE
                "yue" -> Locale("zh", "HK")
                "nan", "teo" -> Locale.SIMPLIFIED_CHINESE
                else -> Locale("en", "SG")
            }
            tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "kopitiam-${System.nanoTime()}")
        }
    }

    /** Phase 9: validated, real game-state events used for timely spoken guidance. */
    @JavascriptInterface
    fun onGameEvent(json: String) {
        val event = KopitiamBridgeValidator.parseEvent(json) ?: return
        android.os.Handler(context.mainLooper).post { onGameEvent(event) }
    }

    @JavascriptInterface
    fun stopSpeaking() {
        android.os.Handler(context.mainLooper).post { tts.stop() }
    }
}

/** Streams packaged assets for the local origin without enabling file access in the WebView. */
private class KopitiamAssetInterceptor(private val context: Context) : WebViewClient() {
    override fun shouldInterceptRequest(
        view: WebView,
        request: WebResourceRequest
    ): WebResourceResponse? {
        val url = request.url
        if (url.scheme != "https" || url.host != "appassets.androidplatform.net") return null
        val path = url.path ?: return null
        if (!path.startsWith("/assets/")) return null
        val assetPath = path.removePrefix("/assets/")
        if (assetPath.isEmpty() || assetPath.contains("..")) return null
        return runCatching {
            val stream = context.assets.open(assetPath)
            WebResourceResponse(mimeTypeFor(assetPath), null, stream)
        }.getOrNull()
    }

    private fun mimeTypeFor(path: String): String = when (path.substringAfterLast('.', "")) {
        "html" -> "text/html"
        "js", "mjs" -> "text/javascript"
        "css" -> "text/css"
        "wasm" -> "application/wasm"
        "json" -> "application/json"
        "png" -> "image/png"
        else -> "application/octet-stream"
    }
}

/** Grants WebView media (camera/microphone) only for our bundled local-origin game page. */
private class KopitiamChromeClient(
    private val cameraGranted: () -> Boolean,
    private val audioGranted: () -> Boolean
) : WebChromeClient() {
    override fun onPermissionRequest(request: PermissionRequest) {
        val originOk = request.origin.toString().startsWith(KOPITIAM_ORIGIN)
        val granted = mutableListOf<String>()
        if (request.resources.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE) && cameraGranted()) {
            granted += PermissionRequest.RESOURCE_VIDEO_CAPTURE
        }
        if (request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE) && audioGranted()) {
            granted += PermissionRequest.RESOURCE_AUDIO_CAPTURE
        }
        if (originOk && granted.isNotEmpty()) request.grant(granted.toTypedArray())
        else request.deny()
    }
}

@Composable
fun KopitiamScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var webView by remember { mutableStateOf<WebView?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> cameraGranted = granted }

    val tts = remember { TextToSpeech(context) { } }

    // Phase 9: optional, event-driven spoken guidance. One instruction at a time; the game's
    // own audio is quieted first so native guidance and game speech never overlap.
    var guideEnabled by rememberSaveable { mutableStateOf(false) }
    var guideLine by rememberSaveable { mutableStateOf<String?>(null) }
    var lastOrder by remember { mutableStateOf("" to "") }

    fun hushGameAudio() {
        webView?.evaluateJavascript(
            "window.MemoryKakiPage&&window.MemoryKakiPage.hush&&window.MemoryKakiPage.hush()", null
        )
    }

    fun speakGuide(line: String) {
        guideLine = line
        hushGameAudio()
        tts.language = Locale("en", "SG")
        tts.speak(line, TextToSpeech.QUEUE_FLUSH, null, "guide-${System.nanoTime()}")
    }

    /** Only real, validated game events advance the guidance; help requests repeat it. */
    fun onGameEvent(event: KopitiamGameEvent) {
        when (event.type) {
            "order" -> {
                lastOrder = (event.drink ?: "kopi") to (event.spread ?: "kaya")
                AssistantContextHolder.current = AppScreenContext(
                    Routes.KOPITIAM, activity = "kopitiam", step = "listening to the customer's order"
                )
                if (guideEnabled) {
                    speakGuide(
                        "The customer would like ${lastOrder.first} and ${lastOrder.second} toast. " +
                            "Press the button to hear the order, then tap Start."
                    )
                }
            }
            "stage" -> when (event.stage) {
                "coffee" -> {
                    AssistantContextHolder.current = AppScreenContext(
                        Routes.KOPITIAM, activity = "kopitiam", step = "preparing the drink"
                    )
                    if (guideEnabled) {
                        speakGuide(
                            "Now make the drink. Take a cup, pull the coffee sock four times, " +
                                "choose the powder, add water, and stir."
                        )
                    }
                }
                "toast" -> {
                    AssistantContextHolder.current = AppScreenContext(
                        Routes.KOPITIAM, activity = "kopitiam", step = "preparing the toast"
                    )
                    if (guideEnabled) {
                        speakGuide(
                            "Now prepare the toast: spread the ${lastOrder.second}, close the toast, " +
                                "and put it on the plate. Then press Serve."
                        )
                    }
                }
                "served" -> {
                    AssistantContextHolder.current = AppScreenContext(
                        Routes.KOPITIAM, activity = "kopitiam", step = "served the order"
                    )
                    if (guideEnabled) speakGuide("You served the order. Well done!")
                }
            }
            "help" -> guideLine?.let { speakGuide(it) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { webView?.evaluateJavascript("window.MemoryKakiPage&&window.MemoryKakiPage.stop()", null) }
            runCatching { webView?.onPause() }
            runCatching { webView?.destroy() }
            tts.stop()
            tts.shutdown()
            webView = null
        }
    }

    BackHandler {
        runCatching { webView?.evaluateJavascript("window.MemoryKakiPage&&window.MemoryKakiPage.stop()", null) }
        onBack()
    }

    Column(Modifier.fillMaxSize()) {
        if (!cameraGranted) {
            Column(
                Modifier.fillMaxWidth().padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    "Camera access is off. You can still play Kopitiam with touch controls.",
                    fontSize = 16.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Button(onClick = { permissionLauncher.launch(android.Manifest.permission.CAMERA) }) {
                    Text("Allow camera for hand gestures")
                }
            }
        }
        // Phase 9: guidance controls (toggle, repeat) sit directly above the game.
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedButton(onClick = {
                guideEnabled = !guideEnabled
                if (guideEnabled) {
                    speakGuide("Guidance is on. I will tell you what to do, one step at a time.")
                }
            }, modifier = Modifier.weight(1f)) {
                Text(if (guideEnabled) "🔊 Guidance on" else "🔇 Guidance off", fontSize = 14.sp)
            }
            if (guideEnabled) {
                OutlinedButton(onClick = { guideLine?.let { speakGuide(it) } }, Modifier.weight(1f)) {
                    Text("↻ Say again", fontSize = 14.sp)
                }
            }
        }
        if (guideEnabled) {
            guideLine?.let {
                Text(it, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp))
            }
        }
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    @SuppressLint("SetJavaScriptEnabled")
                    settings.javaScriptEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.cacheMode = WebSettings.LOAD_NO_CACHE
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = KopitiamAssetInterceptor(ctx)
                    webChromeClient = KopitiamChromeClient(
                        cameraGranted = { cameraGranted },
                        audioGranted = {
                            ContextCompat.checkSelfPermission(
                                ctx, android.Manifest.permission.RECORD_AUDIO
                            ) == PackageManager.PERMISSION_GRANTED
                        }
                    )
                    addJavascriptInterface(
                        KopitiamBridge(ctx, store, tts, onGameEvent = ::onGameEvent),
                        "MemoryKakiAndroid"
                    )
                    loadUrl(KOPITIAM_PAGE)
                    webView = this
                }
            }
        )
    }
}
