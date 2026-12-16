package com.example.v6

import android.content.Context
import com.example.agent.AiProviders
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.URI
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/**
 * The "virtual computer": commands run on the Boss's own laptop by laptop-agent/ultron_agent.py.
 * Requests and replies are signed with the shared token, which itself is never sent.
 * Every command waits for the Boss's spoken or typed approval.
 */
object LaptopLink {
    private const val PREFS = "ultron_laptop"
    private const val APPROVAL_WINDOW = 5 * 60_000L

    @Volatile private var pending: Pair<String, Long>? = null

    fun url(c: Context): String = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("url", "").orEmpty()

    fun save(c: Context, url: String, token: String): Boolean {
        val clean = url.trim().trimEnd('/')
        if (clean.isNotEmpty()) {
            val host = runCatching { URI(clean).host }.getOrNull() ?: return false
            if (!NetGuard.isPrivateHost(host)) return false
        }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("url", clean).apply()
        if (token.isNotBlank()) SecureStore.put(c, "laptop_token", token)
        return true
    }

    fun configured(c: Context) = url(c).isNotBlank() && SecureStore.get(c, "laptop_token").isNotBlank()

    /** Holds a command until the Boss approves it. */
    fun queue(c: Context, command: String): String {
        if (!configured(c)) return "Laptop is not set up. Run laptop-agent/ultron_agent.py on the laptop and enter its address and token in V6 Hub > Laptop."
        if (command.isBlank()) return "No command given."
        pending = command.trim() to System.currentTimeMillis()
        return "NOT RUN YET. Waiting for approval of this laptop command: ${command.trim()}\nThe Boss must say \"approve laptop\"."
    }

    fun pendingCommand(): String? = pending?.takeIf { System.currentTimeMillis() - it.second < APPROVAL_WINDOW }?.first

    fun drop() {
        pending = null
    }

    fun runApproved(c: Context): String {
        val command = pendingCommand() ?: return "Nothing is waiting for approval."
        pending = null
        return runCatching { send(c, command) }.getOrElse { "Laptop could not be reached: ${it.message?.take(120)}" }
    }

    private fun send(c: Context, command: String): String {
        val token = SecureStore.get(c, "laptop_token")
        val body = JSONObject().put("cmd", command).toString()
        val time = (System.currentTimeMillis() / 1000).toString()
        val nonce = ByteArray(16).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }
        val request = Request.Builder().url(url(c) + "/run")
            .header("X-Ultron-Time", time)
            .header("X-Ultron-Nonce", nonce)
            .header("X-Ultron-Sign", Signing.hmac(token, "$time\n$nonce\n$body"))
            .post(body.toByteArray().toRequestBody("application/json".toMediaType()))
            .build()
        val client = AiProviders.http.newBuilder().readTimeout(150, TimeUnit.SECONDS)
            .followRedirects(false).build()
        client.newCall(request).execute().use { r ->
            val reply = r.body?.string().orEmpty()
            if (!r.isSuccessful) return "Laptop refused the request (HTTP ${r.code}). Check the token and both clocks."
            if (r.header("X-Ultron-Sign") != Signing.hmac(token, "$nonce\n$reply")) {
                return "Reply was not signed with your token, so I ignored it."
            }
            val o = JSONObject(reply)
            return "Laptop ran: $command\nExit code ${o.optInt("exit")}\n${o.optString("output").ifBlank { "(no output)" }.takeLast(3000)}"
        }
    }
}
