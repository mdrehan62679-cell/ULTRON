package com.example.agent

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Xml
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile

/** A document ULTRON created (PDF / Word / PowerPoint). [path] is the private copy the in-app viewer opens. */
data class CreatedFile(val name: String, val mime: String, val path: String)

/** A photo or file the Boss attached to a chat message. [path] is a private copy. */
data class ChatAttachment(val name: String, val mime: String, val path: String) {
    val isImage get() = mime.startsWith("image/")
}

enum class DocKind { PDF, WORD, SLIDES, IMAGE, TEXT, OTHER }

object DocMime {
    const val PDF = "application/pdf"
    const val DOCX = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    const val PPTX = "application/vnd.openxmlformats-officedocument.presentationml.presentation"

    fun kind(name: String, mime: String): DocKind {
        val n = name.lowercase()
        return when {
            mime == PDF || n.endsWith(".pdf") -> DocKind.PDF
            mime == DOCX || n.endsWith(".docx") -> DocKind.WORD
            mime == PPTX || n.endsWith(".pptx") -> DocKind.SLIDES
            mime.startsWith("image/") || n.endsWith(".png") || n.endsWith(".jpg") || n.endsWith(".jpeg") || n.endsWith(".webp") -> DocKind.IMAGE
            mime.startsWith("text/") || n.endsWith(".txt") || n.endsWith(".md") || n.endsWith(".csv") || n.endsWith(".json") -> DocKind.TEXT
            else -> DocKind.OTHER
        }
    }

    fun mimeFor(name: String): String = when (name.substringAfterLast('.', "").lowercase()) {
        "pdf" -> PDF
        "docx" -> DOCX
        "pptx" -> PPTX
        "png" -> "image/png"
        "jpg", "jpeg" -> "image/jpeg"
        "webp" -> "image/webp"
        "txt", "md" -> "text/plain"
        "csv" -> "text/csv"
        "json" -> "application/json"
        else -> "application/octet-stream"
    }

    /** True for the three formats that the in-app viewer opens as documents. */
    fun isOfficeOrPdf(mime: String, name: String = ""): Boolean =
        kind(name, mime).let { it == DocKind.PDF || it == DocKind.WORD || it == DocKind.SLIDES }
}

/** Private library of documents ULTRON built. Also the scratch area for files opened from elsewhere. */
object DocStore {
    private fun dir(context: Context) = File(context.filesDir, "documents").apply { mkdirs() }
    private fun viewerCache(context: Context) = File(context.cacheDir, "viewer").apply { mkdirs() }

    fun save(context: Context, name: String, bytes: ByteArray): File {
        val f = File(dir(context), name)
        f.writeBytes(bytes)
        return f
    }

    fun list(context: Context): List<File> =
        dir(context).listFiles()?.filter { it.isFile }?.sortedByDescending { it.lastModified() } ?: emptyList()

    fun delete(file: File) = runCatching { file.delete() }.getOrDefault(false)

    fun displayName(context: Context, uri: Uri): String {
        var name: String? = null
        if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                    if (c.moveToFirst()) name = c.getString(0)
                }
            }
        }
        return name ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document"
    }

    /** Copies a file from any Uri (picker, another app, MediaStore) into the viewer cache. */
    fun importUri(context: Context, uri: Uri, mimeHint: String? = null): CreatedFile? = runCatching {
        val name = displayName(context, uri).replace(Regex("[\\\\/:*?\"<>|]"), "_")
        val target = File(viewerCache(context), "${System.currentTimeMillis()}_$name")
        context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
            ?: return null
        val mime = (mimeHint ?: context.contentResolver.getType(uri))
            ?.takeIf { it != "application/octet-stream" } ?: DocMime.mimeFor(name)
        CreatedFile(name, mime, target.absolutePath)
    }.getOrNull()
}

/** Photos and files attached in the chat. Images are shrunk and rotated upright so uploads stay small. */
object AttachmentStore {
    private const val MAX_SIDE = 1280
    private const val MAX_FILE_BYTES = 15L * 1024 * 1024

    private fun dir(context: Context) = File(context.filesDir, "attachments").apply { mkdirs() }

    fun fromUri(context: Context, uri: Uri): ChatAttachment? = runCatching {
        val name = DocStore.displayName(context, uri)
        val mime = (context.contentResolver.getType(uri)?.takeIf { it != "application/octet-stream" }) ?: DocMime.mimeFor(name)
        if (mime.startsWith("image/")) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
            saveImage(context, bytes, name)
        } else {
            val target = File(dir(context), "${System.currentTimeMillis()}_" + name.replace(Regex("[\\\\/:*?\"<>|]"), "_"))
            context.contentResolver.openInputStream(uri)?.use { input -> target.outputStream().use { input.copyTo(it) } }
                ?: return null
            if (target.length() > MAX_FILE_BYTES) { target.delete(); return null }
            ChatAttachment(name, mime, target.absolutePath)
        }
    }.getOrNull()

    fun fromCameraFile(context: Context, file: File): ChatAttachment? = runCatching {
        if (!file.exists() || file.length() == 0L) return null
        val att = saveImage(context, file.readBytes(), "camera.jpg")
        file.delete()
        att
    }.getOrNull()

    private fun saveImage(context: Context, bytes: ByteArray, name: String): ChatAttachment? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_SIDE) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val longest = maxOf(bmp.width, bmp.height)
        if (longest > MAX_SIDE) {
            val scale = MAX_SIDE.toFloat() / longest
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * scale).toInt().coerceAtLeast(1), (bmp.height * scale).toInt().coerceAtLeast(1), true)
        }
        val rotation = runCatching {
            when (ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (rotation != 0f) {
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation) }, true)
        }
        val base = name.substringBeforeLast('.').replace(Regex("[^A-Za-z0-9 _-]"), "").trim().ifBlank { "photo" }.take(40)
        val out = File(dir(context), "${System.currentTimeMillis()}_$base.jpg")
        out.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }
        return ChatAttachment("$base.jpg", "image/jpeg", out.absolutePath)
    }

    fun toJson(list: List<ChatAttachment>): String = JSONArray().also { arr ->
        list.forEach { arr.put(JSONObject().put("name", it.name).put("mime", it.mime).put("path", it.path)) }
    }.toString()

    fun fromJson(json: String): List<ChatAttachment> = runCatching {
        val arr = JSONArray(json)
        (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            ChatAttachment(o.optString("name"), o.optString("mime"), o.optString("path"))
        }
    }.getOrDefault(emptyList())
}

// ---------------------------------------------------------------------------------------------
// Reading Word and PowerPoint files (used by the in-app viewer and to give the AI file contents)
// ---------------------------------------------------------------------------------------------

enum class ParaStyle { TITLE, SUBTITLE, HEADING, BODY, BULLET }

data class DocPara(val text: String, val style: ParaStyle)

data class SlideText(val title: String, val bullets: List<String>, val imageEntry: String?)

object DocReader {

    private fun parser(input: InputStream): XmlPullParser =
        Xml.newPullParser().apply { setInput(input, "UTF-8") }

    /** Paragraphs of a .docx in reading order. */
    fun readDocx(file: File): List<DocPara> {
        val out = mutableListOf<DocPara>()
        ZipFile(file).use { zip ->
            val entry = zip.getEntry("word/document.xml") ?: return emptyList()
            zip.getInputStream(entry).use { input ->
                val p = parser(input)
                var inText = false
                var style = ""
                var numbered = false
                val sb = StringBuilder()
                var ev = p.eventType
                while (ev != XmlPullParser.END_DOCUMENT) {
                    when (ev) {
                        XmlPullParser.START_TAG -> when (p.name) {
                            "w:p" -> { sb.setLength(0); style = ""; numbered = false }
                            "w:pStyle" -> style = p.getAttributeValue(null, "w:val").orEmpty().lowercase()
                            "w:numPr" -> numbered = true
                            "w:t" -> inText = true
                            "w:tab" -> sb.append("    ")
                            "w:br", "w:cr" -> sb.append('\n')
                        }
                        XmlPullParser.TEXT -> if (inText) sb.append(p.text)
                        XmlPullParser.END_TAG -> when (p.name) {
                            "w:t" -> inText = false
                            "w:p" -> {
                                val text = sb.toString().trim()
                                if (text.isNotEmpty()) {
                                    val ps = when {
                                        style == "title" -> ParaStyle.TITLE
                                        style == "subtitle" -> ParaStyle.SUBTITLE
                                        style.startsWith("heading") || style.startsWith("titre") -> ParaStyle.HEADING
                                        numbered || style.startsWith("listparagraph") || style.startsWith("listbullet") ||
                                            text.startsWith("•") -> ParaStyle.BULLET
                                        else -> ParaStyle.BODY
                                    }
                                    out += DocPara(text, ps)
                                }
                            }
                        }
                    }
                    ev = p.next()
                }
            }
        }
        return out
    }

    private val slideName = Regex("ppt/slides/slide(\\d+)\\.xml")

    /** Slides of a .pptx: first text shape is the title, the rest become bullets. */
    fun readPptx(file: File): List<SlideText> {
        val slides = mutableListOf<SlideText>()
        ZipFile(file).use { zip ->
            val names = zip.entries().asSequence().map { it.name }
                .mapNotNull { n -> slideName.matchEntire(n)?.let { n to it.groupValues[1].toInt() } }
                .sortedBy { it.second }.toList()
            for ((name, num) in names) {
                val rels = mutableMapOf<String, String>()
                zip.getEntry("ppt/slides/_rels/slide$num.xml.rels")?.let { re ->
                    zip.getInputStream(re).use { input ->
                        val p = parser(input)
                        var ev = p.eventType
                        while (ev != XmlPullParser.END_DOCUMENT) {
                            if (ev == XmlPullParser.START_TAG && p.name == "Relationship") {
                                val id = p.getAttributeValue(null, "Id"); val target = p.getAttributeValue(null, "Target")
                                if (id != null && target != null) rels[id] = target
                            }
                            ev = p.next()
                        }
                    }
                }
                val shapes = mutableListOf<List<String>>()
                var embed: String? = null
                zip.getInputStream(zip.getEntry(name)).use { input ->
                    val p = parser(input)
                    var inShape = false
                    var inText = false
                    var current = mutableListOf<String>()
                    val para = StringBuilder()
                    var ev = p.eventType
                    while (ev != XmlPullParser.END_DOCUMENT) {
                        when (ev) {
                            XmlPullParser.START_TAG -> when (p.name) {
                                "p:sp" -> { inShape = true; current = mutableListOf() }
                                "a:p" -> para.setLength(0)
                                "a:t" -> inText = true
                                "a:br" -> para.append(' ')
                                "a:blip" -> if (embed == null) embed = p.getAttributeValue(null, "r:embed")
                            }
                            XmlPullParser.TEXT -> if (inText) para.append(p.text)
                            XmlPullParser.END_TAG -> when (p.name) {
                                "a:t" -> inText = false
                                "a:p" -> {
                                    val t = para.toString().trim().removePrefix("▸").trim()
                                    if (t.isNotEmpty()) { if (inShape) current.add(t) else shapes.add(listOf(t)) }
                                }
                                "p:sp" -> { inShape = false; if (current.isNotEmpty()) shapes.add(current) }
                            }
                        }
                        ev = p.next()
                    }
                }
                // Drop the bare slide-number shape ULTRON's own decks put in the corner.
                val real = shapes.filterNot { it.size == 1 && it[0].all(Char::isDigit) }
                val title = real.firstOrNull()?.joinToString(" ").orEmpty()
                val bullets = real.drop(1).flatten()
                val imageEntry = embed?.let { rels[it] }?.let { target ->
                    if (target.startsWith("../")) "ppt/" + target.removePrefix("../") else target.removePrefix("/")
                }
                slides += SlideText(title, bullets, imageEntry)
            }
        }
        return slides
    }

    fun slideImage(file: File, entry: String): Bitmap? = runCatching {
        ZipFile(file).use { zip ->
            val e = zip.getEntry(entry) ?: return null
            val bytes = zip.getInputStream(e).use { it.readBytes() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= 1400) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }.getOrNull()

    /** Plain text of a document for the AI to read. Empty if the format is not readable as text. */
    fun plainText(file: File, name: String, mime: String, maxChars: Int = 30000): String = runCatching {
        when (DocMime.kind(name, mime)) {
            DocKind.WORD -> readDocx(file).joinToString("\n") { (if (it.style == ParaStyle.BULLET) "- " else "") + it.text }
            DocKind.SLIDES -> readPptx(file).mapIndexed { i, s ->
                "Slide ${i + 1}: ${s.title}\n" + s.bullets.joinToString("\n") { "- $it" }
            }.joinToString("\n\n")
            DocKind.TEXT -> file.readText()
            else -> ""
        }.take(maxChars)
    }.getOrDefault("")
}
