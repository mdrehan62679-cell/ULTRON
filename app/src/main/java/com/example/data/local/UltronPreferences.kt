package com.example.data.local

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** Language ULTRON listens in. */
enum class SpeechLanguageMode(val label: String, val localeTag: String) {
    HINDI("Hindi", "hi-IN"),
    HINGLISH("Hinglish", "hi-IN"),
    ENGLISH("English", "en-IN")
}

/** How the Smart Call Receptionist handles callers. */
enum class ReceptionistMode(val label: String) {
    SMART_SCREEN("Smart Screening"),
    TAKE_MESSAGE("Take a Message"),
    DO_NOT_DISTURB("Do Not Disturb"),
    URGENT_ONLY("Urgent Only")
}

data class UltronSettings(
    val autoSpeakReplies: Boolean = true,
    val continuousListening: Boolean = true,
    val wakeWord: String = "Ultron",
    val speechLanguage: SpeechLanguageMode = SpeechLanguageMode.HINDI,
    val preferDeepSeekForResearch: Boolean = true,
    val enableWebSearch: Boolean = true,
    val autoLearnMemories: Boolean = true,
    val receptionistMode: ReceptionistMode = ReceptionistMode.SMART_SCREEN,
    val backgroundVoiceEnabled: Boolean = false,
    val offlineMode: Boolean = false,
    // False until saved settings have been read from storage.
    val loaded: Boolean = false
)

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_settings")

class UltronPreferencesRepository(context: Context) {

    private val store = context.applicationContext.ultronDataStore

    private object Keys {
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val CONTINUOUS = booleanPreferencesKey("continuous_listening")
        val WAKE_WORD = stringPreferencesKey("wake_word")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val PREFER_DEEPSEEK = booleanPreferencesKey("prefer_deepseek")
        val WEB_SEARCH = booleanPreferencesKey("enable_web_search")
        val AUTO_LEARN = booleanPreferencesKey("auto_learn")
        val RECEPTIONIST_MODE = stringPreferencesKey("receptionist_mode")
        val BACKGROUND_VOICE = booleanPreferencesKey("background_voice")
        val OFFLINE = booleanPreferencesKey("offline_mode")
    }

    val settingsFlow: Flow<UltronSettings> = store.data.map { p ->
        val defaults = UltronSettings()
        UltronSettings(
            autoSpeakReplies = p[Keys.AUTO_SPEAK] ?: defaults.autoSpeakReplies,
            continuousListening = p[Keys.CONTINUOUS] ?: defaults.continuousListening,
            wakeWord = p[Keys.WAKE_WORD]?.takeIf { it.isNotBlank() } ?: defaults.wakeWord,
            speechLanguage = p[Keys.SPEECH_LANGUAGE]
                ?.let { name -> SpeechLanguageMode.entries.firstOrNull { it.name == name } }
                ?: defaults.speechLanguage,
            preferDeepSeekForResearch = p[Keys.PREFER_DEEPSEEK] ?: defaults.preferDeepSeekForResearch,
            enableWebSearch = p[Keys.WEB_SEARCH] ?: defaults.enableWebSearch,
            autoLearnMemories = p[Keys.AUTO_LEARN] ?: defaults.autoLearnMemories,
            receptionistMode = p[Keys.RECEPTIONIST_MODE]
                ?.let { name -> ReceptionistMode.entries.firstOrNull { it.name == name } }
                ?: defaults.receptionistMode,
            backgroundVoiceEnabled = p[Keys.BACKGROUND_VOICE] ?: defaults.backgroundVoiceEnabled,
            offlineMode = p[Keys.OFFLINE] ?: false,
            loaded = true
        )
    }

    /** ULTRON is keyless now: keys saved by older versions are erased from storage. */
    suspend fun eraseLegacyKeys() = store.edit { p ->
        p.remove(stringPreferencesKey("elevenlabs_api_key"))
        p.remove(stringPreferencesKey("gemini_api_key"))
        p.remove(stringPreferencesKey("gemini_model"))
        p.remove(stringPreferencesKey("deepseek_api_key"))
        p.remove(stringPreferencesKey("claude_api_key"))
    }

    suspend fun setAutoSpeak(enabled: Boolean) = store.edit { it[Keys.AUTO_SPEAK] = enabled }
    suspend fun setContinuousListening(enabled: Boolean) = store.edit { it[Keys.CONTINUOUS] = enabled }
    suspend fun setWakeWord(word: String) = store.edit { it[Keys.WAKE_WORD] = word.trim() }
    suspend fun setSpeechLanguage(mode: SpeechLanguageMode) = store.edit { it[Keys.SPEECH_LANGUAGE] = mode.name }
    suspend fun setPreferDeepSeek(enabled: Boolean) = store.edit { it[Keys.PREFER_DEEPSEEK] = enabled }
    suspend fun setEnableWebSearch(enabled: Boolean) = store.edit { it[Keys.WEB_SEARCH] = enabled }
    suspend fun setAutoLearn(enabled: Boolean) = store.edit { it[Keys.AUTO_LEARN] = enabled }
    suspend fun setReceptionistMode(mode: ReceptionistMode) = store.edit { it[Keys.RECEPTIONIST_MODE] = mode.name }
    suspend fun setOfflineMode(enabled: Boolean) = store.edit { it[Keys.OFFLINE] = enabled }

    suspend fun setBackgroundVoiceEnabled(enabled: Boolean) = store.edit { it[Keys.BACKGROUND_VOICE] = enabled }
}
