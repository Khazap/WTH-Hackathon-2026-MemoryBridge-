package com.example.memorybridge

import org.json.JSONObject

/**
 * The seam between the Kopitiam screens (native Compose, owned by the app) and whatever draws
 * the play board and tracks hands.
 *
 * Today the board is the teammate's V7 page in a WebView ([WebKopitiamBoard] in KopitiamScreen.kt,
 * events from assets/kopitiam/embed.js). Option B — a native board using CameraX + MediaPipe
 * Android — only has to implement [KopitiamBoard] and report the same [KopitiamGuide] /
 * [KopitiamOutcome] values; the screens do not change.
 */
interface KopitiamBoard {
    fun newOrder()
    fun beginCooking()
    fun next()
    fun resetCounter()
    fun runAction(index: Int)
    fun setCamera(on: Boolean)
    fun hush()
    fun stop()
}

enum class KopitiamStage { LISTEN, COFFEE, TOAST, SERVED;
    companion object {
        fun fromWire(value: String?): KopitiamStage? = when (value) {
            "listen" -> LISTEN
            "coffee" -> COFFEE
            "toast" -> TOAST
            "served" -> SERVED
            else -> null
        }
    }
}

data class KopitiamOrder(val drink: String, val spread: String) {
    private fun drinkName() = if (drink == "teh") "teh" else "kopi"
    private fun spreadName() = if (spread == "butter") "butter toast" else "kaya toast"

    /** What the customer says, as shown on screen. */
    fun display(): String = "One ${drinkName()} and one ${spreadName()}, please!"

    /** What the customer says aloud. TTS reads "kopi"/"teh" poorly, as V7 also noted. */
    fun spoken(language: String?): String =
        if (language == "中文") {
            "阿姨，我要一杯${if (drink == "teh") "茶" else "咖啡"}和一份${if (spread == "butter") "牛油吐司" else "咖椰吐司"}，谢谢。"
        } else {
            "Auntie, one ${if (drink == "teh") "tea" else "coffee"} and one ${spreadName()}, please!"
        }
}

data class KopitiamAction(val label: String, val enabled: Boolean)

data class KopitiamCamera(val status: String, val hint: String, val live: Boolean)

/** Current step of the game, one instruction at a time. */
data class KopitiamGuide(
    val stage: KopitiamStage,
    val title: String,
    val text: String,
    val note: String,
    val actions: List<KopitiamAction>,
    val camera: KopitiamCamera,
    val order: KopitiamOrder
)

data class KopitiamCheck(val name: String, val ok: Boolean)

data class KopitiamOutcome(
    val score: Int,
    val total: Int,
    val checks: List<KopitiamCheck>,
    val order: KopitiamOrder
) {
    val perfect: Boolean get() = total > 0 && score == total
}

/** Strict parsing of board messages: bounded sizes, known values only. Pure JVM for tests. */
object KopitiamEmbedParser {
    private const val MAX_JSON = 6_000
    private const val MAX_TEXT = 400
    private val drinks = setOf("kopi", "teh")
    private val spreads = setOf("kaya", "butter")

    private fun JSONObject.text(key: String, max: Int = MAX_TEXT) = optString(key).trim().take(max)

    private fun order(json: JSONObject?): KopitiamOrder? {
        json ?: return null
        val drink = json.optString("drink")
        val spread = json.optString("spread")
        if (drink !in drinks || spread !in spreads) return null
        return KopitiamOrder(drink, spread)
    }

    fun parseGuide(raw: String): KopitiamGuide? = runCatching {
        if (raw.length > MAX_JSON) return null
        val root = JSONObject(raw)
        if (root.optString("type") != "guide") return null
        val stage = KopitiamStage.fromWire(root.optString("stage")) ?: return null
        val order = order(root.optJSONObject("order")) ?: return null
        val actions = root.optJSONArray("actions")?.let { array ->
            (0 until minOf(array.length(), 8)).mapNotNull { i ->
                array.optJSONObject(i)?.let { KopitiamAction(it.text("label", 40), it.optBoolean("enabled")) }
            }
        }.orEmpty()
        val camera = root.optJSONObject("camera")?.let {
            KopitiamCamera(it.text("status", 80), it.text("hint", 200), it.optBoolean("live"))
        } ?: KopitiamCamera("Camera off", "", false)
        KopitiamGuide(stage, root.text("title", 80), root.text("text"), root.text("note", 200), actions, camera, order)
    }.getOrNull()

    fun parseResult(raw: String): KopitiamOutcome? = runCatching {
        if (raw.length > MAX_JSON) return null
        val root = JSONObject(raw)
        if (root.optString("type") != "result") return null
        val order = order(root.optJSONObject("order")) ?: return null
        val array = root.optJSONArray("checks") ?: return null
        val checks = (0 until minOf(array.length(), 8)).mapNotNull { i ->
            array.optJSONObject(i)?.let { KopitiamCheck(it.text("name", 60), it.optBoolean("ok")) }
        }
        if (checks.isEmpty()) return null
        KopitiamOutcome(checks.count { it.ok }, checks.size, checks, order)
    }.getOrNull()
}
