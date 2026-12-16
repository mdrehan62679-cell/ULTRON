package com.example.v6

import androidx.compose.foundation.background
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

/** Layered holographic backdrop for every screen. Drawn once per frame change, never animated. */
fun Modifier.holoBackground(): Modifier = background(Color(0xFF06080D)).drawBehind {
    drawCircle(
        Brush.radialGradient(listOf(Color(0x3322E3FF), Color.Transparent), Offset(size.width * 0.85f, 0f), size.width),
        size.width, Offset(size.width * 0.85f, 0f)
    )
    drawCircle(
        Brush.radialGradient(listOf(Color(0x267A5CFF), Color.Transparent), Offset(0f, size.height * 0.8f), size.width),
        size.width, Offset(0f, size.height * 0.8f)
    )
    val step = 36.dp.toPx()
    var x = 0f
    while (x < size.width) {
        drawLine(Color(0x0C4DB8FF), Offset(x, 0f), Offset(x, size.height), 1f)
        x += step
    }
    var y = 0f
    while (y < size.height) {
        drawLine(Color(0x0C4DB8FF), Offset(0f, y), Offset(size.width, y), 1f)
        y += step
    }
}
