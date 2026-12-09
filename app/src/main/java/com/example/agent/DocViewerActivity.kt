package com.example.agent

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color as AColor
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.example.ui.theme.UltronTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

private val Void = Color(0xFF040812)
private val Surf = Color(0xFF0D172B)
private val SurfHigh = Color(0xFF13223D)
private val Outline = Color(0xFF233B66)
private val Cyan = Color(0xFF00D4FF)
private val Steel = Color(0xFF94ADC8)
private val Danger = Color(0xFFFF4D6D)

/**
 * ULTRON's own document viewer: PDF, Word (.docx), PowerPoint (.pptx), images and text,
 * all inside the app. Without a document it shows the library of everything ULTRON made
 * and lets the Boss open any file from the phone.
 */
class DocViewerActivity : ComponentActivity() {

    companion object {
        const val EXTRA_PATH = "doc_path"
        const val EXTRA_NAME = "doc_name"
        const val EXTRA_MIME = "doc_mime"

        fun intentFor(context: Context, file: CreatedFile): Intent =
            Intent(context, DocViewerActivity::class.java)
                .putExtra(EXTRA_PATH, file.path).putExtra(EXTRA_NAME, file.name).putExtra(EXTRA_MIME, file.mime)

        fun open(context: Context, file: CreatedFile): Boolean = try {
            context.startActivity(intentFor(context, file).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        } catch (e: Exception) {
            false
        }

        fun openLibrary(context: Context) {
            runCatching {
                context.startActivity(Intent(context, DocViewerActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
        }
    }

    private var doc by mutableStateOf<CreatedFile?>(null)
    private var busy by mutableStateOf(false)
    private var openedFromLibrary = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        resolveIntent(intent)
        setContent {
            UltronTheme {
                ViewerRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        resolveIntent(intent)
    }

    private fun resolveIntent(i: Intent?) {
        if (i == null) return
        val path = i.getStringExtra(EXTRA_PATH)
        if (path != null) {
            val f = File(path)
            // The viewer is exported for "open with" requests, so only ever open ULTRON's own document folders by path.
            doc = if (f.exists() && isAllowedPath(f)) CreatedFile(
                i.getStringExtra(EXTRA_NAME) ?: f.name,
                i.getStringExtra(EXTRA_MIME) ?: DocMime.mimeFor(f.name),
                path
            ) else null
            return
        }
        val uri: Uri? = if (i.action == Intent.ACTION_VIEW) i.data else null
        if (uri != null) {
            busy = true
            lifecycleScope.launch {
                val imported = withContext(Dispatchers.IO) { DocStore.importUri(this@DocViewerActivity, uri, i.type) }
                doc = imported
                busy = false
            }
        }
    }

    private fun isAllowedPath(f: File): Boolean = runCatching {
        val p = f.canonicalPath
        listOf(File(filesDir, "documents"), File(filesDir, "attachments"), File(cacheDir, "viewer"))
            .any { p.startsWith(it.canonicalPath + File.separator) }
    }.getOrDefault(false)

    private fun importAndOpen(uri: Uri) {
        busy = true
        lifecycleScope.launch {
            val imported = withContext(Dispatchers.IO) { DocStore.importUri(this@DocViewerActivity, uri) }
            openedFromLibrary = true
            doc = imported
            busy = false
        }
    }

    private fun uriFor(file: CreatedFile): Uri =
        FileProvider.getUriForFile(this, "$packageName.files", File(file.path))

    private fun share(file: CreatedFile) {
        runCatching {
            val send = Intent(Intent.ACTION_SEND).apply {
                type = file.mime
                putExtra(Intent.EXTRA_STREAM, uriFor(file))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(send, "Share ${file.name}"))
        }
    }

    /** Opens the file in another app, leaving ULTRON itself out of the chooser. */
    private fun openExternally(file: CreatedFile) {
        runCatching {
            val view = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uriFor(file), file.mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val chooser = Intent.createChooser(view, "Open with")
                .putExtra(Intent.EXTRA_EXCLUDE_COMPONENTS, arrayOf(ComponentName(this, DocViewerActivity::class.java)))
            startActivity(chooser)
        }
    }

    // ------------------------------------------------------------------ UI

    @Composable
    private fun ViewerRoot() {
        val current = doc
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importAndOpen(uri)
        }
        BackHandler(enabled = current != null && openedFromLibrary) {
            doc = null
            openedFromLibrary = false
        }
        Column(
            Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF061126), Void, Void)))
                .statusBarsPadding().navigationBarsPadding()
        ) {
            when {
                busy -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Cyan)
                }
                current != null -> {
                    TopBar(
                        title = current.name,
                        onBack = { if (openedFromLibrary) { doc = null; openedFromLibrary = false } else finish() }
                    ) {
                        IconButton(onClick = { share(current) }) { Icon(Icons.Filled.Share, "Share", tint = Cyan) }
                        IconButton(onClick = { openExternally(current) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, "Open in another app", tint = Cyan)
                        }
                    }
                    DocBody(current)
                }
                else -> Library(
                    onClose = { finish() },
                    onPick = {
                        picker.launch(
                            arrayOf(DocMime.PDF, DocMime.DOCX, DocMime.PPTX, "image/*", "text/plain")
                        )
                    },
                    onOpen = { f ->
                        openedFromLibrary = true
                        doc = CreatedFile(f.name, DocMime.mimeFor(f.name), f.absolutePath)
                    }
                )
            }
        }
    }

    @Composable
    private fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White) }
            Text(
                title, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
            )
            actions()
        }
    }

    @Composable
    private fun Library(onClose: () -> Unit, onPick: () -> Unit, onOpen: (File) -> Unit) {
        val context = LocalContext.current
        var files by remember { mutableStateOf(DocStore.list(context)) }
        TopBar(title = "ULTRON Documents", onBack = onClose) {}
        Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
            Text(
                "PDF, Word aur PowerPoint — sab yahin ULTRON ke andar khulte hain.",
                color = Steel, fontSize = 13.sp, modifier = Modifier.padding(bottom = 12.dp)
            )
            Button(
                onClick = onPick,
                colors = ButtonDefaults.buttonColors(containerColor = Cyan, contentColor = Void),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.FolderOpen, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Phone se file kholo (PDF / Word / PPT)")
            }
            if (files.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "Abhi koi document nahi.\nBoliye: \"Ultron, is topic par PDF banao\"",
                        color = Color.White, fontSize = 14.sp
                    )
                }
            }
            LazyColumn(Modifier.padding(top = 14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                items(files, key = { it.absolutePath }) { f ->
                    val kind = DocMime.kind(f.name, DocMime.mimeFor(f.name))
                    Row(
                        Modifier.fillMaxWidth()
                            .border(1.dp, Outline, RoundedCornerShape(14.dp))
                            .background(Surf, RoundedCornerShape(14.dp))
                            .clickable { onOpen(f) }
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(kindIcon(kind), null, tint = kindColor(kind), modifier = Modifier.size(28.dp))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(f.name.replace('_', ' '), color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.lastModified())) +
                                    " • " + (f.length() / 1024).coerceAtLeast(1) + " KB",
                                color = Steel, fontSize = 11.sp
                            )
                        }
                        IconButton(onClick = { DocStore.delete(f); files = DocStore.list(context) }) {
                            Icon(Icons.Filled.Delete, "Delete", tint = Danger)
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun DocBody(file: CreatedFile) {
        val f = File(file.path)
        when (DocMime.kind(file.name, file.mime)) {
            DocKind.PDF -> PdfView(f)
            DocKind.WORD -> WordView(f)
            DocKind.SLIDES -> SlidesView(f)
            DocKind.IMAGE -> ImageView(f)
            DocKind.TEXT -> {
                val text by produceState("", f) { value = withContext(Dispatchers.IO) { runCatching { f.readText().take(200_000) }.getOrDefault("") } }
                SelectionContainer {
                    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
                        Text(text, color = Color.White, fontSize = 14.sp)
                    }
                }
            }
            DocKind.OTHER -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text(
                    "Ye file type ULTRON ke andar nahi khul sakta. Upar ke Open-in-another-app button se kholiye.",
                    color = Color.White, fontSize = 14.sp
                )
            }
        }
    }

    // ------------------------------------------------------------------ PDF

    @Composable
    private fun PdfView(file: File) {
        val renderer = remember(file) {
            runCatching { PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)) }.getOrNull()
        }
        DisposableEffect(renderer) { onDispose { runCatching { renderer?.close() } } }
        if (renderer == null) {
            Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Ye PDF khul nahi paya (password-protected ya kharab ho sakta hai).", color = Color.White)
            }
            return
        }
        val lock = remember { Mutex() }
        val screenWidth = LocalConfiguration.current.screenWidthDp
        val density = LocalDensity.current
        val renderWidthPx = minOf(with(density) { (screenWidth - 16).dp.roundToPx() } * 2, 1800)
        var zoom by remember { mutableStateOf(1f) }
        val pageWidthDp = ((screenWidth - 16) * zoom).dp

        Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().horizontalScroll(rememberScrollState())) {
                LazyColumn(
                    Modifier.width(pageWidthDp + 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(8.dp)
                ) {
                    items(renderer.pageCount) { index ->
                        val bmp by produceState<Bitmap?>(null, index, renderWidthPx) {
                            value = lock.withLock {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        val page = renderer.openPage(index)
                                        try {
                                            val h = (renderWidthPx.toFloat() * page.height / page.width).toInt().coerceAtLeast(1)
                                            Bitmap.createBitmap(renderWidthPx, h, Bitmap.Config.ARGB_8888).also {
                                                it.eraseColor(AColor.WHITE)
                                                page.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                            }
                                        } finally {
                                            page.close()
                                        }
                                    }.getOrNull()
                                }
                            }
                        }
                        val b = bmp
                        if (b != null) {
                            Image(
                                bitmap = b.asImageBitmap(), contentDescription = "Page ${index + 1}",
                                contentScale = ContentScale.FillWidth,
                                modifier = Modifier.width(pageWidthDp).clip(RoundedCornerShape(4.dp))
                            )
                        } else {
                            Box(
                                Modifier.width(pageWidthDp).aspectRatio(0.707f).background(Color.White, RoundedCornerShape(4.dp)),
                                contentAlignment = Alignment.Center
                            ) { CircularProgressIndicator(color = Cyan) }
                        }
                    }
                }
            }
            // zoom + page count
            Row(
                Modifier.align(Alignment.BottomEnd).padding(12.dp)
                    .background(Color(0xCC0D172B), RoundedCornerShape(24.dp)).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("${renderer.pageCount} pages", color = Steel, fontSize = 12.sp, modifier = Modifier.padding(start = 8.dp))
                IconButton(onClick = { zoom = when { zoom < 1.4f -> 1.6f; zoom < 2f -> 2.4f; else -> 1f } }) {
                    Icon(Icons.Filled.ZoomIn, "Zoom", tint = Cyan)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Word

    @Composable
    private fun WordView(file: File) {
        val paras by produceState<List<DocPara>?>(null, file) {
            value = withContext(Dispatchers.IO) { runCatching { DocReader.readDocx(file) }.getOrNull() }
        }
        val list = paras
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) }
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Is document mein text nahi mila ya file readable nahi hai.", color = Color.White)
            }
            else -> SelectionContainer {
                Column(
                    Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(12.dp)
                ) {
                    Column(
                        Modifier.fillMaxWidth().background(Color(0xFFFAFAFA), RoundedCornerShape(8.dp)).padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        list.forEach { p ->
                            when (p.style) {
                                ParaStyle.TITLE -> Text(p.text, color = Color(0xFF0B3D6B), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                                ParaStyle.SUBTITLE -> Text(p.text, color = Color(0xFF5A6B7B), fontSize = 16.sp, fontStyle = FontStyle.Italic)
                                ParaStyle.HEADING -> Text(
                                    p.text, color = Color(0xFF1565C0), fontSize = 19.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                                ParaStyle.BULLET -> Text(
                                    if (p.text.startsWith("•")) p.text else "•  ${p.text}",
                                    color = Color(0xFF1E1E1E), fontSize = 15.sp, modifier = Modifier.padding(start = 10.dp)
                                )
                                ParaStyle.BODY -> Text(p.text, color = Color(0xFF1E1E1E), fontSize = 15.sp, lineHeight = 22.sp)
                            }
                        }
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ PowerPoint

    @Composable
    private fun SlidesView(file: File) {
        val slides by produceState<List<SlideText>?>(null, file) {
            value = withContext(Dispatchers.IO) { runCatching { DocReader.readPptx(file) }.getOrNull() }
        }
        val list = slides
        when {
            list == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Cyan) }
            list.isEmpty() -> Box(Modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
                Text("Is presentation mein slides nahi mile ya file readable nahi hai.", color = Color.White)
            }
            else -> {
                val pager = rememberPagerState(pageCount = { list.size })
                Column(Modifier.fillMaxSize()) {
                    HorizontalPager(state = pager, modifier = Modifier.weight(1f).fillMaxWidth()) { page ->
                        SlideCard(file, list[page])
                    }
                    Text(
                        "Slide ${pager.currentPage + 1} / ${list.size}  •  swipe karein",
                        color = Steel, fontSize = 12.sp,
                        modifier = Modifier.fillMaxWidth().padding(8.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        }
    }

    @Composable
    private fun SlideCard(file: File, slide: SlideText) {
        val image by produceState<Bitmap?>(null, file, slide.imageEntry) {
            value = slide.imageEntry?.let { e -> withContext(Dispatchers.IO) { DocReader.slideImage(file, e) } }
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(14.dp)) {
            Column(
                Modifier.fillMaxWidth().heightIn(min = 220.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Brush.verticalGradient(listOf(Color(0xFF06223F), Color(0xFF020B18))))
                    .border(1.dp, Outline, RoundedCornerShape(16.dp))
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                image?.let {
                    Image(
                        bitmap = it.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                    )
                }
                if (slide.title.isNotBlank()) {
                    Text(slide.title, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                    Box(Modifier.size(width = 48.dp, height = 3.dp).background(Cyan))
                }
                slide.bullets.forEach { b ->
                    Text("▸  $b", color = Color(0xFFCFE8FF), fontSize = 16.sp, lineHeight = 22.sp)
                }
            }
        }
    }

    // ------------------------------------------------------------------ Image

    @Composable
    private fun ImageView(file: File) {
        val bmp by produceState<Bitmap?>(null, file) {
            value = withContext(Dispatchers.IO) { runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull() }
        }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            val b = bmp
            if (b != null) Image(b.asImageBitmap(), null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
            else CircularProgressIndicator(color = Cyan)
        }
    }

    private fun kindIcon(kind: DocKind) = when (kind) {
        DocKind.PDF -> Icons.Filled.PictureAsPdf
        DocKind.WORD -> Icons.Filled.Description
        DocKind.SLIDES -> Icons.Filled.Slideshow
        DocKind.IMAGE -> Icons.Filled.Image
        else -> Icons.Filled.AttachFile
    }

    private fun kindColor(kind: DocKind) = when (kind) {
        DocKind.PDF -> Color(0xFFFF5370)
        DocKind.WORD -> Color(0xFF3B82F6)
        DocKind.SLIDES -> Color(0xFFF59E0B)
        else -> Cyan
    }
}
