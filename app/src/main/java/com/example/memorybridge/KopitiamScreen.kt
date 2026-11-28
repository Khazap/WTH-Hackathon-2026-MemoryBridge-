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
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.compose.material3.Icon
import java.util.Locale

/**
 * Kopitiam Memory Shop. The start screen, step-by-step spoken guidance, touch helpers, progress
 * and result screen are native MemoryKaki UI. Only the play board (the teammate's V7 board with
 * MediaPipe hand tracking) is still a WebView, driven through assets/kopitiam/embed.js and
 * [KopitiamBoard], so it can be swapped for a native board later. Camera video stays inside the
 * WebView; it is never recorded or transmitted.
 */
private const val KOPITIAM_ORIGIN = "https://appassets.androidplatform.net"
private const val KOPITIAM_PAGE = "$KOPITIAM_ORIGIN/assets/kopitiam/index.html?embedded=1"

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
    private val onGameEvent: (KopitiamGameEvent) -> Unit = {},
    private val onGuide: (KopitiamGuide) -> Unit = {},
    private val onResult: (KopitiamOutcome) -> Unit = {}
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

    /** Current step, touch helpers and camera state from embed.js; drives the native screens. */
    @JavascriptInterface
    fun onGuide(json: String) {
        val guide = KopitiamEmbedParser.parseGuide(json)
            ?: return run { MemoryKakiAiLog.warn("Kopitiam guide rejected: ${json.take(200)}") }
        android.os.Handler(context.mainLooper).post { onGuide(guide) }
    }

    /** Per-check result from embed.js; the native result screen shows it. */
    @JavascriptInterface
    fun onResult(json: String) {
        val outcome = KopitiamEmbedParser.parseResult(json) ?: return
        android.os.Handler(context.mainLooper).post { onResult(outcome) }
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
    override fun onConsoleMessage(message: android.webkit.ConsoleMessage): Boolean {
        MemoryKakiAiLog.info("Kopitiam page ${message.messageLevel()}: ${message.message().take(300)} @${message.lineNumber()}")
        return true
    }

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

/** [KopitiamBoard] backed by the V7 page; every command goes through embed.js. */
private class WebKopitiamBoard(private val webView: () -> WebView?) : KopitiamBoard {
    private fun call(command: String) {
        webView()?.evaluateJavascript(
            "window.MemoryKakiPage&&window.MemoryKakiPage.$command", null
        )
    }
    override fun newOrder() = call("newOrder()")
    override fun beginCooking() = call("begin()")
    override fun next() = call("next()")
    override fun resetCounter() = call("reset()")
    override fun runAction(index: Int) = call("action($index)")
    override fun setCamera(on: Boolean) = call(if (on) "cameraOn()" else "cameraOff()")
    override fun hush() = call("hush()")
    override fun stop() = call("stop()")
}

private enum class KopitiamPhase { INTRO, PLAYING, RESULT }

/** Steps are compared without their live counters ("Cut open the packet (1/3)") so each is spoken once. */
internal fun kopitiamStepKey(title: String) = title.replace(Regex("\\s*\\(\\d+/\\d+\\)"), "").trim()
internal fun kopitiamSpokenStep(title: String) = kopitiamStepKey(title).replace(Regex("^\\d+\\.\\s*"), "")

/** Stops touches reaching the board underneath an overlay panel. */
private fun Modifier.blockTouches(): Modifier = pointerInput(Unit) {
    awaitPointerEventScope { while (true) awaitPointerEvent() }
}

@Composable
fun KopitiamScreen(store: Store, onBack: () -> Unit) {
    val context = LocalContext.current
    val language = remember { store.getProfile("language") ?: "English" }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, android.Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var webView by remember { mutableStateOf<WebView?>(null) }
    val board = remember { WebKopitiamBoard { webView } }

    var phase by rememberSaveable { mutableStateOf(KopitiamPhase.INTRO) }
    var guide by remember { mutableStateOf<KopitiamGuide?>(null) }
    var outcome by remember { mutableStateOf<KopitiamOutcome?>(null) }
    var useHands by rememberSaveable { mutableStateOf(true) }
    var cameraOn by remember { mutableStateOf(false) }
    var showWords by rememberSaveable { mutableStateOf(false) }
    var lastStep by remember { mutableStateOf("") }
    var lastSpoken by remember { mutableStateOf("") }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember { TextToSpeech(context) { status -> ttsReady = status == TextToSpeech.SUCCESS } }

    /** One voice at a time: the game's own audio is hushed before MemoryKaki speaks. */
    fun say(line: String, locale: Locale = Locale("en", "SG")) {
        if (line.isBlank()) return
        lastSpoken = line
        board.hush()
        tts.language = locale
        tts.speak(line, TextToSpeech.QUEUE_FLUSH, null, "kopitiam-${System.nanoTime()}")
    }

    fun sayOrder() {
        val order = guide?.order ?: return
        say(order.spoken(language), if (language == "中文") Locale.SIMPLIFIED_CHINESE else Locale("en", "SG"))
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        cameraGranted = granted
        if (granted) {
            board.setCamera(true)
            cameraOn = true
        } else {
            useHands = false
            say("No problem. You can play with touch instead.")
        }
    }

    fun requestCamera() {
        if (cameraGranted) {
            board.setCamera(true)
            cameraOn = true
        } else {
            permissionLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    fun handleGuide(next: KopitiamGuide) {
        guide = next
        AssistantContextHolder.current = AppScreenContext(
            Routes.KOPITIAM,
            activity = "kopitiam",
            step = when (next.stage) {
                KopitiamStage.LISTEN -> "listening to the customer's order"
                KopitiamStage.COFFEE -> "making the drink: ${kopitiamSpokenStep(next.title)}"
                KopitiamStage.TOAST -> "making the toast: ${kopitiamSpokenStep(next.title)}"
                KopitiamStage.SERVED -> "served the order"
            }
        )
        val key = kopitiamStepKey(next.title)
        if (phase == KopitiamPhase.PLAYING && key.isNotEmpty() && key != lastStep &&
            (next.stage == KopitiamStage.COFFEE || next.stage == KopitiamStage.TOAST)
        ) {
            lastStep = key
            say("${kopitiamSpokenStep(next.title)}. ${next.text}")
        }
    }

    fun handleResult(result: KopitiamOutcome) {
        outcome = result
        phase = KopitiamPhase.RESULT
        say(
            if (result.perfect) "Wah, good job! The customer loved it. You got ${result.score} out of ${result.total}."
            else "Thank you for trying! You got ${result.score} out of ${result.total}. " +
                "The customer wanted ${result.order.display()}"
        )
    }

    fun startCooking() {
        lastStep = ""
        phase = KopitiamPhase.PLAYING
        if (useHands && !cameraOn) requestCamera()
        board.beginCooking()
    }

    fun anotherOrder() {
        outcome = null
        showWords = false
        lastStep = ""
        board.newOrder()
        phase = KopitiamPhase.INTRO
    }

    fun leave() {
        board.stop()
        tts.stop()
        onBack()
    }

    LaunchedEffect(phase, ttsReady) {
        if (ttsReady && phase == KopitiamPhase.INTRO) {
            say("Welcome, shop owner! Tap Hear the order to listen to your customer.")
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { board.stop() }
            runCatching { webView?.onPause() }
            runCatching { webView?.destroy() }
            tts.stop()
            tts.shutdown()
            webView = null
        }
    }

    BackHandler { leave() }

    Box(Modifier.fillMaxSize().background(MemoryKakiColors.WarmCream)) {
        // ---- Playing: one instruction at a time, the board, one big next action ----
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledTonalButton(onClick = { leave() }, shape = RoundedCornerShape(16.dp)) { IconLabel(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 17.sp) }
                Spacer(Modifier.weight(1f))
                KopitiamStageProgress(guide?.stage ?: KopitiamStage.LISTEN)
            }
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 12.dp)
                    .background(Color.White, RoundedCornerShape(18.dp)).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    guide?.title?.ifBlank { null } ?: "Get ready",
                    fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold,
                    color = MemoryKakiColors.Teal
                )
                Text(guide?.text.orEmpty(), fontSize = 18.sp, lineHeight = 25.sp, color = MemoryKakiColors.Ink)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        guide?.let { say("${kopitiamSpokenStep(it.title)}. ${it.text}") }
                    }) { IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Say again", 16.sp) }
                    OutlinedButton(onClick = { sayOrder() }) { IconLabel(Icons.AutoMirrored.Rounded.ReceiptLong, "The order", 16.sp) }
                }
                val helpers = guide?.actions.orEmpty().withIndex().filter { it.value.enabled }
                if (helpers.isNotEmpty()) {
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Or tap:", fontSize = 15.sp, color = MemoryKakiColors.Ink)
                        helpers.forEach { (index, action) ->
                            Button(
                                onClick = { board.runAction(index) },
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = MemoryKakiColors.Gold,
                                    contentColor = MemoryKakiColors.Ink
                                )
                            ) { Text(action.label, fontSize = 16.sp) }
                        }
                    }
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth().padding(top = 8.dp)) {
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
                                audioGranted = { false }
                            )
                            addJavascriptInterface(
                                KopitiamBridge(
                                    ctx, store, tts,
                                    onGuide = { handleGuide(it) },
                                    onResult = { handleResult(it) }
                                ),
                                "MemoryKakiAndroid"
                            )
                            loadUrl(KOPITIAM_PAGE)
                            webView = this
                        }
                    }
                )
                guide?.camera?.let { camera ->
                    if (cameraOn || camera.live) {
                        Text(
                            (if (camera.live) "🟢 " else "⚪ ") + camera.status,
                            fontSize = 14.sp,
                            color = Color.White,
                            modifier = Modifier.align(Alignment.TopCenter).padding(6.dp)
                                .background(Color(0xCC1F2933), RoundedCornerShape(12.dp))
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth().padding(12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = {
                        if (cameraOn) {
                            board.setCamera(false)
                            cameraOn = false
                            useHands = false
                        } else {
                            useHands = true
                            requestCamera()
                        }
                    },
                    modifier = Modifier.height(64.dp)
                ) { IconLabel(if (cameraOn) Icons.Rounded.TouchApp else Icons.Rounded.PanTool, if (cameraOn) "Use touch" else "Use hands", 16.sp) }
                val stage = guide?.stage
                Button(
                    onClick = { board.next() },
                    enabled = stage == KopitiamStage.COFFEE || stage == KopitiamStage.TOAST,
                    modifier = Modifier.weight(1f).height(64.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) {
                    Text(
                        if (stage == KopitiamStage.TOAST) "Serve ✓" else "Next: toast →",
                        fontSize = 22.sp, fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        // ---- Start: the order, how to play, one Start button ----
        if (phase == KopitiamPhase.INTRO) {
            Column(
                Modifier.fillMaxSize().background(MemoryKakiColors.WarmCream).blockTouches()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FilledTonalButton(onClick = { leave() }, modifier = Modifier.height(56.dp), shape = RoundedCornerShape(18.dp)) { IconLabel(Icons.AutoMirrored.Rounded.ArrowBack, "Back", 20.sp) }
                Text(
                    "Kopitiam Memory Shop", fontSize = 30.sp, lineHeight = 36.sp,
                    fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal
                )
                Text(
                    "You are the shop owner today. Listen to the customer, remember the order, then make their breakfast.",
                    fontSize = 20.sp, lineHeight = 28.sp, color = MemoryKakiColors.Ink
                )
                GentlePanel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(Icons.Rounded.Person, size = 44.dp)
                        Text("  Your customer is ready", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    }
                    Button(
                        onClick = { sayOrder() },
                        enabled = guide != null,
                        modifier = Modifier.fillMaxWidth().height(64.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                    ) { if (guide == null) Text("Opening the shop…", fontSize = 22.sp) else IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Hear the order", 22.sp) }
                    OutlinedButton(onClick = { showWords = !showWords }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (showWords) "Hide the words" else "Show the words", fontSize = 18.sp)
                    }
                    if (showWords) guide?.order?.let {
                        Text("“${it.display()}”", fontSize = 22.sp, lineHeight = 30.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text("How do you want to play?", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    KopitiamModeCard(Icons.Rounded.PanTool, "My hands", "Uses the camera. Video stays on this phone.", useHands, Modifier.weight(1f)) { useHands = true }
                    KopitiamModeCard(Icons.Rounded.TouchApp, "Touch", "Drag items with your finger.", !useHands, Modifier.weight(1f)) { useHands = false }
                }
                GentlePanel {
                    if (useHands) {
                        Text("Hand moves", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        listOf(
                            "✊" to "Close your fist to pick something up",
                            "✋" to "Open your hand to put it down",
                            "↕" to "Move up and down to pull the coffee sock",
                            "✌" to "Open and close two fingers to cut the packet",
                            "↪" to "Tilt your wrist to pour",
                            "◯" to "Draw a circle to stir",
                            "☝" to "Point at Next / Serve and hold to finish"
                        ).forEach { (icon, line) -> KopitiamGestureRow(icon, line) }
                        Text("Sit comfortably with both hands in view. I will tell you each step.", fontSize = 16.sp)
                    } else {
                        Text("Touch", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        Text(
                            "Drag cups and food from the shelves onto the counter. Helper buttons appear for each step. I will tell you what to do.",
                            fontSize = 18.sp, lineHeight = 26.sp
                        )
                    }
                }
                Button(
                    onClick = { startCooking() },
                    enabled = guide != null,
                    modifier = Modifier.fillMaxWidth().height(76.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) { Text("Start cooking →", fontSize = 24.sp, fontWeight = FontWeight.Bold) }
            }
        }

        // ---- Result: celebration, what went well, a gentle memory prompt ----
        val result = outcome
        if (phase == KopitiamPhase.RESULT && result != null) {
            Column(
                Modifier.fillMaxSize().background(MemoryKakiColors.WarmCream).blockTouches()
                    .verticalScroll(rememberScrollState()).padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                IconBadge(
                    if (result.perfect) Icons.Rounded.Celebration else Icons.Rounded.SentimentSatisfied,
                    size = 104.dp,
                    tint = if (result.perfect) Color(0xFF8A5A00) else MemoryKakiColors.Teal,
                    background = if (result.perfect) Color(0xFFFFE6BF) else MemoryKakiColors.TealContainer
                )
                Text(
                    if (result.perfect) "Wah, good job!" else "Thank you for trying!",
                    fontSize = 32.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Teal
                )
                Text("${result.score} / ${result.total}", fontSize = 44.sp, fontWeight = FontWeight.Bold, color = MemoryKakiColors.Ink)
                GentlePanel {
                    result.checks.forEach { check ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                if (check.ok) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                contentDescription = if (check.ok) "Done" else "Missed",
                                tint = if (check.ok) MemoryKakiColors.Teal else MemoryKakiColors.Coral
                            )
                            Text(
                                "  " + check.name,
                                fontSize = 20.sp,
                                color = if (check.ok) MemoryKakiColors.Ink else MemoryKakiColors.Coral
                            )
                        }
                    }
                    if (!result.perfect) {
                        Text("The customer wanted: ${result.order.display()}", fontSize = 18.sp, lineHeight = 26.sp)
                    }
                }
                GentlePanel {
                    Text("A happy memory", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Text(
                        "Who did you enjoy kopi and kaya toast with? You can tell MemoryKaki a story. There is no right or wrong answer.",
                        fontSize = 18.sp, lineHeight = 26.sp
                    )
                }
                Text("This is a game score, not a health test.", fontSize = 14.sp, color = MemoryKakiColors.Ink)
                Button(
                    onClick = { anotherOrder() },
                    modifier = Modifier.fillMaxWidth().height(68.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = MemoryKakiColors.Teal)
                ) { Text("Another order", fontSize = 22.sp) }
                OutlinedButton(onClick = { leave() }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Text("Back to MemoryKaki", fontSize = 20.sp)
                }
                TextButton(onClick = { say(lastSpoken) }) { IconLabel(Icons.AutoMirrored.Rounded.VolumeUp, "Hear that again", 18.sp) }
            }
        }
    }
}

@Composable
private fun KopitiamStageProgress(stage: KopitiamStage) {
    val steps = listOf(
        KopitiamStage.LISTEN to "Listen",
        KopitiamStage.COFFEE to "Drink",
        KopitiamStage.TOAST to "Toast",
        KopitiamStage.SERVED to "Serve"
    )
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        steps.forEach { (value, label) ->
            val done = value.ordinal < stage.ordinal
            val current = value == stage
            Text(
                (if (done) "✓ " else "") + label,
                fontSize = 14.sp,
                fontWeight = if (current) FontWeight.Bold else FontWeight.Normal,
                color = if (current) Color.White else MemoryKakiColors.Ink,
                modifier = Modifier
                    .background(
                        when {
                            current -> MemoryKakiColors.Teal
                            done -> Color(0xFFCFE8E2)
                            else -> Color(0xFFEDE6D6)
                        },
                        RoundedCornerShape(10.dp)
                    )
                    .padding(horizontal = 8.dp, vertical = 5.dp)
            )
        }
    }
}

@Composable
private fun KopitiamModeCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    detail: String,
    selected: Boolean,
    modifier: Modifier,
    onClick: () -> Unit
) {
    Column(
        modifier
            .background(if (selected) Color(0xFFCFE8E2) else Color.White, RoundedCornerShape(18.dp))
            .border(
                if (selected) 3.dp else 1.dp,
                if (selected) MemoryKakiColors.Teal else Color(0xFFD8CFBC),
                RoundedCornerShape(18.dp)
            )
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        IconBadge(icon, size = 52.dp, background = if (selected) Color.White else MemoryKakiColors.TealContainer)
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        Text(detail, fontSize = 15.sp, lineHeight = 20.sp)
    }
}

@Composable
private fun KopitiamGestureRow(icon: String, line: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(icon, fontSize = 26.sp, modifier = Modifier.width(40.dp))
        Text(line, fontSize = 18.sp, lineHeight = 24.sp)
    }
}
