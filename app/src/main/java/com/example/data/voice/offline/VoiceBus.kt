package com.example.data.voice.offline

import kotlinx.coroutines.flow.MutableStateFlow

/** What ULTRON's speaker is really doing right now; the mask follows this. */
object VoiceBus {
    val speaking = MutableStateFlow(false)
    val level = MutableStateFlow(0f)
    val alert = MutableStateFlow(false)

    fun quiet() {
        speaking.value = false
        level.value = 0f
        alert.value = false
    }
}
