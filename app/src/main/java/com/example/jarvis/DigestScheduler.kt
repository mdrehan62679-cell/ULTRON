package com.example.jarvis

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.tts.TextToSpeech
import androidx.core.app.NotificationCompat
import java.util.Calendar
import java.util.Locale

/** Schedules the daily spoken briefing (OpenJarvis "morning digest"). */
object DigestScheduler {
    private fun pending(c: Context) = PendingIntent.getBroadcast(
        c, 4242, Intent(c, DigestReceiver::class.java).setAction("com.example.DIGEST"),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun schedule(c: Context) {
        val p = JarvisPrefs(c)
        val am = c.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        if (!p.digestEnabled) { am.cancel(pending(c)); return }
        val t = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, p.digestHour); set(Calendar.MINUTE, p.digestMinute); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.timeInMillis, pending(c))
    }
}

class DigestReceiver : BroadcastReceiver() {
    companion object {
        @Volatile private var tts: TextToSpeech? = null
    }

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) { DigestScheduler.schedule(app); return }
        val pr = goAsync()
        Thread {
            try {
                val text = FreeTools.digest(app)
                notify(app, text)
                speak(app, text)
            } catch (_: Throwable) {
            } finally {
                DigestScheduler.schedule(app)
                pr.finish()
            }
        }.start()
    }

    private fun notify(c: Context, text: String) {
        val nm = c.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(NotificationChannel("ultron_digest", "ULTRON Morning Briefing", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(
            c, 0, c.packageManager.getLaunchIntentForPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            nm.notify(
                4243,
                NotificationCompat.Builder(c, "ultron_digest").setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("ULTRON — Morning Briefing").setContentText(text.take(80))
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text)).setContentIntent(open).setAutoCancel(true).build()
            )
        }
    }

    private fun speak(c: Context, text: String) {
        if (com.example.data.voice.offline.OfflineVoicePrefs.enabled(c) && com.example.data.voice.offline.OfflineVoiceModel.isReady(c)) {
            val done = java.util.concurrent.CountDownLatch(1)
            com.example.data.voice.offline.OfflineVoiceEngine.speak(c, text.take(600), object : com.example.data.voice.offline.OfflineVoiceEngine.Listener {
                override fun onStart() = Unit
                override fun onDone() = done.countDown()
                override fun onError(message: String) = done.countDown()
            })
            // Keeps the broadcast alive while the first part of the briefing is spoken.
            done.await(8, java.util.concurrent.TimeUnit.SECONDS)
            return
        }
        tts = TextToSpeech(c) { st ->
            if (st == TextToSpeech.SUCCESS) {
                tts?.language = Locale("en", "IN")
                tts?.let { VoiceStudioPrefs.apply(c, it) }
                tts?.speak(text.take(1800), TextToSpeech.QUEUE_FLUSH, null, "digest")
            }
        }
    }
}
