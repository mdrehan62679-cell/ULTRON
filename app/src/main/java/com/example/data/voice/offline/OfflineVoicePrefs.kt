package com.example.data.voice.offline

/** ULTRON's one permanent voice: "style 7". Deliberately constants, so nothing can change it. */
object UltronVoiceStyle {
    /** Speaker index of style 7 (styles are numbered from 1 for the Boss). */
    const val SPEAKER = 6
    /** Playback pitch; the approved sample plays at 39690 Hz from a 44100 Hz model. */
    const val PITCH = 0.9f
    const val SPEED = 1.0f
    const val BASS = 0.8f
    const val METAL = 0.25f
}
