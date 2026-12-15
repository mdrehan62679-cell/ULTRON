package com.example

import com.example.agent.IntentParser
import com.example.agent.QuickIntent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class SimulationIntentTest {
    @Test fun opensNamedSimulation() {
        assertEquals(QuickIntent.Simulation("pendulum"), IntentParser.parse("Ultron pendulum simulation kholo"))
        assertEquals(QuickIntent.Simulation(""), IntentParser.parse("simulation lab"))
    }

    @Test fun buildRequestsGoToAi() {
        assertNotEquals(QuickIntent.Simulation(""), IntentParser.parse("traffic simulation banao"))
    }
}
