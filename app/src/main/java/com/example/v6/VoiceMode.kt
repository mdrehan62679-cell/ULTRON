package com.example.v6

import android.content.Context
import android.content.Intent
import kotlinx.coroutines.flow.MutableStateFlow

/** Asks the main window to start listening. In-process only, so other apps cannot switch the mic on. */
object VoiceMode {
    val requested = MutableStateFlow(false)

    fun open(c: Context) {
        requested.value = true
        c.startActivity(
            Intent(c, com.example.MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }
}
