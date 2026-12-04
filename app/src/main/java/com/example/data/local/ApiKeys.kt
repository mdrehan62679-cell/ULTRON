package com.example.data.local

import com.example.BuildConfig

/**
 * Keys currently in use. Keys typed into the app's Connect screen win;
 * keys baked in at build time (.env / GitHub secrets) are the fallback.
 */
object ApiKeys {
    @Volatile var userGemini: String = ""
    @Volatile var userGeminiModel: String = ""
    @Volatile var userElevenLabs: String = ""
    @Volatile var userDeepSeek: String = ""

    fun isUsable(key: String): Boolean {
        val k = key.trim()
        return k.isNotEmpty() && !k.startsWith("YOUR_") && !k.startsWith("MY_")
    }

    private fun pick(user: String, buildTime: String): String =
        when {
            isUsable(user) -> user.trim()
            isUsable(buildTime) -> buildTime.trim()
            else -> ""
        }

    val gemini: String get() = pick(userGemini, "")
    val geminiModel: String get() = userGeminiModel.trim()
    val elevenLabs: String get() = pick(userElevenLabs, BuildConfig.ELEVENLABS_API_KEY)
    val deepSeek: String get() = pick(userDeepSeek, BuildConfig.DEEPSEEK_API_KEY)

    fun apply(settings: UltronSettings) {
        userGemini = settings.geminiApiKey
        userGeminiModel = settings.geminiModel
        userElevenLabs = settings.elevenLabsApiKey
        userDeepSeek = settings.deepSeekApiKey
    }
}
