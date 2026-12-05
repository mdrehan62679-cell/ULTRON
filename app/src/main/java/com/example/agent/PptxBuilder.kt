package com.example.agent

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** One slide of content. */
data class SlideSpec(
    val title: String,
    val bullets: List<String> = emptyList(),
    val notes: String = ""
)

data class DeckSpec(
    val title: String,
    val subtitle: String = "",
    val slides: List<SlideSpec>,
    val style: String = "futuristic",
    /** Optional PNG/JPEG bytes shown on the cover slide. */
    val coverImage: ByteArray? = null,
    val coverImageIsPng: Boolean = true
)

private data class Palette(
    val bgTop: String, val bgBottom: String,
    val title: String, val body: String,
    val accent: String, val accent2: String,
    val card: String, val font: String
)

/**
 * Writes a real PowerPoint (.pptx) file with slide transitions and entrance
 * animations (title fades in, then each point flies in one after another).
 * Pure Kotlin/JVM, no Android dependencies.
 */
object PptxBuilder {

    private const val W = 12192000L
    private const val H = 6858000L
    private const val NS =
        "xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" " +
            "xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\" " +
            "xmlns:p=\"http://schemas.openxmlformats.org/presentationml/2006/main\""
    private const val HDR = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>\n"

    private fun palette(style: String): Palette = when (style.lowercase()) {
        "corporate", "professional", "clean" ->
            Palette("FFFFFF", "E8EEF7", "0B1F44", "2B3A55", "1565C0", "00A3E0", "F2F6FC", "Segoe UI")
        "vibrant", "creative", "colorful" ->
            Palette("1A0533", "3B0A57", "FFFFFF", "F1E6FF", "FF3CAC", "FFB800", "2A0B47", "Segoe UI")
        "nature", "green", "eco" ->
            Palette("0B2B1E", "123D2B", "FFFFFF", "DDF5E8", "3DDC84", "C6FF00", "16402E", "Segoe UI")
        "minimal", "light" ->
            Palette("FAFAFA", "F0F0F0", "111111", "333333", "FF5A1F", "111111", "FFFFFF", "Segoe UI")
        else -> // futuristic / jarvis / dark
            Palette("020B18", "06223F", "FFFFFF", "CFE8FF", "00E5FF", "FF3B3B", "0A2A4A", "Segoe UI")
    }

    fun build(deck: DeckSpec): ByteArray {
        val pal = palette(deck.style)
        val allSlides = mutableListOf<String>()
        val slideRels = mutableListOf<String>()
        val transitions = listOf("fade", "push", "wipe", "split", "cover")

        // Cover
        allSlides += coverSlide(deck, pal)
        slideRels += slideRel(deck.coverImage != null, deck.coverImageIsPng)
        // Content
        deck.slides.forEachIndexed { i, s ->
            allSlides += contentSlide(s, i + 2, pal, transitions[(i + 1) % transitions.size])
            slideRels += slideRel(false, true)
        }
        // Closing
        allSlides += closingSlide(pal)
        slideRels += slideRel(false, true)

        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            fun put(name: String, text: String) {
                z.putNextEntry(ZipEntry(name)); z.write(text.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
            put("[Content_Types].xml", contentTypes(allSlides.size))
            put("_rels/.rels", rootRels())
            put("docProps/core.xml", core(deck.title))
            put("docProps/app.xml", app(allSlides.size))
            put("ppt/presentation.xml", presentation(allSlides.size))
            put("ppt/_rels/presentation.xml.rels", presentationRels(allSlides.size))
            put("ppt/presProps.xml", "$HDR<p:presentationPr $NS/>")
            put(
                "ppt/viewProps.xml",
                "$HDR<p:viewPr $NS><p:normalViewPr><p:restoredLeft sz=\"15620\"/><p:restoredTop sz=\"94660\"/></p:normalViewPr><p:gridSpacing cx=\"76200\" cy=\"76200\"/></p:viewPr>"
            )
            put(
                "ppt/tableStyles.xml",
                "$HDR<a:tblStyleLst xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" def=\"{5C22544A-7EE6-4342-B048-85BDC9FD1C3A}\"/>"
            )
            put("ppt/theme/theme1.xml", theme(pal))
            put("ppt/slideMasters/slideMaster1.xml", master())
            put(
                "ppt/slideMasters/_rels/slideMaster1.xml.rels",
                rels(
                    "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>" +
                        "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/theme\" Target=\"../theme/theme1.xml\"/>"
                )
            )
            put("ppt/slideLayouts/slideLayout1.xml", layout())
            put(
                "ppt/slideLayouts/_rels/slideLayout1.xml.rels",
                rels("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideMaster\" Target=\"../slideMasters/slideMaster1.xml\"/>")
            )
            allSlides.forEachIndexed { i, xml ->
                put("ppt/slides/slide${i + 1}.xml", xml)
                put("ppt/slides/_rels/slide${i + 1}.xml.rels", slideRels[i])
            }
            deck.coverImage?.let {
                val ext = if (deck.coverImageIsPng) "png" else "jpeg"
                z.putNextEntry(ZipEntry("ppt/media/cover.$ext")); z.write(it); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    // ---------- slides ----------

    private class ShapeIds { var next = 2; fun take() = next++ }

    private fun coverSlide(deck: DeckSpec, pal: Palette): String {
        val ids = ShapeIds()
        val shapes = StringBuilder()
        val anim = mutableListOf<Pair<Int, String>>()
        val hasImg = deck.coverImage != null
        val textW = if (hasImg) 5800000L else 10200000L

        // glowing accent bars
        shapes.append(rect(ids.take(), 0, 0, W, 90000, pal.accent))
        val ring = ids.take()
        shapes.append(ellipse(ring, W - 3400000, -1300000, 4200000, 4200000, pal.accent, 18))
        anim += ring to "zoom"
        if (hasImg) {
            val pic = ids.take()
            shapes.append(picture(pic, 7000000, 1250000, 4600000, 4600000))
            anim += pic to "fade"
        }
        val bar = ids.take()
        shapes.append(rect(bar, 900000, 2350000, 1400000, 70000, pal.accent))
        anim += bar to "wipe"
        val t = ids.take()
        shapes.append(textBox(t, 900000, 2550000, textW, 1700000, deck.title, 5000, pal.title, true, pal.font))
        anim += t to "fly"
        if (deck.subtitle.isNotBlank()) {
            val st = ids.take()
            shapes.append(textBox(st, 900000, 4300000, textW, 900000, deck.subtitle, 2200, pal.accent, false, pal.font))
            anim += st to "fade"
        }
        val tag = ids.take()
        shapes.append(textBox(tag, 900000, H - 700000, 6000000, 400000, "Created by ULTRON AI", 1200, pal.body, false, pal.font))
        return slide(pal, shapes.toString(), "<p:transition spd=\"slow\"><p:fade/></p:transition>", timing(anim))
    }

    private fun contentSlide(s: SlideSpec, number: Int, pal: Palette, transition: String): String {
        val ids = ShapeIds()
        val shapes = StringBuilder()
        val anim = mutableListOf<Pair<Int, String>>()

        shapes.append(rect(ids.take(), 0, 0, 160000, H, pal.accent))
        shapes.append(ellipse(ids.take(), W - 2200000, H - 2200000, 3200000, 3200000, pal.accent2, 10))
        val title = ids.take()
        shapes.append(textBox(title, 700000, 450000, W - 1400000, 1000000, s.title, 3600, pal.title, true, pal.font))
        anim += title to "fade"
        val underline = ids.take()
        shapes.append(rect(underline, 700000, 1450000, 1100000, 55000, pal.accent))
        anim += underline to "wipe"

        val bullets = s.bullets.take(6)
        val top = 1800000L
        val avail = H - top - 600000
        val rowH = if (bullets.isEmpty()) 0 else minOf(860000L, avail / bullets.size)
        val size = when {
            bullets.size <= 3 -> 2200
            bullets.size <= 5 -> 1900
            else -> 1700
        }
        bullets.forEachIndexed { i, b ->
            val y = top + i * rowH
            val card = ids.take()
            shapes.append(roundCard(card, 700000, y, W - 1700000, rowH - 110000, pal.card, pal.accent))
            val txt = ids.take()
            shapes.append(
                textBox(
                    txt, 950000, y + 40000, W - 2200000, rowH - 190000,
                    "▸  " + b, size, pal.body, false, pal.font, anchor = "ctr"
                )
            )
            anim += card to "fly"
            anim += txt to "fadeWith"
        }
        shapes.append(
            textBox(ids.take(), W - 1300000, H - 550000, 900000, 350000, number.toString(), 1200, pal.accent, true, pal.font, align = "r")
        )
        val trans = when (transition) {
            "push" -> "<p:transition spd=\"med\"><p:push dir=\"u\"/></p:transition>"
            "wipe" -> "<p:transition spd=\"med\"><p:wipe dir=\"r\"/></p:transition>"
            "split" -> "<p:transition spd=\"med\"><p:split orient=\"vert\" dir=\"out\"/></p:transition>"
            "cover" -> "<p:transition spd=\"med\"><p:cover dir=\"l\"/></p:transition>"
            else -> "<p:transition spd=\"med\"><p:fade/></p:transition>"
        }
        return slide(pal, shapes.toString(), trans, timing(anim), s.notes)
    }

    private fun closingSlide(pal: Palette): String {
        val ids = ShapeIds()
        val shapes = StringBuilder()
        val anim = mutableListOf<Pair<Int, String>>()
        val ring = ids.take()
        shapes.append(ellipse(ring, W / 2 - 2700000, H / 2 - 2700000, 5400000, 5400000, pal.accent, 22))
        anim += ring to "zoom"
        val t = ids.take()
        shapes.append(textBox(t, 1000000, H / 2 - 700000, W - 2000000, 1000000, "Thank You", 6000, pal.title, true, pal.font, align = "ctr", anchor = "ctr"))
        anim += t to "fly"
        val q = ids.take()
        shapes.append(textBox(q, 1000000, H / 2 + 400000, W - 2000000, 600000, "Questions?", 2400, pal.accent, false, pal.font, align = "ctr"))
        anim += q to "fade"
        return slide(pal, shapes.toString(), "<p:transition spd=\"slow\"><p:fade/></p:transition>", timing(anim))
    }

    private fun slide(pal: Palette, shapes: String, transition: String, timing: String, notes: String = ""): String =
        "$HDR<p:sld $NS><p:cSld><p:bg><p:bgPr><a:gradFill rotWithShape=\"1\"><a:gsLst>" +
            "<a:gs pos=\"0\"><a:srgbClr val=\"${pal.bgTop}\"/></a:gs><a:gs pos=\"100000\"><a:srgbClr val=\"${pal.bgBottom}\"/></a:gs>" +
            "</a:gsLst><a:lin ang=\"5400000\" scaled=\"0\"/></a:gradFill><a:effectLst/></p:bgPr></p:bg>" +
            "<p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr>" +
            shapes + "</p:spTree></p:cSld><p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr>" + transition + timing + "</p:sld>"

    // ---------- shapes ----------

    private fun xfrm(x: Long, y: Long, w: Long, h: Long) =
        "<a:xfrm><a:off x=\"$x\" y=\"$y\"/><a:ext cx=\"$w\" cy=\"$h\"/></a:xfrm>"

    private fun rect(id: Int, x: Long, y: Long, w: Long, h: Long, color: String) =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Bar $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>${xfrm(x, y, w, h)}" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill><a:ln><a:noFill/></a:ln></p:spPr></p:sp>"

    private fun ellipse(id: Int, x: Long, y: Long, w: Long, h: Long, color: String, alphaPct: Int) =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Glow $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>${xfrm(x, y, w, h)}" +
            "<a:prstGeom prst=\"ellipse\"><a:avLst/></a:prstGeom><a:noFill/>" +
            "<a:ln w=\"38100\"><a:solidFill><a:srgbClr val=\"$color\"><a:alpha val=\"${alphaPct * 1000 + 30000}\"/></a:srgbClr></a:solidFill></a:ln></p:spPr></p:sp>"

    private fun roundCard(id: Int, x: Long, y: Long, w: Long, h: Long, fill: String, border: String) =
        "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Card $id\"/><p:cNvSpPr/><p:nvPr/></p:nvSpPr><p:spPr>${xfrm(x, y, w, h)}" +
            "<a:prstGeom prst=\"roundRect\"><a:avLst><a:gd name=\"adj\" fmla=\"val 18000\"/></a:avLst></a:prstGeom>" +
            "<a:solidFill><a:srgbClr val=\"$fill\"><a:alpha val=\"85000\"/></a:srgbClr></a:solidFill>" +
            "<a:ln w=\"12700\"><a:solidFill><a:srgbClr val=\"$border\"><a:alpha val=\"55000\"/></a:srgbClr></a:solidFill></a:ln></p:spPr></p:sp>"

    private fun picture(id: Int, x: Long, y: Long, w: Long, h: Long) =
        "<p:pic><p:nvPicPr><p:cNvPr id=\"$id\" name=\"Cover $id\"/><p:cNvPicPr><a:picLocks noChangeAspect=\"1\"/></p:cNvPicPr><p:nvPr/></p:nvPicPr>" +
            "<p:blipFill><a:blip r:embed=\"rId2\"/><a:stretch><a:fillRect/></a:stretch></p:blipFill>" +
            "<p:spPr>${xfrm(x, y, w, h)}<a:prstGeom prst=\"roundRect\"><a:avLst/></a:prstGeom></p:spPr></p:pic>"

    private fun textBox(
        id: Int, x: Long, y: Long, w: Long, h: Long, text: String, size: Int, color: String,
        bold: Boolean, font: String, align: String = "l", anchor: String = "t"
    ): String {
        val paras = text.split('\n').joinToString("") { line ->
            "<a:p><a:pPr algn=\"$align\"/><a:r><a:rPr lang=\"en-US\" sz=\"$size\" b=\"${if (bold) 1 else 0}\" dirty=\"0\">" +
                "<a:solidFill><a:srgbClr val=\"$color\"/></a:solidFill><a:latin typeface=\"$font\"/><a:cs typeface=\"$font\"/></a:rPr>" +
                "<a:t>${esc(line)}</a:t></a:r></a:p>"
        }
        return "<p:sp><p:nvSpPr><p:cNvPr id=\"$id\" name=\"Text $id\"/><p:cNvSpPr txBox=\"1\"/><p:nvPr/></p:nvSpPr><p:spPr>${xfrm(x, y, w, h)}" +
            "<a:prstGeom prst=\"rect\"><a:avLst/></a:prstGeom><a:noFill/></p:spPr>" +
            "<p:txBody><a:bodyPr wrap=\"square\" lIns=\"0\" tIns=\"0\" rIns=\"0\" bIns=\"0\" anchor=\"$anchor\"><a:normAutofit/></a:bodyPr><a:lstStyle/>$paras</p:txBody></p:sp>"
    }

    // ---------- animations ----------

    /**
     * Builds an auto-playing sequence: every effect starts after the previous one
     * ("fadeWith" plays together with the previous effect).
     */
    private fun timing(effects: List<Pair<Int, String>>): String {
        if (effects.isEmpty()) return ""
        var id = 4
        var clock = 0
        val groups = StringBuilder()
        val bld = StringBuilder()
        effects.forEach { (spid, kind) ->
            val with = kind == "fadeWith"
            val dur = when (kind) { "zoom" -> 700; "fly" -> 600; else -> 500 }
            val startAt = if (with) maxOf(0, clock - 500) else clock
            if (!with) clock += dur
            val outer = id++
            val effect = id++
            val (presetId, subtype, behaviours) = when (kind) {
                "fly" -> Triple(2, 4, set(spid, id++) + flyFromBottom(spid, id++, dur).also { id++ })
                "wipe" -> Triple(22, 8, set(spid, id++) + filterEffect(spid, id++, "wipe(left)", dur))
                "zoom" -> Triple(53, 16, set(spid, id++) + zoomIn(spid, id++, dur).also { id++ } + filterEffect(spid, id++, "fade", dur))
                else -> Triple(10, 0, set(spid, id++) + filterEffect(spid, id++, "fade", dur))
            }
            groups.append(
                "<p:par><p:cTn id=\"$outer\" fill=\"hold\"><p:stCondLst><p:cond delay=\"$startAt\"/></p:stCondLst><p:childTnLst>" +
                    "<p:par><p:cTn id=\"$effect\" presetID=\"$presetId\" presetClass=\"entr\" presetSubtype=\"$subtype\" fill=\"hold\" grpId=\"0\" nodeType=\"afterEffect\">" +
                    "<p:stCondLst><p:cond delay=\"0\"/></p:stCondLst><p:childTnLst>$behaviours</p:childTnLst></p:cTn></p:par>" +
                    "</p:childTnLst></p:cTn></p:par>"
            )
            bld.append("<p:bldP spid=\"$spid\" grpId=\"0\" animBg=\"1\"/>")
        }
        return "<p:timing><p:tnLst><p:par><p:cTn id=\"1\" dur=\"indefinite\" restart=\"never\" nodeType=\"tmRoot\"><p:childTnLst>" +
            "<p:seq concurrent=\"1\" nextAc=\"seek\"><p:cTn id=\"2\" dur=\"indefinite\" nodeType=\"mainSeq\"><p:childTnLst>" +
            "<p:par><p:cTn id=\"3\" fill=\"hold\"><p:stCondLst><p:cond delay=\"indefinite\"/><p:cond evt=\"onBegin\" delay=\"0\"><p:tn val=\"2\"/></p:cond></p:stCondLst><p:childTnLst>" +
            groups + "</p:childTnLst></p:cTn></p:par>" +
            "</p:childTnLst></p:cTn><p:prevCondLst><p:cond evt=\"onPrev\" delay=\"0\"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:prevCondLst>" +
            "<p:nextCondLst><p:cond evt=\"onNext\" delay=\"0\"><p:tgtEl><p:sldTgt/></p:tgtEl></p:cond></p:nextCondLst></p:seq>" +
            "</p:childTnLst></p:cTn></p:par></p:tnLst><p:bldLst>$bld</p:bldLst></p:timing>"
    }

    private fun set(spid: Int, id: Int) =
        "<p:set><p:cBhvr><p:cTn id=\"$id\" dur=\"1\" fill=\"hold\"><p:stCondLst><p:cond delay=\"0\"/></p:stCondLst></p:cTn>" +
            "<p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl><p:attrNameLst><p:attrName>style.visibility</p:attrName></p:attrNameLst></p:cBhvr>" +
            "<p:to><p:strVal val=\"visible\"/></p:to></p:set>"

    private fun filterEffect(spid: Int, id: Int, filter: String, dur: Int) =
        "<p:animEffect transition=\"in\" filter=\"$filter\"><p:cBhvr><p:cTn id=\"$id\" dur=\"$dur\"/>" +
            "<p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl></p:cBhvr></p:animEffect>"

    private fun anim(spid: Int, id: Int, attr: String, from: String, to: String, dur: Int) =
        "<p:anim calcmode=\"lin\" valueType=\"num\"><p:cBhvr additive=\"base\"><p:cTn id=\"$id\" dur=\"$dur\" fill=\"hold\"/>" +
            "<p:tgtEl><p:spTgt spid=\"$spid\"/></p:tgtEl><p:attrNameLst><p:attrName>$attr</p:attrName></p:attrNameLst></p:cBhvr>" +
            "<p:tavLst><p:tav tm=\"0\"><p:val><p:strVal val=\"$from\"/></p:val></p:tav>" +
            "<p:tav tm=\"100000\"><p:val><p:strVal val=\"$to\"/></p:val></p:tav></p:tavLst></p:anim>"

    private fun flyFromBottom(spid: Int, id: Int, dur: Int) =
        anim(spid, id, "ppt_x", "#ppt_x", "#ppt_x", dur) + anim(spid, id + 1, "ppt_y", "1+#ppt_h/2", "#ppt_y", dur)

    private fun zoomIn(spid: Int, id: Int, dur: Int) =
        anim(spid, id, "ppt_w", "0", "#ppt_w", dur) + anim(spid, id + 1, "ppt_h", "0", "#ppt_h", dur)

    // ---------- package parts ----------

    private fun slideRel(withImage: Boolean, png: Boolean): String {
        val img = if (withImage) "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/image\" Target=\"../media/cover.${if (png) "png" else "jpeg"}\"/>" else ""
        return rels("<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/slideLayout\" Target=\"../slideLayouts/slideLayout1.xml\"/>$img")
    }

    private fun rels(body: String) =
        "$HDR<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">$body</Relationships>"

    private fun contentTypes(n: Int): String {
        val slides = (1..n).joinToString("") {
            "<Override PartName=\"/ppt/slides/slide$it.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slide+xml\"/>"
        }
        return "$HDR<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">" +
            "<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>" +
            "<Default Extension=\"xml\" ContentType=\"application/xml\"/>" +
            "<Default Extension=\"png\" ContentType=\"image/png\"/>" +
            "<Default Extension=\"jpeg\" ContentType=\"image/jpeg\"/>" +
            "<Override PartName=\"/ppt/presentation.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml\"/>" +
            "<Override PartName=\"/ppt/slideMasters/slideMaster1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideMaster+xml\"/>" +
            "<Override PartName=\"/ppt/slideLayouts/slideLayout1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.slideLayout+xml\"/>" +
            "<Override PartName=\"/ppt/theme/theme1.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.theme+xml\"/>" +
            "<Override PartName=\"/ppt/presProps.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.presProps+xml\"/>" +
            "<Override PartName=\"/ppt/viewProps.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.viewProps+xml\"/>" +
            "<Override PartName=\"/ppt/tableStyles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.presentationml.tableStyles+xml\"/>" +
            "<Override PartName=\"/docProps/core.xml\" ContentType=\"application/vnd.openxmlformats-package.core-properties+xml\"/>" +
            "<Override PartName=\"/docProps/app.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.extended-properties+xml\"/>" +
            slides + "</Types>"
    }

    private fun rootRels() = rels(
        "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"ppt/presentation.xml\"/>" +
            "<Relationship Id=\"rId2\" Type=\"http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties\" Target=\"docProps/core.xml\"/>" +
            "<Relationship Id=\"rId3\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/extended-properties\" Target=\"docProps/app.xml\"/>"
    )

    private fun core(title: String) =
        "$HDR<cp:coreProperties xmlns:cp=\"http://schemas.openxmlformats.org/package/2006/metadata/core-properties\" " +
            "xmlns:dc=\"http://purl.org/dc/elements/1.1/\" xmlns:dcterms=\"http://purl.org/dc/terms/\" " +
            "xmlns:xsi=\"http://www.w3.org/2001/XMLSchema-instance\"><dc:title>${esc(title)}</dc:title><dc:creator>ULTRON AI</dc:creator></cp:coreProperties>"

    private fun app(n: Int) =
        "$HDR<Properties xmlns=\"http://schemas.openxmlformats.org/officeDocument/2006/extended-properties\">" +
            "<Application>ULTRON AI</Application><Slides>$n</Slides></Properties>"

    private fun presentation(n: Int): String {
        val ids = (1..n).joinToString("") { "<p:sldId id=\"${255 + it}\" r:id=\"rId${it + 1}\"/>" }
        return "$HDR<p:presentation $NS saveSubsetFonts=\"1\"><p:sldMasterIdLst><p:sldMasterId id=\"2147483648\" r:id=\"rId1\"/></p:sldMasterIdLst>" +
            "<p:sldIdLst>$ids</p:sldIdLst><p:sldSz cx=\"$W\" cy=\"$H\"/><p:notesSz cx=\"6858000\" cy=\"9144000\"/></p:presentation>"
    }

    private fun presentationRels(n: Int): String {
        val base = "http://schemas.openxmlformats.org/officeDocument/2006/relationships"
        val sb = StringBuilder("<Relationship Id=\"rId1\" Type=\"$base/slideMaster\" Target=\"slideMasters/slideMaster1.xml\"/>")
        for (i in 1..n) sb.append("<Relationship Id=\"rId${i + 1}\" Type=\"$base/slide\" Target=\"slides/slide$i.xml\"/>")
        sb.append("<Relationship Id=\"rId${n + 2}\" Type=\"$base/presProps\" Target=\"presProps.xml\"/>")
        sb.append("<Relationship Id=\"rId${n + 3}\" Type=\"$base/viewProps\" Target=\"viewProps.xml\"/>")
        sb.append("<Relationship Id=\"rId${n + 4}\" Type=\"$base/theme\" Target=\"theme/theme1.xml\"/>")
        sb.append("<Relationship Id=\"rId${n + 5}\" Type=\"$base/tableStyles\" Target=\"tableStyles.xml\"/>")
        return rels(sb.toString())
    }

    private fun master() =
        "$HDR<p:sldMaster $NS><p:cSld><p:bg><p:bgRef idx=\"1001\"><a:schemeClr val=\"bg1\"/></p:bgRef></p:bg>" +
            "<p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>" +
            "<p:clrMap bg1=\"lt1\" tx1=\"dk1\" bg2=\"lt2\" tx2=\"dk2\" accent1=\"accent1\" accent2=\"accent2\" accent3=\"accent3\" accent4=\"accent4\" accent5=\"accent5\" accent6=\"accent6\" hlink=\"hlink\" folHlink=\"folHlink\"/>" +
            "<p:sldLayoutIdLst><p:sldLayoutId id=\"2147483649\" r:id=\"rId1\"/></p:sldLayoutIdLst>" +
            "<p:txStyles><p:titleStyle><a:lvl1pPr><a:defRPr sz=\"4400\"/></a:lvl1pPr></p:titleStyle>" +
            "<p:bodyStyle><a:lvl1pPr><a:defRPr sz=\"2000\"/></a:lvl1pPr></p:bodyStyle>" +
            "<p:otherStyle><a:lvl1pPr><a:defRPr sz=\"1800\"/></a:lvl1pPr></p:otherStyle></p:txStyles></p:sldMaster>"

    private fun layout() =
        "$HDR<p:sldLayout $NS type=\"blank\" preserve=\"1\"><p:cSld name=\"Blank\"><p:spTree><p:nvGrpSpPr><p:cNvPr id=\"1\" name=\"\"/><p:cNvGrpSpPr/><p:nvPr/></p:nvGrpSpPr>" +
            "<p:grpSpPr><a:xfrm><a:off x=\"0\" y=\"0\"/><a:ext cx=\"0\" cy=\"0\"/><a:chOff x=\"0\" y=\"0\"/><a:chExt cx=\"0\" cy=\"0\"/></a:xfrm></p:grpSpPr></p:spTree></p:cSld>" +
            "<p:clrMapOvr><a:masterClrMapping/></p:clrMapOvr></p:sldLayout>"

    private fun theme(pal: Palette): String {
        fun c(name: String, v: String) = "<a:$name><a:srgbClr val=\"$v\"/></a:$name>"
        val solid = "<a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill>"
        val ln = "<a:ln w=\"9525\"><a:solidFill><a:schemeClr val=\"phClr\"/></a:solidFill></a:ln>"
        return "$HDR<a:theme xmlns:a=\"http://schemas.openxmlformats.org/drawingml/2006/main\" name=\"ULTRON\"><a:themeElements>" +
            "<a:clrScheme name=\"ULTRON\">" +
            "<a:dk1><a:srgbClr val=\"000000\"/></a:dk1><a:lt1><a:srgbClr val=\"FFFFFF\"/></a:lt1>" +
            c("dk2", pal.bgTop) + c("lt2", "E7E6E6") + c("accent1", pal.accent) + c("accent2", pal.accent2) +
            c("accent3", "A5A5A5") + c("accent4", "FFC000") + c("accent5", "5B9BD5") + c("accent6", "70AD47") +
            c("hlink", "0563C1") + c("folHlink", "954F72") + "</a:clrScheme>" +
            "<a:fontScheme name=\"ULTRON\"><a:majorFont><a:latin typeface=\"${pal.font}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:majorFont>" +
            "<a:minorFont><a:latin typeface=\"${pal.font}\"/><a:ea typeface=\"\"/><a:cs typeface=\"\"/></a:minorFont></a:fontScheme>" +
            "<a:fmtScheme name=\"ULTRON\"><a:fillStyleLst>$solid$solid$solid</a:fillStyleLst>" +
            "<a:lnStyleLst>$ln$ln$ln</a:lnStyleLst>" +
            "<a:effectStyleLst><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle><a:effectStyle><a:effectLst/></a:effectStyle></a:effectStyleLst>" +
            "<a:bgFillStyleLst>$solid$solid$solid</a:bgFillStyleLst></a:fmtScheme>" +
            "</a:themeElements><a:objectDefaults/><a:extraClrSchemeLst/></a:theme>"
    }

    private fun esc(s: String) = s
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;")
        .filter { it == '\t' || it == '\n' || it >= ' ' }
}
