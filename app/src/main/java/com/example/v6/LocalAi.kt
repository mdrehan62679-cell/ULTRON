package com.example.v6

import android.content.Context
import android.net.Uri
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Offline answers from a language model file on the phone (.litertlm), chosen by the Boss.
 * Loaded only when needed and unloaded after two idle minutes, so it costs no standby battery.
 */
object LocalAi {
    private var engine: Engine? = null
    private val lock = Mutex()
    private var unloader: Job? = null
    private val scope = MainScope()

    private fun file(c: Context) = File(c.filesDir, "local_model.litertlm")

    fun installed(c: Context) = file(c).length() > 1_000_000

    fun sizeMb(c: Context) = file(c).length() / (1024 * 1024)

    /** The phone must be 64-bit for the model runtime. */
    fun supported() = android.os.Build.SUPPORTED_64_BIT_ABIS.isNotEmpty()

    suspend fun import(c: Context, uri: Uri): String = withContext(Dispatchers.IO) {
        runCatching {
            unload()
            val part = File(c.filesDir, "local_model.part")
            c.contentResolver.openInputStream(uri)!!.use { input -> part.outputStream().use { input.copyTo(it, 1 shl 20) } }
            check(part.length() > 1_000_000) { "that file is too small to be a model" }
            file(c).delete()
            check(part.renameTo(file(c))) { "could not move the file" }
            "Model copied (${sizeMb(c)} MB). Press Test."
        }.getOrElse { "Import failed: ${it.message?.take(100)}" }
    }

    suspend fun remove(c: Context) {
        unload()
        file(c).delete()
    }

    private suspend fun unload() = lock.withLock {
        runCatching { engine?.close() }
        engine = null
    }

    suspend fun ask(c: Context, prompt: String): String {
        check(installed(c)) { "No offline model is installed" }
        check(supported()) { "This phone cannot run the model runtime" }
        unloader?.cancel()
        val answer = withContext(Dispatchers.Default) {
            lock.withLock {
                val ready = engine ?: Engine(
                    EngineConfig(modelPath = file(c).absolutePath, backend = Backend.CPU(), cacheDir = c.cacheDir.absolutePath)
                ).also { it.initialize(); engine = it }
                ready.createConversation().use { it.sendMessage(prompt.takeLast(3000)).toString() }
            }
        }
        unloader = scope.launch {
            delay(120_000)
            unload()
        }
        return answer.trim()
    }
}
