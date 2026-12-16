package com.example.v6

import android.app.DownloadManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.job.JobInfo
import android.app.job.JobParameters
import android.app.job.JobScheduler
import android.app.job.JobService
import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.webkit.URLUtil
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationCompat
import com.example.power.rememberEcoVisuals

/** Dashboard strip on the home screen: live status and one-tap entry to each part. */
@Composable
fun V6Dashboard() {
    val context = LocalContext.current
    val eco = rememberEcoVisuals()
    val online = remember {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(android.net.NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
    }
    val modelCount = remember { ModelHub.models(context).size }
    val laptop = remember { LaptopLink.configured(context) }

    @Composable
    fun chip(label: String, tab: String) = AssistChip(onClick = { V6HubActivity.open(context, tab) }, label = { Text(label) })

    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        AssistChip(onClick = { VoiceModeActivity.open(context) }, label = { Text("🎙 Voice mode") })
        chip(if (eco) "Battery: Ultra Eco" else "Battery: normal", "Voice")
        chip(if (online) "Online" else "Offline", "Health")
        chip("Models: $modelCount", "Models")
        chip(if (laptop) "Runs: phone + laptop" else "Runs: phone", "Laptop")
        chip("Automations", "Routines")
        chip("Memory", "Memory")
        chip("Recent tasks", "Tasks")
        chip("Notifications", "Alerts")
        chip("Diagnostics", "Health")
    }
}

/** Refreshes model lists once a day, only on Wi-Fi while charging. */
class ModelRefreshJob : JobService() {
    override fun onStartJob(params: JobParameters): Boolean {
        Thread {
            runCatching { ModelHub.refresh(applicationContext) }
            jobFinished(params, false)
        }.start()
        return true
    }

    override fun onStopJob(params: JobParameters) = false

    companion object {
        fun schedule(c: Context) {
            val scheduler = c.getSystemService(JobScheduler::class.java)
            if (scheduler.getPendingJob(77) != null) return
            scheduler.schedule(
                JobInfo.Builder(77, ComponentName(c, ModelRefreshJob::class.java))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED)
                    .setRequiresCharging(true)
                    .setPeriodic(24 * 60 * 60_000L)
                    .build()
            )
        }
    }
}

object Downloads {
    fun start(c: Context, address: String): String {
        val url = address.trim()
        if (!url.startsWith("https://")) return "Only https downloads are allowed."
        val name = URLUtil.guessFileName(url, null, null)
        if (name.endsWith(".apk", true)) return "I do not download app installers on my own."
        val request = DownloadManager.Request(Uri.parse(url))
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        if (Build.VERSION.SDK_INT >= 29) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, "ULTRON/$name")
        else request.setDestinationInExternalFilesDir(c, Environment.DIRECTORY_DOWNLOADS, name)
        c.getSystemService(DownloadManager::class.java).enqueue(request)
        return "Download started: $name (Android shows a notification when it finishes)."
    }
}

/** Android does not allow the microphone to start by itself after a reboot, so ask for one tap. */
object BootNotice {
    fun show(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel("ultron_boot", "ULTRON restart", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            c, 7001, c.packageManager.getLaunchIntentForPackage(c.packageName), PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            nm.notify(
                7001, NotificationCompat.Builder(c, "ultron_boot").setSmallIcon(android.R.drawable.ic_btn_speak_now)
                    .setContentTitle("ULTRON was restarted").setContentText("Tap to turn the wake word back on.")
                    .setContentIntent(open).setAutoCancel(true).build()
            )
        }
    }
}
