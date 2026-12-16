package com.example.v6

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

/** Small on-device preferences for voice, visuals and privacy. */
object UiPrefs {
    private fun p(c: Context) = c.getSharedPreferences("ultron_v6_ui", Context.MODE_PRIVATE)

    fun reducedMotion(c: Context) = p(c).getBoolean("reduced_motion", false)
    fun setReducedMotion(c: Context, v: Boolean) = p(c).edit().putBoolean("reduced_motion", v).apply()

    fun speechRate(c: Context) = p(c).getFloat("rate", 1f)
    fun setSpeechRate(c: Context, v: Float) = p(c).edit().putFloat("rate", v).apply()

    fun volume(c: Context) = p(c).getFloat("volume", 1f)
    fun setVolume(c: Context, v: Float) = p(c).edit().putFloat("volume", v).apply()

    /** 0 low, 1 medium, 2 high. */
    fun sensitivity(c: Context) = p(c).getInt("sensitivity", 1)
    fun setSensitivity(c: Context, v: Int) = p(c).edit().putInt("sensitivity", v).apply()

    fun silenceSeconds(c: Context) = p(c).getInt("silence", 30)
    fun setSilenceSeconds(c: Context, v: Int) = p(c).edit().putInt("silence", v).apply()

    fun bargeIn(c: Context) = p(c).getBoolean("barge_in", true)
    fun setBargeIn(c: Context, v: Boolean) = p(c).edit().putBoolean("barge_in", v).apply()

    fun offlineSpeech(c: Context) = p(c).getBoolean("offline_stt", false)
    fun setOfflineSpeech(c: Context, v: Boolean) = p(c).edit().putBoolean("offline_stt", v).apply()

    fun smartPrompt(c: Context) = p(c).getBoolean("smart_prompt", true)
    fun setSmartPrompt(c: Context, v: Boolean) = p(c).edit().putBoolean("smart_prompt", v).apply()

    fun appLock(c: Context) = p(c).getBoolean("app_lock", false)
    fun setAppLock(c: Context, v: Boolean) = p(c).edit().putBoolean("app_lock", v).apply()

    fun speakPrivate(c: Context) = p(c).getBoolean("speak_private", false)
    fun setSpeakPrivate(c: Context, v: Boolean) = p(c).edit().putBoolean("speak_private", v).apply()
}

/** True while the full-screen voice mode owns the microphone. */
object VoiceSession {
    val active = MutableStateFlow(false)
}
