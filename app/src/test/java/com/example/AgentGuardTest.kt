package com.example

import com.example.v6.AgentGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentGuardTest {
    @Test fun noFailureNoNote() {
        assertNull(AgentGuard.failureNote(listOf("open_app → Opened YouTube", "set_alarm → Alarm set")))
    }

    @Test fun failedToolsAreNamedOnce() {
        val actions = listOf("make_call → ERROR: no permission", "open_app → ok", "make_call → ERROR: no permission")
        assertEquals(listOf("make_call"), AgentGuard.failedTools(actions))
        val note = AgentGuard.failureNote(actions)
        assertNotNull(note)
        assertTrue(note!!.contains("make_call"))
    }

    @Test fun limitMessageNeverSaysDone() {
        val msg = AgentGuard.limitMessage(List(12) { "research → text" })
        assertTrue(msg.contains("12"))
        assertTrue(msg.contains("Resume task"))
        assertTrue(!msg.contains("Ho gaya"))
    }

    @Test fun limitMessageWithoutActionsIsHonest() {
        assertTrue(AgentGuard.limitMessage(emptyList()).contains("nahi"))
    }
}
