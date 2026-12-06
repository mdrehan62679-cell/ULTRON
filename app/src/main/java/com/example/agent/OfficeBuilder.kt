package com.example.agent

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One block of a document written in simple Markdown. */
sealed interface Block {
    data class Heading(val level: Int, val text: String) : Block
    data class Para(val text: String) : Block
    data class Bullet(val text: String, val numbered: Boolean = false) : Block
    data class Table(val rows: List<List<String>>) : Block
}

/** Pure-Kotlin Word (.docx) and Excel (.xlsx) writers + a tiny Markdown parser. No libraries needed. */
object OfficeBuilder {

    fun parseMarkdown(md: String): List<Block> {
        val out = mutableListOf<Block>()
        val table = mutableListOf<List<String>>()
        fun flushTable() { if (table.isNotEmpty()) { out += Block.Table(table.toList()); table.clear() } }
        for (raw in md.replace("\r", "").lines()) {
            val line = raw.trimEnd()
            if (line.trimStart().startsWith("|")) {
                val cells = line.trim().trim('|').split('|').map { it.trim() }
                if (cells.all { c -> c.isNotEmpty() && c.all { it == '-' || it == ':' } }) continue  // |---|---|
                table += cells; continue
            }
            flushTable()
            val t = line.trim()
            when {
                t.isEmpty() -> {}
                t.startsWith("#") -> {
                    val lvl = t.takeWhile { it == '#' }.length.coerceIn(1, 3)
                    out += Block.Heading(lvl, t.trimStart('#').trim())
                }
                Regex("^[-*•]\\s+.*").matches(t) -> out += Block.Bullet(t.drop(1).trim())
                Regex("^\\d+[.)]\\s+.*").matches(t) -> out += Block.Bullet(t.replace(Regex("^\\d+[.)]\\s+"), ""), numbered = true)
                else -> out += Block.Para(t)
            }
        }
        flushTable()
        return out
    }

    fun stripInline(s: String) = s.replace("**", "").replace("__", "").replace("`", "")

    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
        .filter { it.code >= 32 || it == '\t' || it == '\n' }

    private fun zip(files: List<Pair<String, String>>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            files.forEach { (n, c) -> z.putNextEntry(ZipEntry(n)); z.write(c.toByteArray(Charsets.UTF_8)); z.closeEntry() }
        }
        return bos.toByteArray()
    }

    // ------------------------------------------------------------------ DOCX

    private fun runs(text: String, bold: Boolean = false, size: Int? = null, color: String? = null): String {
        val parts = text.replace("__", "**").replace("`", "").split("**")
        return parts.mapIndexedNotNull { i, p ->
            if (p.isEmpty()) null else {
                val b = bold || i % 2 == 1
                val rpr = buildString {
                    if (b) append("<w:b/>")
                    if (color != null) append("<w:color w:val=\"$color\"/>")
                    if (size != null) append("<w:sz w:val=\"$size\"/>")
                }
                "<w:r>${if (rpr.isNotEmpty()) "<w:rPr>$rpr</w:rPr>" else ""}<w:t xml:space=\"preserve\">${esc(p)}</w:t></w:r>"
            }
        }.joinToString("")
    }

    fun buildDocx(title: String, blocks: List<Block>): ByteArray {
        val body = StringBuilder()
        body.append("<w:p><w:pPr><w:pStyle w:val=\"Title\"/></w:pPr>${runs(title)}</w:p>")
        var n = 0
        for (b in blocks) when (b) {
            is Block.Heading -> { n = 0; body.append("<w:p><w:pPr><w:pStyle w:val=\"Heading${b.level}\"/></w:pPr>${runs(b.text)}</w:p>") }
            is Block.Para -> { n = 0; body.append("<w:p><w:pPr><w:spacing w:after=\"140\" w:line=\"300\" w:lineRule=\"auto\"/></w:pPr>${runs(b.text)}</w:p>") }
            is Block.Bullet -> {
                val mark = if (b.numbered) "${++n}." else { n = 0; "•" }
                body.append("<w:p><w:pPr><w:spacing w:after=\"60\"/><w:ind w:left=\"720\" w:hanging=\"360\"/></w:pPr>" +
                    "<w:r><w:t xml:space=\"preserve\">$mark\t</w:t></w:r>${runs(b.text)}</w:p>")
            }
            is Block.Table -> {
                n = 0
                val cols = b.rows.maxOf { it.size }.coerceAtLeast(1)
                val w = 9000 / cols
                val border = listOf("top", "left", "bottom", "right", "insideH", "insideV")
                    .joinToString("") { "<w:$it w:val=\"single\" w:sz=\"4\" w:space=\"0\" w:color=\"9AA5B1\"/>" }
                body.append("<w:tbl><w:tblPr><w:tblW w:w=\"0\" w:type=\"auto\"/><w:tblBorders>$border</w:tblBorders>" +
                    "<w:tblCellMar><w:left w:w=\"100\" w:type=\"dxa\"/><w:right w:w=\"100\" w:type=\"dxa\"/></w:tblCellMar></w:tblPr><w:tblGrid>")
                repeat(cols) { body.append("<w:gridCol w:w=\"$w\"/>") }
                body.append("</w:tblGrid>")
                b.rows.forEachIndexed { r, row ->
                    body.append("<w:tr>")
                    for (c in 0 until cols) {
                        val cell = row.getOrElse(c) { "" }
                        val shade = if (r == 0) "<w:shd w:val=\"clear\" w:color=\"auto\" w:fill=\"1F3A5F\"/>" else ""
                        body.append("<w:tc><w:tcPr><w:tcW w:w=\"$w\" w:type=\"dxa\"/>$shade</w:tcPr><w:p>" +
                            runs(cell, bold = r == 0, color = if (r == 0) "FFFFFF" else null) + "</w:p></w:tc>")
                    }
                    body.append("</w:tr>")
                }
                body.append("</w:tbl><w:p/>")
            }
        }
        val ns = "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\""
        val document = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:document $ns><w:body>$body" +
            "<w:sectPr><w:pgSz w:w=\"11906\" w:h=\"16838\"/><w:pgMar w:top=\"1300\" w:right=\"1300\" w:bottom=\"1300\" w:left=\"1300\" w:header=\"700\" w:footer=\"700\" w:gutter=\"0\"/></w:sectPr></w:body></w:document>"
        fun style(id: String, name: String, size: Int, color: String, before: Int, after: Int, bold: Boolean = true) =
            "<w:style w:type=\"paragraph\" w:styleId=\"$id\"><w:name w:val=\"$name\"/><w:basedOn w:val=\"Normal\"/><w:next w:val=\"Normal\"/><w:qFormat/>" +
                "<w:pPr><w:keepNext/><w:spacing w:before=\"$before\" w:after=\"$after\"/></w:pPr><w:rPr>${if (bold) "<w:b/>" else ""}<w:color w:val=\"$color\"/><w:sz w:val=\"$size\"/></w:rPr></w:style>"
        val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><w:styles $ns>" +
            "<w:docDefaults><w:rPrDefault><w:rPr><w:rFonts w:ascii=\"Calibri\" w:hAnsi=\"Calibri\" w:cs=\"Calibri\" w:eastAsia=\"Calibri\"/><w:sz w:val=\"22\"/><w:szCs w:val=\"22\"/></w:rPr></w:rPrDefault></w:docDefaults>" +
            "<w:style w:type=\"paragraph\" w:default=\"1\" w:styleId=\"Normal\"><w:name w:val=\"Normal\"/><w:qFormat/></w:style>" +
            style("Title", "Title", 52, "1F3A5F", 0, 240) + style("Heading1", "heading 1", 34, "1F3A5F", 320, 120) +
            style("Heading2", "heading 2", 28, "2E6DA4", 240, 100) + style("Heading3", "heading 3", 24, "2E6DA4", 200, 80) + "</w:styles>"
        val ct = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/word/document.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml\"/>" +
            "<Override PartName=\"/word/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.wordprocessingml.styles+xml\"/></Types>"
        val rels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"word/document.xml\"/></Relationships>"
        val docRels = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>"
        return zip(listOf("[Content_Types].xml" to ct, "_rels/.rels" to rels, "word/document.xml" to document, "word/_rels/document.xml.rels" to docRels, "word/styles.xml" to styles))
    }

    // ------------------------------------------------------------------ XLSX

    data class Sheet(val name: String, val rows: List<List<String>>)

    private fun colName(i: Int): String { var n = i; val sb = StringBuilder(); do { sb.insert(0, ('A' + n % 26)); n = n / 26 - 1 } while (n >= 0); return sb.toString() }

    fun buildXlsx(sheets: List<Sheet>): ByteArray {
        val list = sheets.ifEmpty { listOf(Sheet("Sheet1", emptyList())) }
        val names = list.mapIndexed { i, s -> s.name.replace(Regex("[\\\\/?*\\[\\]:]"), "").take(30).ifBlank { "Sheet${i + 1}" } }
        val sheetXml = list.map { sh ->
            val cols = (sh.rows.maxOfOrNull { it.size } ?: 1).coerceAtLeast(1)
            val sb = StringBuilder("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
            sb.append("<sheetViews><sheetView workbookViewId=\"0\"><pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/></sheetView></sheetViews><cols>")
            for (c in 0 until cols) {
                val w = ((sh.rows.maxOfOrNull { it.getOrNull(c)?.length ?: 0 } ?: 8) + 3).coerceIn(10, 50)
                sb.append("<col min=\"${c + 1}\" max=\"${c + 1}\" width=\"$w\" customWidth=\"1\"/>")
            }
            sb.append("</cols><sheetData>")
            sh.rows.forEachIndexed { r, row ->
                sb.append("<row r=\"${r + 1}\">")
                row.forEachIndexed { c, v0 ->
                    val v = v0.trim(); val ref = colName(c) + (r + 1); val st = if (r == 0) " s=\"1\"" else ""
                    when {
                        v.startsWith("=") -> sb.append("<c r=\"$ref\"$st><f>${esc(v.drop(1))}</f></c>")
                        v.toDoubleOrNull() != null && !v.startsWith("0") || v == "0" -> sb.append("<c r=\"$ref\"$st><v>$v</v></c>")
                        else -> sb.append("<c r=\"$ref\" t=\"inlineStr\"$st><is><t xml:space=\"preserve\">${esc(v0)}</t></is></c>")
                    }
                }
                sb.append("</row>")
            }
            sb.append("</sheetData></worksheet>").toString()
        }
        val styles = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
            "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font><font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font></fonts>" +
            "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill><fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF1F3A5F\"/></patternFill></fill></fills>" +
            "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
            "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
            "<cellXfs count=\"2\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/><xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/></cellXfs></styleSheet>"
        val files = mutableListOf<Pair<String, String>>()
        files += "[Content_Types].xml" to ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/><Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>" +
            "<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>" +
            list.indices.joinToString("") { "<Override PartName=\"/xl/worksheets/sheet${it + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>" } + "</Types>")
        files += "_rels/.rels" to ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/></Relationships>")
        files += "xl/workbook.xml" to ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>" +
            names.mapIndexed { i, n -> "<sheet name=\"${esc(n)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>" }.joinToString("") + "</sheets></workbook>")
        files += "xl/_rels/workbook.xml.rels" to ("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
            list.indices.joinToString("") { "<Relationship Id=\"rId${it + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${it + 1}.xml\"/>" } +
            "<Relationship Id=\"rId${list.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/></Relationships>")
        files += "xl/styles.xml" to styles
        sheetXml.forEachIndexed { i, x -> files += "xl/worksheets/sheet${i + 1}.xml" to x }
        return zip(files)
    }
}
