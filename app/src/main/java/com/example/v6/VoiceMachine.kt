package com.example.v6

/** The continuous conversation loop, kept free of Android so it can be tested. */
enum class VoiceState { IDLE, LISTENING, THINKING, SPEAKING, PAUSED, ENDED }

enum class VoiceEvent { START, HEARD, SILENCE, SILENCE_LIMIT, REPLY_STARTED, REPLY_FINISHED, INTERRUPT, PAUSE, RESUME, END }

object VoiceMachine {
    fun next(state: VoiceState, event: VoiceEvent): VoiceState = when {
        state == VoiceState.ENDED -> VoiceState.ENDED
        event == VoiceEvent.END -> VoiceState.ENDED
        event == VoiceEvent.PAUSE -> VoiceState.PAUSED
        else -> when (state) {
            VoiceState.IDLE -> if (event == VoiceEvent.START) VoiceState.LISTENING else state
            VoiceState.LISTENING -> when (event) {
                VoiceEvent.HEARD -> VoiceState.THINKING
                VoiceEvent.SILENCE_LIMIT -> VoiceState.PAUSED
                else -> state
            }
            VoiceState.THINKING -> when (event) {
                VoiceEvent.REPLY_STARTED -> VoiceState.SPEAKING
                VoiceEvent.REPLY_FINISHED, VoiceEvent.INTERRUPT -> VoiceState.LISTENING
                else -> state
            }
            VoiceState.SPEAKING -> when (event) {
                VoiceEvent.REPLY_FINISHED, VoiceEvent.INTERRUPT -> VoiceState.LISTENING
                else -> state
            }
            VoiceState.PAUSED -> if (event == VoiceEvent.RESUME) VoiceState.LISTENING else state
            VoiceState.ENDED -> state
        }
    }
}

/**
 * Decides whether the Boss started talking while ULTRON is speaking. The first frames
 * measure how much of ULTRON's own voice leaks into the microphone, and only a clearly
 * louder, sustained sound counts.
 */
class BargeInDetector(sensitivity: Int) {
    private val factor = listOf(3.5, 2.5, 1.8)[sensitivity.coerceIn(0, 2)]
    private val floor = listOf(2600.0, 1800.0, 1200.0)[sensitivity.coerceIn(0, 2)]
    private var frames = 0
    private var baseline = 0.0
    private var loud = 0

    /** [rms] of one roughly 30 ms frame. True once the interruption is certain. */
    fun feed(rms: Double): Boolean {
        frames++
        if (frames <= CALIBRATION) {
            baseline = maxOf(baseline, rms)
            return false
        }
        loud = if (rms > maxOf(floor, baseline * factor)) loud + 1 else 0
        return loud >= SUSTAINED
    }

    companion object {
        const val CALIBRATION = 20
        const val SUSTAINED = 9
    }
}
