package com.example.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Frosted pill with a glass bead; lights up ice-blue to violet when on. */
@Composable
fun GlassSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    val x by animateDpAsState(if (checked) 23.dp else 3.dp, label = "bead")
    val left by animateColorAsState(if (checked) Color(0xCC4F7BE8) else Color(0x1FFFFFFF), label = "left")
    val right by animateColorAsState(if (checked) Color(0xCC9B8CFF) else Color(0x0DFFFFFF), label = "right")
    Box(
        modifier.alpha(if (enabled) 1f else .45f).size(52.dp, 32.dp).clip(CircleShape)
            .background(Brush.horizontalGradient(listOf(left, right)))
            .border(1.dp, Brush.verticalGradient(listOf(Color(0x80FFFFFF), Color(0x1AFFFFFF))), CircleShape)
            .toggleable(checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    ) {
        Box(
            Modifier.offset(x = x, y = 3.dp).size(26.dp).clip(CircleShape)
                .background(Brush.linearGradient(listOf(Color(0xFFFFFFFF), Color(0xD9DCE6FF), Color(0x99B9C6FF))))
                .border(1.dp, Color(0x99FFFFFF), CircleShape)
        )
    }
}
