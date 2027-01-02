package app.beansontoast.tutti.protocol.net

import app.beansontoast.tutti.protocol.diagnostic.FailureReport
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class WakeLogTest {
    @Test
    fun `one line per cause per window, with the count held back`() {
        val log = WakeLog(windowMs = 30_000)
        assertEquals("wake: retain", log.note("retain", 0))
        assertEquals("wake: network", log.note("network", 100))
        assertNull(log.note("retain", 1_500))
        assertNull(log.note("retain", 29_999))
        assertEquals("wake: retain (+2 more since the last line)", log.note("retain", 30_000))
        assertEquals("wake: network", log.note("network", 60_000))
    }

    @Test
    fun `the facts read as yes, no or unknown and survive the report's scrub`() {
        val facts = LanFacts(
            bound = true,
            activeIsBound = false,
            boundHasWifi = true,
            deviceIdle = false,
            powerSave = null,
            backgroundRestricted = false,
        )
        val line = "bound yes, active is bound no, bound wifi yes, doze no, power save ?, background restricted no"
        assertEquals(line, facts.line())
        assertTrue("lan: $line" in FailureReport.render("tv remote: connect", context = listOf("lan" to facts.line())))
    }

    @Test
    fun `the pause line tells the delay in seconds`() {
        assertEquals("app: no holder for 2 s, sessions stopped", SessionLines.stopped(2_000))
    }
}
