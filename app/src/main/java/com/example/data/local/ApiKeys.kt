package com.example.data.local

import com.example.BuildConfig

/**
 * Keys currently in use — ALL OPTIONAL now. ULTRON's built-in keyless free brain
 * (KeylessAi) answers without any of these; a key only upgrades that lane.
 * Keys typed into the app's Connect screen win; keys baked in at build time
 * (.env / GitHub secrets) are the fallback.
 */
object ApiKeys {
    @Volatile var userGemini: String = ""
    @Volatile var userGeminiModel: String = ""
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
    val deepSeek: String get() = pick(userDeepSeek, BuildConfig.DEEPSEEK_API_KEY)
    /** Claude (Anthropic API) — fully optional; ClaudeCore uses it automatically when present. */
    val claude: String get() = pick(userClaude, "")

    fun apply(settings: UltronSettings) {
        userGemini = settings.geminiApiKey
        userGeminiModel = settings.geminiModel
        userDeepSeek = settings.deepSeekApiKey
        userClaude = settings.claudeApiKey
        offline = settings.offlineMode
    }
}
