package com.example.memorybridge

/** Fixed companion lines that never need the online AI. */
object Companion {
    fun greeting(name: String?): String =
        "Hello ${name?.takeIf { it.isNotBlank() } ?: "friend"}! " +
            "I am your AI companion, not a person. How are you today?"
}
