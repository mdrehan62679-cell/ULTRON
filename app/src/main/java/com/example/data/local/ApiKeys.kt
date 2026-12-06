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
    @Volatile var userClaude: String = ""
    @Volatile var offline: Boolean = false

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
    /** Optional voice-ID connection from Voice Studio. Empty = free on-device voice. */
    @Volatile var studioEleven: String = ""
    val elevenLabs: String get() = when {
        isUsable(userElevenLabs) -> userElevenLabs.trim()
        isUsable(studioEleven) -> studioEleven.trim()
        isUsable(BuildConfig.ELEVENLABS_API_KEY) -> BuildConfig.ELEVENLABS_API_KEY.trim()
        else -> ""
    }
    val deepSeek: String get() = pick(userDeepSeek, BuildConfig.DEEPSEEK_API_KEY)
    /** Paid Claude removed — ULTRON uses free Gemini (+ optional DeepSeek). */
    val claude: String get() = ""

    fun apply(settings: UltronSettings) {
        userGemini = settings.geminiApiKey
        userGeminiModel = settings.geminiModel
        userElevenLabs = settings.elevenLabsApiKey
        userDeepSeek = settings.deepSeekApiKey
        userClaude = settings.claudeApiKey
        offline = settings.offlineMode
    }
}
