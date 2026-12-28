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
        else Brush.linearGradient(listOf(Color(0x24FFFFFF), Color(0x0DFFFFFF), Color(0x14B9B0FF)))
    )
    .border(1.dp, Brush.linearGradient(listOf(Color(0x59FFFFFF), Color(0x14FFFFFF), Color(0x40AFC4FF))), shape)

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
            Modifier.testTag("home_talk_button"), size = 52.dp, ringed = true,
            onClick = { if (!canSend) onMic() else onSend() }
        )
    }
}
