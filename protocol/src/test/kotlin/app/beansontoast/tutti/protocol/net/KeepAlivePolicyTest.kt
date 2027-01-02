package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class KeepAlivePolicyTest {
    private val away = KeepAliveInputs(inFront = false, linksLive = true)

    @Test
    fun `starts only out of sight, with a usable live link and no timer`() {
        for (inFront in listOf(false, true)) for (live in listOf(false, true)) {
            for (blocked in listOf(false, true)) for (timer in listOf(false, true)) {
                val inputs = KeepAliveInputs(inFront, live, networkBlocked = blocked, sleepTimerActive = timer)
                assertEquals(!inFront && live && !blocked && !timer, KeepAlivePolicy.starts(inputs), "$inputs")
            }
        }
    }

    @Test
    fun `goes on while a link is up, then expires`() {
        assertNull(KeepAlivePolicy.ends(away))
        assertNull(KeepAlivePolicy.ends(away.copy(keptMs = KeepAlivePolicy.KEEP_MS - 1)))
        assertEquals(KeepAliveEnd.EXPIRED, KeepAlivePolicy.ends(away.copy(keptMs = KeepAlivePolicy.KEEP_MS)))
    }

    @Test
    fun `the app back in front wins over every other reason`() {
        val all = KeepAliveInputs(inFront = true, linksLive = false, allLinksDownMs = 60_000, sleepTimerActive = true, keptMs = 600_000)
        assertEquals(KeepAliveEnd.BACK_IN_FRONT, KeepAlivePolicy.ends(all))
        assertEquals(KeepAliveEnd.SLEEP_TIMER, KeepAlivePolicy.ends(all.copy(inFront = false)))
    }

    @Test
    fun `a short drop or block is ridden out, a long one ends it`() {
        val down = away.copy(linksLive = false, networkBlocked = true)
        assertNull(KeepAlivePolicy.ends(down.copy(allLinksDownMs = KeepAlivePolicy.LINKS_DOWN_MS - 1)))
        assertEquals(KeepAliveEnd.LINKS_DOWN, KeepAlivePolicy.ends(down.copy(allLinksDownMs = KeepAlivePolicy.LINKS_DOWN_MS)))
    }

    @Test
    fun `asks again at the nearest limit, where it does end`() {
        assertEquals(KeepAlivePolicy.KEEP_MS, KeepAlivePolicy.nextCheckInMs(away))
        val down = away.copy(linksLive = false, allLinksDownMs = 10_000, keptMs = 60_000)
        val wait = KeepAlivePolicy.nextCheckInMs(down)
        assertEquals(20_000, wait)
        assertEquals(KeepAliveEnd.LINKS_DOWN, KeepAlivePolicy.ends(down.copy(allLinksDownMs = 10_000 + wait, keptMs = 60_000 + wait)))
        val old = away.copy(linksLive = false, allLinksDownMs = 1_000, keptMs = KeepAlivePolicy.KEEP_MS - 5_000)
        assertEquals(5_000, KeepAlivePolicy.nextCheckInMs(old))
        assertEquals(0, KeepAlivePolicy.nextCheckInMs(old.copy(keptMs = KeepAlivePolicy.KEEP_MS + 1)))
    }

    @Test
    fun `a restart for a configuration change is still in front`() {
        val tracker = ForegroundTracker()
        assertFalse(tracker.inFront)
        tracker.onStarted()
        assertTrue(tracker.inFront)
        tracker.onStopped(changingConfigurations = true)
        assertTrue(tracker.inFront, "its replacement is on its way")
        tracker.onStarted()
        tracker.onStopped(changingConfigurations = false)
        assertFalse(tracker.inFront)
    }
}
