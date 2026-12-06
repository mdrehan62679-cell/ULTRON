package com.example.agent

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** Draws a Markdown document (parsed by [OfficeBuilder]) into a real PDF using Android's built-in PdfDocument. */
object PdfBuilder {
    private const val W = 595
    private const val H = 842
    private const val M = 50f

    fun build(title: String, blocks: List<Block>): ByteArray {
        val doc = PdfDocument()
        var pageNo = 1
        var page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create())
        var c = page.canvas
        var y = M

        fun paint(size: Float, bold: Boolean = false, color: Int = Color.rgb(30, 30, 40)) = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = size; this.color = color; typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }

        fun newPage() {
            doc.finishPage(page); pageNo++
            page = doc.startPage(PdfDocument.PageInfo.Builder(W, H, pageNo).create()); c = page.canvas; y = M
        }

        fun wrap(text: String, p: Paint, width: Float): List<String> {
            val out = mutableListOf<String>()
            var line = ""
            for (word in text.split(' ')) {
                val t = if (line.isEmpty()) word else "$line $word"
                if (p.measureText(t) > width && line.isNotEmpty()) { out += line; line = word } else line = t
            }
            if (line.isNotEmpty()) out += line
            return out.ifEmpty { listOf("") }
        }

        fun text(s: String, p: Paint, indent: Float = 0f, gap: Float = 6f) {
            val lines = wrap(OfficeBuilder.stripInline(s), p, W - 2 * M - indent)
            val lh = p.textSize * 1.35f
            for (l in lines) {
                if (y + lh > H - M) newPage()
                c.drawText(l, M + indent, y + p.textSize, p); y += lh
            }
            y += gap
        }

        text(title, paint(26f, true, Color.rgb(31, 58, 95)), gap = 14f)
        for (b in blocks) when (b) {
            is Block.Heading -> { y += 6f; text(b.text, paint(when (b.level) { 1 -> 19f; 2 -> 15.5f; else -> 13.5f }, true, Color.rgb(31, 58, 95)), gap = 4f) }
            is Block.Para -> text(b.text, paint(11f))
            is Block.Bullet -> text((if (b.numbered) "- " else "• ") + b.text, paint(11f), indent = 14f, gap = 3f)
            is Block.Table -> {
                val cols = b.rows.maxOf { it.size }.coerceAtLeast(1)
                val cw = (W - 2 * M) / cols
                b.rows.forEachIndexed { r, row ->
                    val p = paint(10f, r == 0, if (r == 0) Color.WHITE else Color.rgb(30, 30, 40))
                    val cells = (0 until cols).map { wrap(OfficeBuilder.stripInline(row.getOrElse(it) { "" }), p, cw - 8) }
                    val lh = p.textSize * 1.35f
                    val rh = cells.maxOf { it.size } * lh + 8
                    if (y + rh > H - M) newPage()
                    val bg = Paint().apply { color = if (r == 0) Color.rgb(31, 58, 95) else if (r % 2 == 0) Color.rgb(238, 243, 249) else Color.WHITE }
                    c.drawRect(M, y, W - M, y + rh, bg)
                    cells.forEachIndexed { i, ls -> ls.forEachIndexed { k, l -> c.drawText(l, M + i * cw + 4, y + 4 + p.textSize + k * lh, p) } }
                    y += rh
                }
                y += 10f
            }
        }
        doc.finishPage(page)
        val bos = ByteArrayOutputStream()
        doc.writeTo(bos); doc.close()
        return bos.toByteArray()
    }
}
