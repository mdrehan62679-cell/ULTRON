package com.example.agent

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * Routines: "roz subah 7 baje briefing sunao" type rules. Time-based for now — each
 * routine fires its instruction through ULTRON at the set time, every day (or weekdays).
 * Stored in ultron_routines, rescheduled after boot and after every fire.
 */
object RoutineStore {
    private const val PREFS = "ultron_routines"

    data class Routine(
        val id: Int, val hour: Int, val minute: Int, val instruction: String,
        val weekdaysOnly: Boolean, val paused: Boolean
    )

    private fun load(context: Context): JSONArray = JSONArray(
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("list", "[]").orEmpty()
    )

    private fun save(context: Context, arr: JSONArray) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("list", arr.toString()).apply()
    }

    fun list(context: Context): List<Routine> = runCatching {
        val arr = load(context)
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Routine(o.optInt("id"), o.optInt("h"), o.optInt("m"), o.optString("task"),
                o.optBoolean("wd"), o.optBoolean("paused"))
        }
    }.getOrDefault(emptyList())

    fun add(context: Context, hour: Int, minute: Int, instruction: String, weekdaysOnly: Boolean): String {
        if (instruction.isBlank()) return "ERROR: routine mein kya karna hai wo batao"
        val arr = load(context)
        val id = (arr.length() + System.currentTimeMillis() % 1000).toInt()
        arr.put(JSONObject().put("id", id).put("h", hour.coerceIn(0, 23)).put("m", minute.coerceIn(0, 59))
            .put("task", instruction.take(300)).put("wd", weekdaysOnly).put("paused", false))
        save(context, arr)
        scheduleNext(context, id)
        return "Routine set: roz${if (weekdaysOnly) " (weekdays)" else ""} ${hour}:${"%02d".format(minute)} baje — \"$instruction\"."
    }

    fun remove(context: Context, id: Int): String {
        val arr = load(context)
        val kept = JSONArray()
        var removed = false
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            if (o.optInt("id") == id) removed = true else kept.put(o)
        }
        if (!removed) return "Us id ki koi routine nahi mili."
        save(context, kept)
        pending(context, id).cancel()
        return "Routine hata di."
    }

    fun describe(context: Context): String {
        val r = list(context).filter { !it.paused }
        if (r.isEmpty()) return "Koi routine nahi. Bolo: \"roz subah 7 baje briefing sunao set karo\"."
        return r.joinToString("\n") {
            "• ${it.hour}:${"%02d".format(it.minute)}${if (it.weekdaysOnly) " (weekdays)" else ""} — ${it.instruction}"
        }
    }

    private fun pending(context: Context, id: Int) = PendingIntent.getBroadcast(
        context, 9000 + id,
        Intent(context, RoutineReceiver::class.java).setAction("com.example.ROUTINE").putExtra("id", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    fun scheduleNext(context: Context, id: Int) {
        val r = list(context).firstOrNull { it.id == id } ?: return
        if (r.paused) return
        val am = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val t = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, r.hour); set(Calendar.MINUTE, r.minute); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000) add(Calendar.DAY_OF_YEAR, 1)
            if (r.weekdaysOnly) {
                while (get(Calendar.DAY_OF_WEEK) == Calendar.SATURDAY || get(Calendar.DAY_OF_WEEK) == Calendar.SUNDAY) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }
        am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.timeInMillis, pending(context, id))
    }

    fun scheduleAll(context: Context) {
        list(context).forEach { scheduleNext(context, it.id) }
    }
}

/** Fires a routine: runs the instruction through ULTRON and notifies the result. */
class RoutineReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getIntExtra("id", -1)
        val routine = RoutineStore.list(context).firstOrNull { it.id == id } ?: return
        val pr = goAsync()
        Thread {
            try {
                val result = runCatching {
                    com.example.data.ai.KeylessAi.ask(routine.instruction, "You are ULTRON, the Boss's personal assistant. Act on this routine task briefly in Hinglish.")
                }.getOrDefault("")
                notify(context, "ULTRON Routine", result.ifBlank { "Routine chal gayi, par free brain se jawab nahi aaya." })
            } catch (_: Throwable) {
            } finally {
                RoutineStore.scheduleNext(context, id)
                pr.finish()
            }
        }.start()
    }

    private fun notify(context: Context, title: String, text: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(android.app.NotificationChannel("ultron_routines", "ULTRON Routines", android.app.NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName),
            PendingIntent.FLAG_IMMUTABLE
        )
        runCatching {
            androidx.core.app.NotificationCompat.Builder(context, "ultron_routines")
                .setContentTitle(title).setContentText(text.take(180)).setStyle(
                    androidx.core.app.NotificationCompat.BigTextStyle().bigText(text)
                )
                .setSmallIcon(android.R.drawable.ic_dialog_info).setAutoCancel(true).setContentIntent(open)
                .build().let { nm.notify(9100 + (title.hashCode() and 0x3FF), it) }
        }
    }
}
