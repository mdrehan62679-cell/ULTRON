package com.example

import com.example.agent.Conversation
import com.example.power.BatteryBrain
import com.example.power.PowerMode
import com.example.power.PowerProfile
import com.example.power.PowerSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V6BehaviourTest {
    private val healthy = PowerSnapshot(percent = 80, charging = false, batterySaver = false, overheating = false)

    @Test fun autoFollowsBattery() {
        assertEquals(PowerProfile.BALANCED, BatteryBrain.decide(PowerMode.AUTO, healthy))
        assertEquals(PowerProfile.ULTRA_ECO, BatteryBrain.decide(PowerMode.AUTO, healthy.copy(percent = 20)))
        assertEquals(PowerProfile.ULTRA_ECO, BatteryBrain.decide(PowerMode.AUTO, healthy.copy(batterySaver = true)))
        assertEquals(PowerProfile.BALANCED, BatteryBrain.decide(PowerMode.AUTO, healthy.copy(percent = 10, charging = true)))
    }

    @Test fun overheatingAlwaysWins() {
        assertEquals(PowerProfile.ULTRA_ECO, BatteryBrain.decide(PowerMode.BALANCED, healthy.copy(overheating = true)))
    }

    @Test fun ecoStopsMicOnlyWithScreenOffAndUnplugged() {
        assertFalse(BatteryBrain.wakeMicAllowed(PowerProfile.ULTRA_ECO, screenOn = false, charging = false))
        assertTrue(BatteryBrain.wakeMicAllowed(PowerProfile.ULTRA_ECO, screenOn = true, charging = false))
        assertTrue(BatteryBrain.wakeMicAllowed(PowerProfile.ULTRA_ECO, screenOn = false, charging = true))
        assertTrue(BatteryBrain.wakeMicAllowed(PowerProfile.BALANCED, screenOn = false, charging = false))
    }

    @Test fun onlyAWholeUtteranceEndsTheSession() {
        assertTrue(Conversation.isEndPhrase("Bas."))
        assertTrue(Conversation.isEndPhrase("Ultron stop"))
        assertTrue(Conversation.isEndPhrase("बंद करो"))
        assertFalse(Conversation.isEndPhrase("gaana band karo"))
        assertFalse(Conversation.isEndPhrase(""))
    }

    @Test fun greetingsAreExact() {
        assertEquals("Assalamualaikum, Boss. ULTRON is online. How can I help you?", Conversation.GREETING)
        assertTrue(Conversation.RECEPTIONIST_GREETING.startsWith("Assalamualaikum! Rehan sir abhi busy hain."))
    }
}
