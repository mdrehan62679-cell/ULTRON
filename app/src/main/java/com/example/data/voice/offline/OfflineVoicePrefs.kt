package com.example.data.voice.offline

import android.content.Context

object OfflineVoicePrefs {
    private fun sp(c: Context) = c.applicationContext.getSharedPreferences("offline_voice", Context.MODE_PRIVATE)

    /** True: the on-device neural voice. False: the online voices the Boss configured. */
    fun enabled(c: Context) = sp(c).getBoolean("enabled", true)
    fun setEnabled(c: Context, on: Boolean) = sp(c).edit().putBoolean("enabled", on).apply()

    fun speaker(c: Context) = sp(c).getInt("voice_style", 6)
    fun setSpeaker(c: Context, sid: Int) = sp(c).edit().putInt("voice_style", sid).apply()

    /** Extra pitch multiplier on top of the delivery mode; below 1 is deeper. */
    fun depth(c: Context) = sp(c).getFloat("depth", 0.98f)
    fun speed(c: Context) = sp(c).getFloat("speed", 1.0f)
    fun bass(c: Context) = sp(c).getFloat("bass", 0.8f)
    fun metal(c: Context) = sp(c).getFloat("metal", 0.25f)
    fun set(c: Context, key: String, value: Float) = sp(c).edit().putFloat(key, value).apply()
}
