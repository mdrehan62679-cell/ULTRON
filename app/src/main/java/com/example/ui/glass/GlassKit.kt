package com.example.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

val Ink = Color(0xFFF4F3FA)
val InkSoft = Color(0xFFA9A6BC)
val Lavender = Color(0xFFBDB4FF)
val Ice = Color(0xFF9CCBFF)
val Online = Color(0xFF2EE66B)

val PanelShape = RoundedCornerShape(24.dp)

/** Frosted glass without a blur pass: a light-to-clear fill and a thin lit edge (cheap on battery). */
fun Modifier.glass(shape: Shape = PanelShape, strong: Boolean = false): Modifier = this
    .clip(shape)
    .background(
        if (strong) Brush.linearGradient(listOf(Color(0xF2262438), Color(0xF2141322), Color(0xF21B1A30)))
        else Brush.linearGradient(listOf(Color(0x26FFFFFF), Color(0x0DFFFFFF), Color(0x1F9C8CFF)))
    )
    .border(1.dp, Brush.linearGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF), Color(0x738FB0FF))), shape)

/** A dark round button with a glowing blue rim, like the microphone in the design. */
fun Modifier.neonRing(): Modifier = this
    .drawBehind {
        val r = size.minDimension / 2
        drawCircle(
            Brush.radialGradient(
                0f to Color.Transparent, .58f to Color.Transparent, .68f to Color(0xB35F8CFF), 1f to Color.Transparent,
                center = center, radius = r * 1.45f
            ), r * 1.45f
        )
        drawCircle(Color(0xE6070A1C), r)
        drawCircle(
            Brush.linearGradient(listOf(Color(0xFF8A78FF), Color(0xFF6F9BFF), Color(0xFFBFE2FF)), Offset(0f, 0f), Offset(size.width, size.height)),
            r - 1.dp.toPx(), style = Stroke(1.8.dp.toPx())
        )
    }

@Composable
fun GlassIcon(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    size: Dp = 48.dp,
    tint: Color = Ink,
    ringed: Boolean = false,
    onClick: () -> Unit
) {
    Box(
        modifier.size(size).then(if (ringed) Modifier.glass(CircleShape) else Modifier.clip(CircleShape))
            .clickable(onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(size * .48f))
    }
}

/** The "Ask anything..." bar. The round button sends when there is text, otherwise starts voice. */
@Composable
fun AskBar(text: String, placeholder: String, onText: (String) -> Unit, onSend: () -> Unit, onMic: () -> Unit, canSend: Boolean = text.isNotBlank(), onSparkle: () -> Unit = {}) {
    Row(
        Modifier.fillMaxWidth().glass(RoundedCornerShape(32.dp)).padding(start = 8.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        GlassIcon(Icons.Filled.AutoAwesome, "Attach", size = 40.dp, tint = Lavender, onClick = onSparkle)
        BasicTextField(
            value = text,
            onValueChange = onText,
            modifier = Modifier.weight(1f).padding(horizontal = 6.dp, vertical = 10.dp).testTag("home_input"),
            maxLines = 4,
            textStyle = TextStyle(color = Ink, fontSize = 16.sp),
            cursorBrush = SolidColor(Lavender),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = KeyboardActions(onSend = { onSend() }),
            decorationBox = { field ->
                if (text.isEmpty()) Text(placeholder, color = InkSoft, fontSize = 16.sp)
                field()
            }
        )
        GlassIcon(
            if (!canSend) Icons.Outlined.Mic else Icons.AutoMirrored.Filled.Send,
            if (!canSend) "Talk to ULTRON" else "Send",
            Modifier.testTag("home_talk_button").neonRing(), size = 52.dp,
            onClick = { if (!canSend) onMic() else onSend() }
        )
    }
}
