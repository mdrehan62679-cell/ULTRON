package com.example

import com.example.data.voice.offline.DeliveryMode
import com.example.data.voice.offline.SpeechText
import com.example.data.voice.offline.VoiceDsp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineVoiceTest {
    @Test fun englishStaysEnglish() {
        val text = "All systems are online and ready for your command."
        assertEquals(text to "en", SpeechText.prepare(text))
    }

    @Test fun hinglishIsSpokenAsHindi() {
        val (spoken, lang) = SpeechText.prepare("Boss, aapka kaam ho gaya hai.")
        assertEquals("hi", lang)
        assertEquals("बॉस, आपका काम हो गया है.", spoken)
    }

    @Test fun devanagariIsHindi() = assertEquals("hi", SpeechText.prepare("नमस्ते").second)

    @Test fun longTextIsSplitWithoutLosingWords() {
        val text = (1..80).joinToString(" ") { "word$it" } + ". Second sentence."
        val chunks = SpeechText.chunks(text)
        assertTrue(chunks.all { it.length <= 181 })
        assertEquals(text, chunks.joinToString(" "))
    }

    @Test fun longFirstSentenceStartsAtAComma() {
        val pieces = SpeechText.quickStart(listOf("Haan Boss, main dekh raha hoon, aaj ka mausam saaf rahega aur shaam ko halki hawa chalegi."))
        assertEquals(2, pieces.size)
        assertTrue(pieces[0].endsWith(","))
    }

    @Test fun deliveryModes() {
        assertEquals(DeliveryMode.ALERT, SpeechText.modeFor("Warning: battery critical"))
        assertEquals(DeliveryMode.COMMAND, SpeechText.modeFor("Ho gaya Boss."))
        assertEquals(DeliveryMode.NORMAL, SpeechText.modeFor("Aaj mausam accha hai."))
    }

    @Test fun processingNeverClipsAndEnvelopeFollowsLoudness() {
        val loud = FloatArray(4410) { if (it % 100 < 50) 1f else -1f }
        val pcm = VoiceDsp.process(loud, 44100, 1f, 1f)
        assertEquals(loud.size, pcm.size)
        assertTrue(pcm.all { kotlin.math.abs(it.toInt()) <= 32767 })
        val env = VoiceDsp.envelope(ShortArray(100) + ShortArray(100) { 16000 }, 100)
        assertEquals(0f, env[0], 0.001f)
        assertTrue(env[1] > 0.9f)
    }
}
