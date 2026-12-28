package com.example.service

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.net.Uri
import android.provider.ContactsContract
import androidx.core.content.ContextCompat

/** Speaks who is calling ("Boss, Mummy ka call aa raha hai") as soon as the phone rings. */
object CallAnnouncer {
    private val silent = object : com.example.data.voice.offline.OfflineVoiceEngine.Listener {
        override fun onStart() = Unit
        override fun onDone() = Unit
        override fun onError(message: String) = Unit
    }

    fun contactName(context: Context, number: String): String? {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) return null
        val uri = Uri.withAppendedPath(ContactsContract.PhoneLookup.CONTENT_FILTER_URI, Uri.encode(number))
        return runCatching {
            context.contentResolver.query(uri, arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    fun announce(context: Context, number: String) {
        val name = contactName(context, number)
        val spokenNumber = number.filter { it.isDigit() }.takeLast(10).toCharArray().joinToString(" ")
        val text = if (name != null) "Boss, $name ka call aa raha hai."
        else "Boss, ek unknown number se call aa raha hai: $spokenNumber."
        val app = context.applicationContext
        com.example.data.voice.offline.OfflineVoiceEngine.speak(
            app, text, silent, usage = AudioAttributes.USAGE_NOTIFICATION_RINGTONE
        )
    }
}
