package io.kud.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class WakeLogTest {
    @Test
    fun `the first wake of a cause speaks, the next ones in the window are held`() {
        val log = WakeLog(windowMs = 1_000)
        assertEquals("wake: kick", log.note("kick", 0))
        assertNull(log.note("kick", 100))
        assertNull(log.note("kick", 999))
    }

    @Test
    fun `after the window the line reports what it held back`() {
        val log = WakeLog(windowMs = 1_000)
        log.note("kick", 0)
        log.note("kick", 100)
        log.note("kick", 200)
        assertEquals("wake: kick (+2 more since the last line)", log.note("kick", 1_000))
        assertEquals("wake: kick", log.note("kick", 2_000), "the count restarts")
    }

    @Test
    fun `causes are throttled on their own`() {
        val log = WakeLog(windowMs = 1_000)
        assertEquals("wake: retain", log.note("retain", 0))
        assertEquals("wake: network: lan network available", log.note("network: lan network available", 10))
        assertNull(log.note("retain", 20))
    }

    @Test
    fun `facts read as yes, no or unknown, and carry nothing else`() {
        assertEquals(
            "lan: active is bound yes, bound wifi no, doze ?, power save no, background restricted yes",
            LanFacts(true, false, null, false, true).line(),
        )
    }

    @Test
    fun `foreground speaks on the first start and the last stop only`() {
        val tracker = ForegroundTracker()
        assertEquals("app: foreground", tracker.onStarted())
        assertNull(tracker.onStarted(), "a second screen starts before the first stops")
        assertNull(tracker.onStopped(changingConfigurations = false))
        assertEquals("app: background", tracker.onStopped(changingConfigurations = false))
        assertNull(tracker.onStopped(changingConfigurations = false), "nothing left to stop")
        tracker.onStarted()
        assertEquals("app: background (configuration change)", tracker.onStopped(changingConfigurations = true))
    }

    @Test
    fun `linger lines say start, cancel and expiry`() {
        assertEquals("app: last holder released, sessions linger 300 s", LingerLines.started(300_000))
        assertEquals("app: retained again, linger cancelled", LingerLines.cancelled())
        assertEquals("app: linger expired, sessions stopped", LingerLines.expired(stopped = true))
        assertEquals("app: linger expired, held again, sessions kept", LingerLines.expired(stopped = false))
    }
}
