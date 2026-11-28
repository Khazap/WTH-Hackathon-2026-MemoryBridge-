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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
}

/**
 * The only native interface exposed to the game page. The content is our bundled asset, and
 * every payload is validated before it touches app data. Nothing here can navigate, read
 * personal data, or start activities.
 */
private class KopitiamBridge(
    private val context: Context,
    private val store: Store,
    private val tts: TextToSpeech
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
                    addJavascriptInterface(KopitiamBridge(ctx, store, tts), "MemoryKakiAndroid")
                    loadUrl(KOPITIAM_PAGE)
                    webView = this
                }
            }
        )
    }
}
