package com.example.memorybridge

/**
 * Short spoken lines for when the online AI cannot answer. Keyed by the caregiver's
 * language setting ("English" or "中文"). Add Malay and Tamil here later.
 */
object AssistantMessages {
    const val CANNOT_CONNECT = "cannot_connect"
    const val TURNED_OFF = "turned_off"
    const val NOT_SET_UP = "not_set_up"

    private val english = mapOf(
        CANNOT_CONNECT to "Sorry, I can't connect right now. Please try again in a moment.",
        TURNED_OFF to "Talking with me is turned off in caregiver settings. Please ask your caregiver to turn it on.",
        NOT_SET_UP to "Sorry, I am not set up to talk yet. Please ask your caregiver for help."
    )

    private val mandarin = mapOf(
        CANNOT_CONNECT to "对不起，我现在连接不上。请稍后再试一次。",
        TURNED_OFF to "和我聊天的功能已在照顾者设置中关闭。请让您的照顾者打开它。",
        NOT_SET_UP to "对不起，我还没有设置好，暂时不能聊天。请找您的照顾者帮忙。"
    )

    fun get(key: String, language: String?): String {
        val table = if (language == "中文" || language.equals("Mandarin", ignoreCase = true)) mandarin else english
        return table[key] ?: english.getValue(key)
    }
}
