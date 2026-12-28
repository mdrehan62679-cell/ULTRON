package com.example.data.voice.offline

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** Used by the build's emulator test to prove that the offline voice really produces speech. */
object VoiceSelfTest {
    fun run(context: Context) {
        CoroutineScope(Dispatchers.Default).launch {
            OfflineVoiceModel.install(context)
            while (!OfflineVoiceModel.isReady(context)) {
                val status = OfflineVoiceModel.status.value
                if (!status.downloading) {
                    Log.i("UltronTest", "VOICETEST FAIL download ${status.message}")
                    return@launch
                }
                delay(1000)
            }
            delay(15_000) // let the launch greeting finish, so it does not replace this line
            OfflineVoiceEngine.speak(context, "Assalamualaikum, Boss. ULTRON online hai, bataiye.", object : OfflineVoiceEngine.Listener {
                override fun onStart() { Log.i("UltronTest", "VOICETEST START ${OfflineVoiceEngine.metrics}") }
                override fun onDone() { Log.i("UltronTest", "VOICETEST DONE ${OfflineVoiceEngine.metrics}") }
                override fun onError(message: String) { Log.i("UltronTest", "VOICETEST FAIL $message") }
            })
        }
    }
}
