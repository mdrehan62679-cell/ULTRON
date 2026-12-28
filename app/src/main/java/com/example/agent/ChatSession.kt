package com.example.agent

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/**
 * The chat shown on the home screen. It starts fresh when the app process starts and when voice is
 * opened again after it was switched off. Old chats stay in History.
 */
object ChatSession {
    val start = MutableStateFlow(System.currentTimeMillis())
    private var voiceEnded = false

    private fun prefs(c: Context) = c.getSharedPreferences("ultron_chats", Context.MODE_PRIVATE)

    fun starts(c: Context): List<Long> = prefs(c).getStringSet("starts", emptySet()).orEmpty().mapNotNull { it.toLongOrNull() }

    fun newChat(c: Context) {
        val now = System.currentTimeMillis()
        start.value = now
        voiceEnded = false
        val kept = (starts(c) + now).sorted().takeLast(300).map { it.toString() }.toSet()
        prefs(c).edit().putStringSet("starts", kept).apply()
    }

    fun onVoiceEnd() { voiceEnded = true }
    fun onVoiceStart(c: Context) { if (voiceEnded) newChat(c) }
}
