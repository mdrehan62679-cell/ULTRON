package com.example.agent

import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One block of a document: a heading with paragraphs and/or bullet points. */
data class DocSection(
    val heading: String,
    val paragraphs: List<String> = emptyList(),
    val bullets: List<String> = emptyList()
)

data class DocSpec(
    val title: String,
    val subtitle: String = "",
    val sections: List<DocSection>
)

private fun cleanText(s: String): String =
    s.filter { it == '\n' || it == '\t' || it.code >= 0x20 }.trim()

/**
 * Writes a real Word (.docx) file: title, subtitle, headings, paragraphs and bullet points.
 * Pure Kotlin/JVM (zip + XML), no libraries.
 */
object DocxBuilder {

    private const val HDR = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"
    private const val W_NS = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""

    private fun esc(s: String) = cleanText(s)
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

    private fun run(text: String) =
        "<w:r><w:t xml:space=\"preserve\">${esc(text)}</w:t></w:r>"

    private fun para(text: String, style: String? = null, bullet: Boolean = false, center: Boolean = false): String {
        val ppr = StringBuilder("<w:pPr>")
        if (style != null) ppr.append("<w:pStyle w:val=\"$style\"/>")
        if (bullet) ppr.append("<w:ind w:left=\"540\" w:hanging=\"270\"/>")
        if (center) ppr.append("<w:jc w:val=\"center\"/>")
        ppr.append("</w:pPr>")
        val body = if (bullet) run("•  $text") else run(text)
        return "<w:p>$ppr$body</w:p>"
    }

    fun build(spec: DocSpec): ByteArray {
        val body = StringBuilder()
        body.append(para(spec.title, "Title"))
        if (spec.subtitle.isNotBlank()) body.append(para(spec.subtitle, "Subtitle"))
        spec.sections.forEach { s ->
            if (s.heading.isNotBlank()) body.append(para(s.heading, "Heading1"))
            s.paragraphs.filter { it.isNotBlank() }.forEach { body.append(para(it)) }
            s.bullets.filter { it.isNotBlank() }.forEach { body.append(para(it, bullet = true)) }
        }
        val document = HDR + "<w:document $W_NS><w:body>$body" +
            "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/>" +
            "<w:pgMar w:top=\"1440\" w:right=\"1300\" w:bottom=\"1300\" w:left=\"1300\" w:header=\"720\" w:footer=\"720\" w:gutter=\"0\"/>" +
            "</w:sectPr></w:body></w:document>"

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            put(
                "[Content_Types].xml",
                HDR + "<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
                    "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
                    "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
                    "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
                    "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/>" +
                    "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
                    "</Types>"
            )
            put(
                "_rels/.rels",
                HDR + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/>" +
                    "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
                    "</Relationships>"
            )
            put(
                "docProps/core.xml",
                HDR + "<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
                    "xmlns:dc=\"http://purl.org/dc/elements/1.1/\"><dc:title>${esc(spec.title)}</dc:title><dc:creator>ULTRON</dc:creator></cp:coreProperties>"
            )
            put(
                "word/_rels/document.xml.rels",
                HDR + "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>" +
                    "</Relationships>"
            )
            put("word/styles.xml", styles())
            put("word/document.xml", document)
        }
        return out.toByteArray()
    }

    private fun styles(): String =
        HDR + "<w:styles $W_NS>" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Mangal\" w:eastAsia=\"Calibri\"/>" +
            "<w:sz w:val=\"23\"/><w:szCs w:val=\"23\"/></w:rPr></w:rPrDefault>" +
            "<w:pPrDefault><w:pPr><w:spacing w:after=\"140\" w:line=\"300\" w:lineRule=\"auto\"/></w:pPr></w:pPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:name w:val=\"Title\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/>" +
            "<w:pPr><w:spacing w:after=\"80\"/></w:pPr><w:rPr><w:b/><w:color w:val=\"0B3D6B\"/><w:sz w:val=\"52\"/><w:szCs w:val=\"52\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Subtitle\"><w:name w:val=\"Subtitle\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/>" +
            "<w:pPr><w:spacing w:after=\"280\"/></w:pPr><w:rPr><w:i/><w:color w:val=\"5A6B7B\"/><w:sz w:val=\"28\"/><w:szCs w:val=\"28\"/></w:rPr></w:style>" +
            "<w:style w:type=\"paragraph\" w:styleId=\"Heading1\"><w:name w:val=\"heading 1\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/>" +
            "<w:pPr><w:keepNext/><w:spacing w:before=\"280\" w:after=\"100\"/><w:outlineLvl w:val=\"0\"/></w:pPr>" +
            "<w:rPr><w:b/><w:color w:val=\"1565C0\"/><w:sz w:val=\"32\"/><w:szCs w:val=\"32\"/></w:rPr></w:style>" +
            "</w:styles>"
}

/**
 * Writes a real PDF using Android's built-in PdfDocument. A4 pages, automatic line wrapping
 * and page breaks, page numbers. Works with Hindi (Devanagari) text too.
 */
object PdfBuilder {

    private const val PAGE_W = 595
    private const val PAGE_H = 842
    private const val MARGIN = 48f
    private const val FOOTER_SPACE = 36f

    private class Block(val text: String, val paint: TextPaint, val indent: Float, val spaceBefore: Float, val spaceAfter: Float)

    private fun paint(size: Float, bold: Boolean, color: Int, italic: Boolean = false) = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = size
        this.color = color
        typeface = Typeface.create(
            Typeface.SANS_SERIF,
            when {
                bold && italic -> Typeface.BOLD_ITALIC
                bold -> Typeface.BOLD
                italic -> Typeface.ITALIC
                else -> Typeface.NORMAL
            }
        )
    }

    fun build(spec: DocSpec): ByteArray {
        val titleP = paint(26f, true, Color.rgb(11, 61, 107))
        val subP = paint(14f, false, Color.rgb(90, 107, 123), italic = true)
        val headP = paint(17f, true, Color.rgb(21, 101, 192))
        val bodyP = paint(11.5f, false, Color.rgb(30, 30, 30))

        val blocks = mutableListOf<Block>()
        blocks += Block(cleanText(spec.title), titleP, 0f, 0f, 6f)
        if (spec.subtitle.isNotBlank()) blocks += Block(cleanText(spec.subtitle), subP, 0f, 0f, 16f)
        spec.sections.forEach { s ->
            if (s.heading.isNotBlank()) blocks += Block(cleanText(s.heading), headP, 0f, 14f, 6f)
            s.paragraphs.filter { it.isNotBlank() }.forEach { blocks += Block(cleanText(it), bodyP, 0f, 0f, 8f) }
            s.bullets.filter { it.isNotBlank() }.forEach { blocks += Block("•  " + cleanText(it), bodyP, 12f, 0f, 4f) }
        }

        val pdf = PdfDocument()
        var pageNo = 0
        var page: PdfDocument.Page? = null
        var canvas: Canvas? = null
        var y = MARGIN
        val footerP = paint(9f, false, Color.GRAY)

        fun newPage() {
            page?.let { finishPage(pdf, it, canvas!!, pageNo, footerP) }
            pageNo++
            page = pdf.startPage(PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNo).create())
            canvas = page!!.canvas
            y = MARGIN
        }
        newPage()

        val limit = PAGE_H - MARGIN - FOOTER_SPACE
        for (b in blocks) {
            val width = (PAGE_W - 2 * MARGIN - b.indent).toInt()
            val layout = StaticLayout.Builder.obtain(b.text, 0, b.text.length, b.paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(3f, 1f)
                .setIncludePad(false)
                .build()
            if (y > MARGIN) y += b.spaceBefore
            for (i in 0 until layout.lineCount) {
                val top = layout.getLineTop(i)
                val lineH = layout.getLineBottom(i) - top
                if (y + lineH > limit) newPage()
                val baseline = y + (layout.getLineBaseline(i) - top)
                val lineText = b.text.substring(layout.getLineStart(i), layout.getLineEnd(i)).trimEnd('\n', ' ')
                canvas!!.drawText(lineText, MARGIN + b.indent, baseline, b.paint)
                y += lineH
            }
            y += b.spaceAfter
        }
        page?.let { finishPage(pdf, it, canvas!!, pageNo, footerP) }

        val out = ByteArrayOutputStream()
        pdf.writeTo(out)
        pdf.close()
        return out.toByteArray()
    }

    /** One photo per A4 page, scaled to fit with a small margin (document-scan style). */
    fun fromImages(images: List<File>): ByteArray {
        val pdf = PdfDocument()
        var pages = 0
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        for (f in images) {
            val bmp = runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(f.absolutePath, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 2000) sample *= 2
                BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull() ?: continue
            pages++
            val landscape = bmp.width > bmp.height * 1.2f
            val w = if (landscape) PAGE_H else PAGE_W
            val h = if (landscape) PAGE_W else PAGE_H
            val page = pdf.startPage(PdfDocument.PageInfo.Builder(w, h, pages).create())
            page.canvas.drawColor(Color.WHITE)
            val box = 24f
            val scale = minOf((w - 2 * box) / bmp.width, (h - 2 * box) / bmp.height)
            val dw = bmp.width * scale
            val dh = bmp.height * scale
            val left = (w - dw) / 2
            val top = (h - dh) / 2
            page.canvas.drawBitmap(bmp, null, Rect(left.toInt(), top.toInt(), (left + dw).toInt(), (top + dh).toInt()), paint)
            pdf.finishPage(page)
            bmp.recycle()
        }
        val out = ByteArrayOutputStream()
        if (pages == 0) { pdf.close(); return ByteArray(0) }
        pdf.writeTo(out)
        pdf.close()
        return out.toByteArray()
    }

    private fun finishPage(pdf: PdfDocument, page: PdfDocument.Page, canvas: Canvas, no: Int, footer: TextPaint) {
        val label = "ULTRON  •  $no"
        canvas.drawText(label, PAGE_W - MARGIN - footer.measureText(label), PAGE_H - 28f, footer)
        pdf.finishPage(page)
    }
}
