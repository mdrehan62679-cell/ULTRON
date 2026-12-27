package com.example.v6.mask

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.example.data.voice.offline.VoiceBus
import com.example.v6.CoreState
import kotlinx.coroutines.delay

/**
 * The hologram wired to the real voice: it speaks only while audio is really playing, forms the
 * globe while the answer is being prepared, and returns to the mask before resting.
 */
@Composable
fun VoiceMask(state: CoreState, micLevel: Float, modifier: Modifier) {
    val speaking by VoiceBus.speaking.collectAsState()
    val alert by VoiceBus.alert.collectAsState()
    val playback by VoiceBus.level.collectAsState()
    val target = when {
        speaking -> if (alert) MaskState.ALERT else MaskState.SPEAKING
        state == CoreState.LISTENING -> MaskState.LISTENING
        state == CoreState.THINKING || state == CoreState.SPEAKING -> MaskState.THINKING
        state == CoreState.ERROR -> MaskState.ERROR
        else -> MaskState.IDLE
    }
    var shown by remember { mutableStateOf(target) }
    LaunchedEffect(target) {
        // Response complete: show the open cloud again for a moment, then settle into the idle core.
        if (target == MaskState.IDLE && shown != MaskState.IDLE) {
            shown = MaskState.LISTENING
            delay(1800)
        }
        shown = target
    }
    com.example.v6.neural.NeuralCore(shown, if (speaking) playback else micLevel, modifier)
}
