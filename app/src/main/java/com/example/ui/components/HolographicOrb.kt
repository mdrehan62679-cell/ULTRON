package com.example.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.CorePhase
import com.example.v6.CoreState
import com.example.v6.HoloCore

/** The home screen's core. Tap to talk. */
@Composable
fun HolographicVoiceOrb(
    phase: CorePhase,
    rmsLevel: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 176.dp
) {
    val state = when (phase) {
        CorePhase.IDLE -> CoreState.IDLE
        CorePhase.LISTENING -> CoreState.LISTENING
        CorePhase.THINKING -> CoreState.THINKING
        CorePhase.SPEAKING -> CoreState.SPEAKING
    }
    val interactionSource = remember { MutableInteractionSource() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag("ultron_voice_orb")
            .semantics { contentDescription = "ULTRON Voice Core: ${state.name}" }
            .clickable(interactionSource = interactionSource, indication = null, onClick = onTap)
    ) {
        HoloCore(state, if (phase == CorePhase.SPEAKING) 0.5f else rmsLevel, Modifier.size(size))
    }
}
