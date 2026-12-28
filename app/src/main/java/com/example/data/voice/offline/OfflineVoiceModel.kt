package com.example.data.voice.offline

import android.content.Context
import android.net.ConnectivityManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.File
import java.util.concurrent.TimeUnit

/** Downloads the neural voice model once and keeps it in the app's private storage. */
object OfflineVoiceModel {
    private const val NAME = "sherpa-onnx-supertonic-3-tts-int8-2026-05-11"
    private const val URL = "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/$NAME.tar.bz2"
    val FILES = listOf(
        "duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx",
        "vocoder.int8.onnx", "tts.json", "unicode_indexer.bin", "voice.bin"
    )

    data class Status(val downloading: Boolean = false, val percent: Int = 0, val message: String = "")

    private val _status = MutableStateFlow(Status())
    val status: StateFlow<Status> = _status
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun dir(c: Context) = File(c.applicationContext.filesDir, "voice/$NAME")

    fun isReady(c: Context) = FILES.all { File(dir(c), it).length() > 0 }

    /** Unpacks the voice that ships inside the APK. Safe to call from any background thread. */
    @Synchronized
    fun install(c: Context) {
        if (isReady(c)) return
        val app = c.applicationContext
        val bundled = app.assets.list("voice").orEmpty()
        if (!FILES.all { it in bundled }) {
            download(app) // only for builds made without the bundled files
            return
        }
        val tmp = File(app.filesDir, "voice/tmp").apply { deleteRecursively(); mkdirs() }
        FILES.forEach { name -> app.assets.open("voice/$name").use { from -> File(tmp, name).outputStream().use { from.copyTo(it) } } }
        val target = dir(app)
        target.deleteRecursively()
        target.parentFile?.mkdirs()
        check(tmp.renameTo(target)) { "Voice install nahi hui" }
    }

    @Synchronized
    fun download(c: Context) {
        if (_status.value.downloading || isReady(c)) return
        _status.value = Status(true, 0, "Offline voice download shuru…")
        val app = c.applicationContext
        scope.launch {
            try {
                fetch(app)
                _status.value = Status(false, 100, "Offline voice taiyar hai.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                _status.value = Status(false, 0, "Download fail: ${e.message?.take(120)}. Dobara try karein.")
            }
        }
    }

    private fun fetch(c: Context) {
        val root = File(c.filesDir, "voice").apply { mkdirs() }
        check(root.usableSpace > 450L * 1024 * 1024) { "Phone mein kam se kam 450 MB khaali jagah chahiye" }
        val archive = File(root, "$NAME.tar.bz2.part")
        val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).build()
        val have = archive.length()
        val request = Request.Builder().url(URL).apply { if (have > 0) header("Range", "bytes=$have-") }.build()
        http.newCall(request).execute().use { res ->
            // 416: the file was already complete.
            if (res.code != 416) {
                check(res.isSuccessful) { "HTTP ${res.code}" }
                val resumed = res.code == 206
                val body = res.body ?: error("Khaali jawab")
                var done = if (resumed) have else 0L
                val total = done + body.contentLength()
                java.io.FileOutputStream(archive, resumed).use { out ->
                    val input = body.byteStream()
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        val pct = if (total > 0) (done * 90 / total).toInt() else 0
                        if (pct != _status.value.percent) _status.value = Status(true, pct, "Downloading voice… $pct%")
                    }
                }
                check(total <= 0 || done == total) { "Download adhoora raha" }
            }
        }
        _status.value = Status(true, 92, "Voice install ho rahi hai…")
        val tmp = File(root, "tmp").apply { deleteRecursively(); mkdirs() }
        try {
            TarArchiveInputStream(BZip2CompressorInputStream(archive.inputStream().buffered())).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    val name = entry.name.substringAfterLast('/')
                    if (entry.isDirectory || name !in FILES) continue
                    File(tmp, name).outputStream().use { tar.copyTo(it) }
                }
            }
            check(FILES.all { File(tmp, it).length() > 0 }) { "Model files adhoori hain" }
            val target = dir(c)
            target.deleteRecursively()
            check(tmp.renameTo(target)) { "Model save nahi hua" }
        } finally {
            tmp.deleteRecursively()
            // A finished or damaged archive is removed; a partial download is kept for resuming.
            archive.delete()
        }
    }
}
