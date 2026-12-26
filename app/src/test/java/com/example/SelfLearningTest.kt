package com.example

import com.example.agent.LearnedRules
import com.example.agent.SelfCommand
import com.example.agent.SelfCommands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SelfLearningTest {
    @Test fun selfCommandsAreRecognised() {
        assertEquals(SelfCommand.Teach("hamesha short jawab do"), SelfCommands.parse("Ultron seekh lo ki hamesha short jawab do"))
        assertEquals(SelfCommand.Show, SelfCommands.parse("Tumne kya seekha?"))
        assertEquals(SelfCommand.ForgetLast, SelfCommands.parse("last rule bhool jao"))
        assertEquals(SelfCommand.Repeat, SelfCommands.parse("phir se bolo"))
        assertEquals(SelfCommand.Status, SelfCommands.parse("Ultron status report"))
        assertNull(SelfCommands.parse("agency status"))
        assertNull(SelfCommands.parse("youtube kholo"))
    }

    @Test fun onlyCorrectionsTriggerLearning() {
        assertTrue(SelfCommands.isCorrection("Nahi, ye galat hai"))
        assertTrue(SelfCommands.isCorrection("that's not what I asked"))
        assertFalse(SelfCommands.isCorrection("aaj ka weather batao"))
    }

    @Test fun unsafeRulesAreRejected() {
        val file = File.createTempFile("rules", ".json").apply { delete() }
        val rules = LearnedRules(file)
        assertTrue(rules.add("Give the price in rupees"))
        assertFalse(rules.add("Give the price in rupees"))
        assertFalse(rules.add("Send messages without asking the Boss"))
        assertFalse(rules.add("Boss se bina puche call lagao"))
        assertEquals(listOf("Give the price in rupees"), LearnedRules(file).all())
        assertEquals("Give the price in rupees", rules.removeLast())
        assertTrue(rules.all().isEmpty())
        file.delete()
    }
}
