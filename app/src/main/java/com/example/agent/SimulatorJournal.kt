package com.example.agent

import android.content.Context

/**
 * Remembers the simulation screenshots ULTRON saved, so the chat can list and reopen them
 * ("boss, simulation screenshots dikhao"). Keys are in ultron_sim_shots.
 */
object SimulatorJournal {
    private const val PREFS = "ultron_sim_shots"
    private const val MAX = 20

    fun record(context: Context, name: String, uri: String) {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val arr = org.json.JSONArray(p.getString("shots", "[]"))
        val entry = org.json.JSONObject()
            .put("name", name)
            .put("uri", uri)
            .put("at", System.currentTimeMillis())
        val fresh = org.json.JSONArray()
        fresh.put(entry)
        for (i in 0 until arr.length().coerceAtMost(MAX - 1)) fresh.put(arr.getJSONObject(i))
        p.edit().putString("shots", fresh.toString()).apply()
    }

    fun list(context: Context): List<Triple<String, String, Long>> = runCatching {
        val arr = org.json.JSONArray(
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("shots", "[]").orEmpty()
        )
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Triple(o.optString("name"), o.optString("uri"), o.optLong("at"))
        }
    }.getOrDefault(emptyList())

    /** Opens the most recent screenshot; returns a status line. */
    fun openLatest(context: Context): String {
        val latest = list(context).firstOrNull() ?: return "Boss, abhi koi simulation screenshot saved nahi hai. Sim khol ke 📷 button dabaiye."
        return runCatching {
            PhoneActions(context).openFile(android.net.Uri.parse(latest.second), "image/png")
            "Boss, latest simulation screenshot (${latest.first}) khol diya."
        }.getOrElse { "Boss, screenshot open nahi hua: ${it.message?.take(60)}" }
    }
}
