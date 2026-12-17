package com.example

import com.example.agent.ResearchGuard
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResearchGuardTest {
    private val evidence = "India's population was 1,428,600,000 in 2023. Literacy is 77.70 percent."

    @Test fun figuresFromSourcesAreKept() {
        val (kept, dropped) = ResearchGuard.dropUnsupported("Population 1428600000 thi, 2023 mein [1].\n- Literacy 77.7% hai [1].", evidence)
        assertEquals(0, dropped)
        assertTrue(kept.contains("1428600000") && kept.contains("77.7%"))
    }

    @Test fun madeUpFiguresAreRemoved() {
        val (kept, dropped) = ResearchGuard.dropUnsupported("Population 1428600000 hai [1]. GDP 9.4 percent badha [2].", evidence)
        assertEquals(1, dropped)
        assertFalse(kept.contains("9.4"))
        assertTrue(kept.contains("1428600000"))
    }

    @Test fun listNumbersAndCitationsAreNotFigures() {
        val (_, dropped) = ResearchGuard.dropUnsupported("12. Literacy 77.7 percent [14].\n3 main points hain.", evidence)
        assertEquals(0, dropped)
    }

    @Test fun relevantPartOfThePageIsChosen() {
        val page = listOf(
            "Welcome to our website, subscribe to the newsletter for more stories every single week.",
            "The population of India reached 1,428,600,000 people according to the 2023 estimate."
        )
        assertEquals(page[1], ResearchGuard.relevant(page, "India ki population kitni hai"))
    }

    @Test fun pageScriptsAndMenusAreRemoved() {
        val text = ResearchGuard.paragraphs("<nav>Menu</nav><script>var a=1;</script><p>Real &amp; useful line.</p>")
        assertEquals(listOf("Real & useful line."), text)
    }

    @Test fun failureIsRecognised() {
        assertTrue(ResearchGuard.failed("${ResearchGuard.FAILED}: offline"))
        assertFalse(ResearchGuard.failed("India ki population..."))
    }
}
