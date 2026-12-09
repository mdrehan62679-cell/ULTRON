package com.example.ui.components

import android.graphics.BitmapFactory
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Slideshow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.agent.ChatAttachment
import com.example.agent.DocKind
import com.example.agent.DocMime
import com.example.ui.theme.HoloCyan
import com.example.ui.theme.HoloOutline
import com.example.ui.theme.HoloSurfaceHigh
import com.example.ui.theme.SignalCritical
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/** Small decoded preview of a photo; null while loading or if the file is gone. */
@Composable
private fun rememberThumbnail(path: String, targetPx: Int = 320): ImageBitmap? {
    val bmp by produceState<ImageBitmap?>(null, path) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                var sample = 1
                while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= targetPx) sample *= 2
                BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
            }.getOrNull()
        }
    }
    return bmp
}

private fun iconFor(a: ChatAttachment) = when (DocMime.kind(a.name, a.mime)) {
    DocKind.PDF -> Icons.Filled.PictureAsPdf
    DocKind.WORD -> Icons.Filled.Description
    DocKind.SLIDES -> Icons.Filled.Slideshow
    else -> Icons.Filled.AttachFile
}

@Composable
private fun AttachmentTile(attachment: ChatAttachment, size: Dp, onClick: (() -> Unit)?) {
    val shape = RoundedCornerShape(12.dp)
    val base = Modifier.clip(shape).let { if (onClick != null) it.clickable { onClick() } else it }
    if (attachment.isImage) {
        val thumb = rememberThumbnail(attachment.path)
        Box(base.size(size).background(HoloSurfaceHigh), contentAlignment = Alignment.Center) {
            if (thumb != null) {
                Image(
                    bitmap = thumb, contentDescription = attachment.name,
                    contentScale = ContentScale.Crop, modifier = Modifier.size(size)
                )
            } else {
                Icon(Icons.Filled.AttachFile, null, tint = HoloCyan)
            }
        }
    } else {
        Surface(
            color = HoloSurfaceHigh, shape = shape, border = BorderStroke(1.dp, HoloOutline),
            modifier = base.size(width = size * 1.7f, height = size)
        ) {
            androidx.compose.foundation.layout.Column(
                Modifier.padding(8.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(iconFor(attachment), null, tint = HoloCyan, modifier = Modifier.size(24.dp))
                Spacer(Modifier.size(4.dp))
                Text(
                    attachment.name, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/** Photos/files waiting to be sent, shown above the text box with a remove (x) button on each. */
@Composable
fun PendingAttachmentsStrip(
    attachments: List<ChatAttachment>,
    onRemove: (String) -> Unit,
    onOpen: (ChatAttachment) -> Unit,
    onMakePdf: (() -> Unit)? = null
) {
    if (attachments.isEmpty()) return
    if (onMakePdf != null && attachments.any { it.isImage }) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 2.dp)) {
            Surface(
                color = HoloSurfaceHigh, shape = RoundedCornerShape(20.dp),
                border = BorderStroke(1.dp, HoloCyan),
                modifier = Modifier.clip(RoundedCornerShape(20.dp)).clickable { onMakePdf() }
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.PictureAsPdf, null, tint = HoloCyan, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Photos ka PDF banao", style = MaterialTheme.typography.labelMedium, color = HoloCyan)
                }
            }
        }
    }
    LazyRow(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(attachments, key = { it.path }) { a ->
            Box {
                AttachmentTile(a, 64.dp) { onOpen(a) }
                Box(
                    Modifier.align(Alignment.TopEnd).size(22.dp).clip(CircleShape)
                        .background(Color(0xCC000000)).clickable { onRemove(a.path) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, "Remove ${a.name}", tint = SignalCritical, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** Attachments inside a sent chat bubble; tapping one opens it in ULTRON's viewer. */
@Composable
fun SentAttachments(attachments: List<ChatAttachment>, onOpen: (ChatAttachment) -> Unit) {
    val existing = attachments.filter { File(it.path).exists() }
    if (existing.isEmpty()) {
        if (attachments.isNotEmpty()) {
            Text(
                attachments.joinToString { it.name },
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        return
    }
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(existing, key = { it.path }) { a -> AttachmentTile(a, 96.dp) { onOpen(a) } }
    }
}
