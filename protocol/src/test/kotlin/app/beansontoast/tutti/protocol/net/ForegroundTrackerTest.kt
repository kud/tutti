package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ForegroundTrackerTest {
    @Test
    fun `foreground speaks on the first start and the last stop only`() {
        val tracker = ForegroundTracker()
        assertEquals("app: foreground", tracker.onStarted())
        assertNull(tracker.onStarted(), "a second screen starts before the first stops")
        assertNull(tracker.onStopped(changingConfigurations = false))
        assertEquals("app: background", tracker.onStopped(changingConfigurations = false))
        assertNull(tracker.onStopped(changingConfigurations = false), "nothing left to stop")
    }

    @Test
    fun `a stop for a configuration change says so`() {
        val tracker = ForegroundTracker()
        tracker.onStarted()
        assertEquals("app: background (configuration change)", tracker.onStopped(changingConfigurations = true))
    }
}
