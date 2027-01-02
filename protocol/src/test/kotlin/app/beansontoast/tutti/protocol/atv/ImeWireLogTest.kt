package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteSetVolumeLevel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ImeWireLogTest {
    @Test
    fun `an edit is logged with its counters and length, never its text`() {
        val log = ImeWireLog()
        log.sent(RemoteMessages.text("secret", 7, 3), at = 1_000)
        val line = log.lines().single()
        assertEquals("+0ms tx edit ime=7 field=3 len=6 caret=6/6", line)
        assertFalse("secret" in line)
    }

    @Test
    fun `a frame from the tv carries what tutti will use next, and other frames stay out`() {
        val log = ImeWireLog()
        log.received(RemoteMessage(remote_set_volume_level = RemoteSetVolumeLevel(volume_level = 3)), RemoteState(), at = 0)
        assertTrue(log.lines().isEmpty())
        log.received(RemoteMessages.text("ab", 9, 4), RemoteState(imeCounter = 9, fieldCounter = 4, imeSession = true), at = 250)
        assertEquals("+0ms rx edit ime=9 field=4 len=2 caret=2/2 → use ime=9 field=4 session", log.lines().single())
    }

    @Test
    fun `the ring keeps the newest frames`() {
        val log = ImeWireLog(capacity = 2)
        repeat(3) { log.sent(RemoteMessages.key(V2Key.DEL)!!, at = it * 10L) }
        assertEquals(listOf("+10ms tx key ${V2Key.DEL} SHORT", "+20ms tx key ${V2Key.DEL} SHORT"), log.lines())
    }
}
