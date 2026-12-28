package com.example.data.voice.offline

import kotlinx.coroutines.flow.MutableStateFlow

/** What ULTRON's speaker is really doing right now; the mask follows this. */
object VoiceBus {
    val speaking = MutableStateFlow(false)
    val level = MutableStateFlow(0f)
    val alert = MutableStateFlow(false)

    /** True while the voice model is working, so decorative drawing can leave it the processor. */
    @Volatile var synthesizing = false

    @Volatile private var askedAt = 0L

    /** Called when the Boss has finished speaking. */
    fun asked() { askedAt = System.currentTimeMillis() }

    /** Milliseconds from the question to now, once per question. */
    fun takeWait(): Long {
        val at = askedAt
        askedAt = 0
        return if (at == 0L) 0 else System.currentTimeMillis() - at
    }

    fun quiet() {
        speaking.value = false
        level.value = 0f
        alert.value = false
    }
}
