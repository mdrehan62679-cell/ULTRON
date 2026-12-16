package com.example.v6

import android.content.Context
import android.net.Uri
import com.example.agent.ChatAttachment
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.devanagari.DevanagariTextRecognizerOptions
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume

/** On-device text reading (English and Hindi) from pictures the Boss attached to the chat. */
object Ocr {
    private suspend fun read(client: TextRecognizer, image: InputImage): String = suspendCancellableCoroutine { done ->
        client.process(image)
            .addOnSuccessListener { done.resume(it.text) }
            .addOnFailureListener { done.resume("(could not read: ${it.message?.take(80)})") }
    }

    suspend fun attached(c: Context, list: List<ChatAttachment>): String {
        val images = list.filter { it.isImage && File(it.path).exists() }
        if (images.isEmpty()) return "Attach a picture to the chat first; I only read pictures you attach."
        val client = TextRecognition.getClient(DevanagariTextRecognizerOptions.Builder().build())
        return try {
            images.map { a ->
                val text = runCatching { read(client, InputImage.fromFilePath(c, Uri.fromFile(File(a.path)))) }
                    .getOrElse { "(could not open)" }
                "${a.name}:\n${text.ifBlank { "(no text found)" }}"
            }.joinToString("\n\n")
        } finally {
            client.close()
        }
    }
}
