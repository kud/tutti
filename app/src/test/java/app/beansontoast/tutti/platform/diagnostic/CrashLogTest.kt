package app.beansontoast.tutti.platform.diagnostic

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CrashLogTest {
    @Test
    fun `a trace that cannot be scrubbed is never shown raw`() {
        assertEquals(CrashLog.UNSCRUBBED, CrashLog.scrubbed("secret 192.168.1.20") { throw IllegalStateException("redact broke") })
        assertEquals("ok", CrashLog.scrubbed("raw") { "ok" })
    }

    // ApplicationExitInfo.REASON_SIGNALED = 2, REASON_CRASH = 4; importance 100 foreground, 300 service, 400 cached.
    @Test
    fun `a background SIGKILL is the system reclaiming memory, not a crash`() {
        assertTrue(CrashLog.isReclaim(reason = 2, status = 9, importance = 400))
        assertTrue(CrashLog.isReclaim(reason = 2, status = 9, importance = 300))
    }

    @Test
    fun `a SIGKILL on screen, another signal or a real crash is still reported`() {
        assertFalse(CrashLog.isReclaim(reason = 2, status = 9, importance = 100))
        assertFalse(CrashLog.isReclaim(reason = 2, status = 11, importance = 400))
        assertFalse(CrashLog.isReclaim(reason = 4, status = 9, importance = 400))
    }
}
