package com.example.agent

import android.content.Context
import android.media.AudioManager

/** Fixed lines ULTRON speaks, and the words that end a continuous voice session. */
object Conversation {
    const val GREETING = "Assalamualaikum, Boss. ULTRON is online. How can I help you?"

    const val RECEPTIONIST_GREETING =
        "Assalamualaikum! Rehan sir abhi busy hain. Kya aap mujhe bata sakte hain ki aapne kyun call kiya? Main unhe bata dunga."

    private val END_PHRASES = setOf(
        "bas", "bus", "stop", "ruko", "ruk jao", "band karo", "chup", "bye", "goodbye", "bye bye",
        "khuda hafiz", "allah hafiz", "that's all", "thats all", "bas itna hi", "thank you bas",
        "बस", "रुको", "रुक जाओ", "बंद करो", "चुप", "बाय", "स्टॉप", "खुदा हाफिज", "अल्लाह हाफिज"
    )

    /** Not while music, a video or a call is playing: ULTRON would take that audio as a command. */
    fun canReopenMic(context: Context): Boolean {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        return !com.example.v6.VoiceSession.active.value && !audio.isMusicActive && audio.mode == AudioManager.MODE_NORMAL
    }

    /** Only a whole utterance ends the session, so "gaana band karo" is still a command. */
    fun isEndPhrase(text: String): Boolean {
        val words = text.lowercase()
            .replace(Regex("[.,!?।]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() && it != "ultron" && it != "अल्ट्रॉन" }
        return words.joinToString(" ") in END_PHRASES
    }
}
