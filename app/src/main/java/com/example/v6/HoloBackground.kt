package com.example.v6

import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path

/** Midnight-purple backdrop with soft violet and ice light. Static, so it costs nothing while idle. */
fun Modifier.holoBackground(): Modifier = drawWithCache {
    val w = size.width
    val h = size.height
    val violet = Brush.radialGradient(listOf(Color(0x387B5CD6), Color.Transparent), Offset(0f, h * .78f), w)
    val ice = Brush.radialGradient(listOf(Color(0x2A6FA8FF), Color.Transparent), Offset(w, h * .12f), w * .9f)
    val wave = Path().apply {
        moveTo(0f, h * .70f)
        cubicTo(w * .30f, h * .62f, w * .55f, h * .90f, w, h * .66f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    val sheen = Brush.linearGradient(
        listOf(Color(0x24C9BCFF), Color(0x08A9C8FF), Color.Transparent), Offset(0f, h * .66f), Offset(w * .4f, h)
    )
    val crest = Path().apply {
        moveTo(0f, h * .86f)
        cubicTo(w * .35f, h * .96f, w * .66f, h * .74f, w, h * .84f)
        lineTo(w, h)
        lineTo(0f, h)
        close()
    }
    val glow = Brush.linearGradient(listOf(Color(0x30E7B7A8), Color(0x147B5CD6), Color(0x2C9CB4FF)), Offset(0f, h), Offset(w, h * .8f))
    onDrawBehind {
        drawRect(Color(0xFF07060D))
        drawRect(violet)
        drawRect(ice)
        drawPath(wave, sheen)
        drawPath(crest, glow)
    }
}
