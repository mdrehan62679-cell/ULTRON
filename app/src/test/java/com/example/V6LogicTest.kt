package com.example

import com.example.v6.Approval
import com.example.v6.BargeInDetector
import com.example.v6.Breaker
import com.example.v6.CallPriority
import com.example.v6.ModelRank
import com.example.v6.NetGuard
import com.example.v6.NotificationRules
import com.example.v6.ResponseStyle
import com.example.v6.Secrets
import com.example.v6.Signing
import com.example.v6.VoiceEvent
import com.example.v6.VoiceMachine
import com.example.v6.VoiceState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class V6LogicTest {
    @Test fun tenTurnsWithoutAnyTap() {
        var s = VoiceMachine.next(VoiceState.IDLE, VoiceEvent.START)
        repeat(10) {
            s = VoiceMachine.next(s, VoiceEvent.HEARD)
            assertEquals(VoiceState.THINKING, s)
            s = VoiceMachine.next(s, VoiceEvent.REPLY_STARTED)
            assertEquals(VoiceState.SPEAKING, s)
            s = VoiceMachine.next(s, VoiceEvent.REPLY_FINISHED)
            assertEquals(VoiceState.LISTENING, s)
        }
    }

    @Test fun interruptPauseResumeEnd() {
        assertEquals(VoiceState.LISTENING, VoiceMachine.next(VoiceState.SPEAKING, VoiceEvent.INTERRUPT))
        assertEquals(VoiceState.PAUSED, VoiceMachine.next(VoiceState.LISTENING, VoiceEvent.SILENCE_LIMIT))
        assertEquals(VoiceState.LISTENING, VoiceMachine.next(VoiceState.PAUSED, VoiceEvent.RESUME))
        assertEquals(VoiceState.ENDED, VoiceMachine.next(VoiceState.SPEAKING, VoiceEvent.END))
        assertEquals(VoiceState.ENDED, VoiceMachine.next(VoiceState.ENDED, VoiceEvent.RESUME))
    }

    @Test fun bargeInNeedsSustainedLouderSound() {
        val d = BargeInDetector(1)
        repeat(BargeInDetector.CALIBRATION) { assertFalse(d.feed(900.0)) }
        repeat(50) { assertFalse(d.feed(1500.0)) } // ULTRON's own echo level
        repeat(BargeInDetector.SUSTAINED - 1) { assertFalse(d.feed(6000.0)) }
        assertTrue(d.feed(6000.0))
    }

    @Test fun rules() {
        assertTrue(Secrets.looksSensitive("my password is abc123"))
        assertTrue(Secrets.looksSensitive("card 4111 1111 1111 1111"))
        assertFalse(Secrets.looksSensitive("I like short answers"))
        assertEquals("CRITICAL", CallPriority.atLeast("NORMAL", "accident ho gaya, hospital aao"))
        assertEquals("HIGH", CallPriority.atLeast("HIGH", "lottery prize"))
        assertEquals("Your OTP is ••••", NotificationRules.mask("Your OTP is 4821"))
        assertNotNull(ResponseStyle.hint("isko 10 marks answer mein likho"))
        assertNull(ResponseStyle.hint("torch on karo"))
        assertTrue(Approval.isApproval("Ultron, approve laptop"))
        assertFalse(Approval.isApproval("do not approve laptop"))
    }

    @Test fun onlyHomeNetworkHosts() {
        assertTrue(NetGuard.isPrivateHost("192.168.1.5"))
        assertTrue(NetGuard.isPrivateHost("10.0.0.2"))
        assertFalse(NetGuard.isPrivateHost("8.8.8.8"))
        assertFalse(NetGuard.isPrivateHost("192.168.1.5.evil.com"))
        assertFalse(NetGuard.isPrivateHost("example.com"))
    }

    @Test fun breakerPausesThenRecovers() {
        var time = 0L
        val b = Breaker(limit = 3, pauseMs = 1000, now = { time })
        repeat(2) { b.failure("m") }
        assertTrue(b.allows("m"))
        b.failure("m")
        assertFalse(b.allows("m"))
        time = 1000
        assertTrue(b.allows("m"))
        b.failure("q", rateLimited = true)
        assertFalse(b.allows("q"))
    }

    @Test fun ranking() {
        assertFalse(ModelRank.isChatModel("whisper-large-v3"))
        assertEquals("coding", ModelRank.kindOf("kotlin bug fix karo"))
        assertTrue(ModelRank.score("qwen-coder", "coding") > ModelRank.score("llama-8b-instant", "coding"))
    }

    /** Same value the Python laptop agent computes. */
    @Test fun signatureMatchesLaptopAgent() {
        assertEquals("c3dfd0e18cd13765a82a2fd257a5727711fffe7e0dfdb741fff6ba923aef1ba7", Signing.hmac("secret", "1\nabc\n{}"))
    }
}
