package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import com.example.power.rememberEcoVisuals
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.CorePhase
import com.example.ui.theme.ArcBlue
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloCyanGlow
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.SignalViolet
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * JARVIS-inspired glowing blue holographic circular animated waveform orb.
 * Responds dynamically to voice listening RMS amplitude, AI thinking state, and ElevenLabs playback.
 */
@Composable
fun HolographicVoiceOrb(
    phase: CorePhase,
    rmsLevel: Float,
    onTap: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 176.dp
) {
    val transition = rememberInfiniteTransition(label = "ultron_orb")
    val eco = rememberEcoVisuals()
    val outerAngle by if (eco) remember { mutableFloatStateOf(20f) } else transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (phase) {
                    CorePhase.THINKING -> 2600
                    CorePhase.SPEAKING -> 4200
                    CorePhase.LISTENING -> 5200
                    CorePhase.IDLE -> 11000
                },
                easing = LinearEasing
            )
        ),
        label = "outer_angle"
    )
    val innerAngle by if (eco) remember { mutableFloatStateOf(200f) } else transition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 7500, easing = LinearEasing)
        ),
        label = "inner_angle"
    )
    val pulse by if (eco) remember { mutableFloatStateOf(0.5f) } else transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val primaryColor = when (phase) {
        CorePhase.IDLE -> HoloCyan
        CorePhase.LISTENING -> SignalEmerald
        CorePhase.THINKING -> SignalViolet
        CorePhase.SPEAKING -> HoloCyanGlow
    }
    val secondaryColor = when (phase) {
        CorePhase.IDLE -> ArcBlue
        CorePhase.LISTENING -> HoloCyan
        CorePhase.THINKING -> ArcBlue
        CorePhase.SPEAKING -> ArcBlue
    }

    val statusLabel = when (phase) {
        CorePhase.IDLE -> "TAP TO SPEAK"
        CorePhase.LISTENING -> "LISTENING"
        CorePhase.THINKING -> "THINKING"
        CorePhase.SPEAKING -> "SPEAKING"
    }

    val interactionSource = remember { MutableInteractionSource() }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .testTag("ultron_voice_orb")
            .semantics { contentDescription = "ULTRON Voice Core: $statusLabel" }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, radius = size / 2f, color = primaryColor),
                role = Role.Button,
                onClick = onTap
            )
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val maxRadius = this.size.minDimension / 2f

            // Ambient holographic radial bloom
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.26f + pulse * 0.12f),
                        secondaryColor.copy(alpha = 0.10f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxRadius
                ),
                radius = maxRadius,
                center = center
            )

            // Outer segmented HUD arc ring
            val outerR = maxRadius * 0.88f
            val outerTopLeft = Offset(center.x - outerR, center.y - outerR)
            val outerSize = Size(outerR * 2f, outerR * 2f)
            for (segment in 0 until 4) {
                drawArc(
                    color = primaryColor.copy(alpha = 0.55f),
                    startAngle = outerAngle + segment * 90f,
                    sweepAngle = 56f,
                    useCenter = false,
                    topLeft = outerTopLeft,
                    size = outerSize,
                    style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Counter-rotating inner telemetry ring
            val midR = maxRadius * 0.72f
            val midTopLeft = Offset(center.x - midR, center.y - midR)
            val midSize = Size(midR * 2f, midR * 2f)
            for (segment in 0 until 3) {
                drawArc(
                    color = secondaryColor.copy(alpha = 0.75f),
                    startAngle = innerAngle + segment * 120f,
                    sweepAngle = 78f,
                    useCenter = false,
                    topLeft = midTopLeft,
                    size = midSize,
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Dynamic circular acoustic waveform bars (36 radial vectors)
            val barCount = 36
            val baseInner = maxRadius * 0.50f
            val activeAmplitude = when (phase) {
                CorePhase.LISTENING -> 0.35f + rmsLevel * 0.65f
                CorePhase.SPEAKING -> 0.45f + pulse * 0.45f
                CorePhase.THINKING -> 0.25f + pulse * 0.35f
                CorePhase.IDLE -> 0.12f + pulse * 0.10f
            }

            for (i in 0 until barCount) {
                val theta = (i.toFloat() / barCount) * (2f * PI.toFloat())
                val harmonic = (sin(theta * 5f + outerAngle * 0.08f) * 0.5f + 0.5f)
                val barLen = maxRadius * (0.06f + activeAmplitude * 0.22f * harmonic)
                val start = Offset(
                    center.x + cos(theta) * baseInner,
                    center.y + sin(theta) * baseInner
                )
                val end = Offset(
                    center.x + cos(theta) * (baseInner + barLen),
                    center.y + sin(theta) * (baseInner + barLen)
                )
                drawLine(
                    color = if (i % 2 == 0) primaryColor else secondaryColor.copy(alpha = 0.85f),
                    start = start,
                    end = end,
                    strokeWidth = 2.2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            // Solid translucent core disc
            val coreR = maxRadius * 0.46f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.35f),
                        Color(0xFF07152B).copy(alpha = 0.94f)
                    ),
                    center = center,
                    radius = coreR
                ),
                radius = coreR,
                center = center
            )
            drawCircle(
                color = primaryColor.copy(alpha = 0.85f),
                radius = coreR,
                center = center,
                style = Stroke(width = 1.6.dp.toPx())
            )
        }

        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(
                imageVector = when (phase) {
                    CorePhase.IDLE -> Icons.Filled.Mic
                    CorePhase.LISTENING -> Icons.Filled.GraphicEq
                    CorePhase.THINKING -> Icons.Filled.Psychology
                    CorePhase.SPEAKING -> Icons.Filled.VolumeUp
                },
                contentDescription = null,
                tint = primaryColor,
                modifier = Modifier.size(30.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = statusLabel,
                style = MaterialTheme.typography.labelSmall,
                color = primaryColor
            )
        }
    }
}
