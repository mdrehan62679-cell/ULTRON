package com.example.data.local

import com.example.v6.SecureStore
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.data.voice.ElevenLabsVoiceEngine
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
    val selectedVoiceId: String = ElevenLabsVoiceEngine.AVAILABLE_VOICES.first().id,
    val autoSpeakReplies: Boolean = true,
    val continuousListening: Boolean = true,
    val wakeWord: String = "Ultron",
    val speechLanguage: SpeechLanguageMode = SpeechLanguageMode.HINDI,
    val preferDeepSeekForResearch: Boolean = true,
    val enableWebSearch: Boolean = true,
    val autoLearnMemories: Boolean = true,
    val receptionistMode: ReceptionistMode = ReceptionistMode.SMART_SCREEN,
    val backgroundVoiceEnabled: Boolean = false,
    // Connections entered by the user in the app (Connect screen).
    val geminiApiKey: String = "",
    val geminiModel: String = "",
    val elevenLabsApiKey: String = "",
    val deepSeekApiKey: String = "",
    val claudeApiKey: String = "",
    val offlineMode: Boolean = false,
    // False until saved settings have been read from storage.
    val loaded: Boolean = false
) {
    val hasGemini: Boolean get() = ApiKeys.isUsable(geminiApiKey)
}

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(name = "ultron_settings")

class UltronPreferencesRepository(context: Context) {

    private val store = context.applicationContext.ultronDataStore

    private object Keys {
        val VOICE_ID = stringPreferencesKey("voice_id")
        val AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        val CONTINUOUS = booleanPreferencesKey("continuous_listening")
        val WAKE_WORD = stringPreferencesKey("wake_word")
        val SPEECH_LANGUAGE = stringPreferencesKey("speech_language")
        val PREFER_DEEPSEEK = booleanPreferencesKey("prefer_deepseek")
        val WEB_SEARCH = booleanPreferencesKey("enable_web_search")
        val AUTO_LEARN = booleanPreferencesKey("auto_learn")
        val RECEPTIONIST_MODE = stringPreferencesKey("receptionist_mode")
        val BACKGROUND_VOICE = booleanPreferencesKey("background_voice")
        val GEMINI_KEY = stringPreferencesKey("gemini_api_key")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val ELEVEN_KEY = stringPreferencesKey("elevenlabs_api_key")
        val DEEPSEEK_KEY = stringPreferencesKey("deepseek_api_key")
        val CLAUDE_KEY = stringPreferencesKey("claude_api_key")
        val OFFLINE = booleanPreferencesKey("offline_mode")
    }

    val settingsFlow: Flow<UltronSettings> = store.data.map { p ->
        val defaults = UltronSettings()
        UltronSettings(
            selectedVoiceId = p[Keys.VOICE_ID] ?: defaults.selectedVoiceId,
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
            geminiApiKey = SecureStore.unseal(p[Keys.GEMINI_KEY] ?: ""),
            geminiModel = p[Keys.GEMINI_MODEL] ?: "",
            elevenLabsApiKey = SecureStore.unseal(p[Keys.ELEVEN_KEY] ?: ""),
            deepSeekApiKey = SecureStore.unseal(p[Keys.DEEPSEEK_KEY] ?: ""),
            claudeApiKey = SecureStore.unseal(p[Keys.CLAUDE_KEY] ?: ""),
            offlineMode = p[Keys.OFFLINE] ?: false,
            loaded = true
        )
    }

    /** Encrypts keys saved by older versions. */
    suspend fun sealStoredKeys() = store.edit { p ->
        listOf(Keys.GEMINI_KEY, Keys.ELEVEN_KEY, Keys.DEEPSEEK_KEY, Keys.CLAUDE_KEY).forEach { k ->
            p[k]?.let { p[k] = SecureStore.seal(it) }
        }
    }

    suspend fun setVoiceId(id: String) = store.edit { it[Keys.VOICE_ID] = id }
    suspend fun setAutoSpeak(enabled: Boolean) = store.edit { it[Keys.AUTO_SPEAK] = enabled }
    suspend fun setContinuousListening(enabled: Boolean) = store.edit { it[Keys.CONTINUOUS] = enabled }
    suspend fun setWakeWord(word: String) = store.edit { it[Keys.WAKE_WORD] = word.trim() }
    suspend fun setSpeechLanguage(mode: SpeechLanguageMode) = store.edit { it[Keys.SPEECH_LANGUAGE] = mode.name }
    suspend fun setPreferDeepSeek(enabled: Boolean) = store.edit { it[Keys.PREFER_DEEPSEEK] = enabled }
    suspend fun setEnableWebSearch(enabled: Boolean) = store.edit { it[Keys.WEB_SEARCH] = enabled }
    suspend fun setAutoLearn(enabled: Boolean) = store.edit { it[Keys.AUTO_LEARN] = enabled }
    suspend fun setReceptionistMode(mode: ReceptionistMode) = store.edit { it[Keys.RECEPTIONIST_MODE] = mode.name }
    suspend fun saveConnections(
        geminiApiKey: String,
        geminiModel: String,
        elevenLabsApiKey: String,
        voiceId: String,
        deepSeekApiKey: String
    ) = store.edit {
        it[Keys.GEMINI_KEY] = SecureStore.seal(geminiApiKey.trim())
        it[Keys.GEMINI_MODEL] = geminiModel.trim()
        it[Keys.ELEVEN_KEY] = SecureStore.seal(elevenLabsApiKey.trim())
        if (voiceId.isNotBlank()) it[Keys.VOICE_ID] = voiceId.trim()
        it[Keys.DEEPSEEK_KEY] = SecureStore.seal(deepSeekApiKey.trim())
    }

    suspend fun setClaudeKey(key: String) = store.edit { it[Keys.CLAUDE_KEY] = SecureStore.seal(key.trim()) }
    suspend fun setOfflineMode(enabled: Boolean) = store.edit { it[Keys.OFFLINE] = enabled }

    suspend fun setBackgroundVoiceEnabled(enabled: Boolean) = store.edit { it[Keys.BACKGROUND_VOICE] = enabled }
}
