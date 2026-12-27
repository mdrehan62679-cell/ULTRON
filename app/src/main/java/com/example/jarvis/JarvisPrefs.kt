package com.example.jarvis

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray

/** Settings for all the OpenJarvis-style features (connectors, digest, operators, channels…). */
class JarvisPrefs(context: Context) {
    private val sp: SharedPreferences = context.applicationContext.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun s(k: String, d: String = "") = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()

    var city: String get() = s("city", "Bengaluru"); set(v) = put("city", v)
    var gmailAddress: String get() = s("gmail_addr"); set(v) = put("gmail_addr", v.trim())
    var gmailAppPassword: String get() = com.example.v6.SecureStore.unseal(s("gmail_pw")); set(v) = put("gmail_pw", com.example.v6.SecureStore.seal(v.replace(" ", "")))
    var newsTopics: String get() = s("news_topics", "India, technology, AI"); set(v) = put("news_topics", v)

    var digestEnabled: Boolean get() = sp.getBoolean("digest_on", false); set(v) = sp.edit().putBoolean("digest_on", v).apply()
    var digestHour: Int get() = sp.getInt("digest_h", 8); set(v) = sp.edit().putInt("digest_h", v).apply()
    var digestMinute: Int get() = sp.getInt("digest_m", 0); set(v) = sp.edit().putInt("digest_m", v).apply()
    var lastDigest: String get() = s("last_digest"); set(v) = put("last_digest", v)

    var telegramToken: String get() = com.example.v6.SecureStore.unseal(s("tg_token")); set(v) = put("tg_token", com.example.v6.SecureStore.seal(v.trim()))
    var telegramChatId: Long get() = sp.getLong("tg_chat", 0L); set(v) = sp.edit().putLong("tg_chat", v).apply()
    var telegramOffset: Long get() = sp.getLong("tg_offset", 0L); set(v) = sp.edit().putLong("tg_offset", v).apply()
    val pairCode: String
        get() = s("pair_code").ifBlank { (100000 + java.security.SecureRandom().nextInt(900000)).toString().also { put("pair_code", it) } }

    var n8nUrl: String get() = s("n8n_url"); set(v) = put("n8n_url", v.trim())

    fun array(key: String): JSONArray = runCatching { JSONArray(s(key, "[]")) }.getOrDefault(JSONArray())
    fun saveArray(key: String, a: JSONArray) = put(key, a.toString())

    companion object {
        const val OPERATORS = "operators"
        const val ROUTINES = "routines"
        const val SKILLS = "skills_installed"
        const val MCP = "mcp_servers"
        const val TRACES = "traces"
    }
}
