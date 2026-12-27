package com.example.agent

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.example.v6.CoreState

object Holo {
    val Cyan = Color(0xFFBDB4FF)
    val Ice = Color(0xFFBDB4FF)
    val Blue = Color(0xFF9CCBFF)
    val Violet = Color(0xFF7B6BD6)
    val Pink = Color(0xFFFF4FA3)
    val Void = Color(0xFF07060D)
}

/** The floating assistant's core; [energy] 0..1 is the live audio level. */
@Composable
fun HologramOrb(modifier: Modifier, energy: Float = 0f, thinking: Boolean = false, listening: Boolean = false) {
    val state = when {
        thinking -> CoreState.THINKING
        listening || energy > 0.05f -> CoreState.LISTENING
        else -> CoreState.IDLE
    }
    com.example.v6.mask.VoiceMask(state, energy, modifier)
}
