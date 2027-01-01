package io.kud.tutti.protocol.sound

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SoundRouteTest {
    private fun onTv(terminal: String?, bar: Boolean = true, tv: Boolean = true, powered: Boolean? = true, own: Boolean = false) =
        SoundRoute.volumeOnTv(terminal, bar, tv, powered, own)

    @Test fun `the volume follows the TV's speakers, and nothing else moves it off the bar`() {
        assertTrue(onTv("speaker"))
        for (other in listOf("audioSystem", "hdmi", "speaker_hdmi", "something", null)) assertFalse(onTv(other), "$other")
        assertFalse(onTv("speaker", bar = false))
        assertFalse(onTv("speaker", tv = false))
    }

    @Test fun `a TV that is off leaves the volume to the bar`() {
        assertFalse(onTv("speaker", powered = false))
        assertFalse(onTv("speaker", powered = false, own = true))
    }

    @Test fun `a TV out of reach keeps it, unless the bar plays by itself`() {
        assertTrue(onTv("speaker", powered = null))
        assertFalse(onTv("speaker", powered = null, own = true))
        assertTrue(onTv("speaker", powered = true, own = true))
    }

    @Test fun `the bar never comes back louder than it was, nor above the cap`() {
        assertEquals(12, SoundRoute.returnLevel(now = 40, left = 12, cap = null))
        assertEquals(10, SoundRoute.returnLevel(now = 40, left = 12, cap = 10))
        assertEquals(20, SoundRoute.returnLevel(now = 40, left = null, cap = 20))
        assertNull(SoundRoute.returnLevel(now = 12, left = 12, cap = null))
        assertNull(SoundRoute.returnLevel(now = 5, left = 12, cap = 20))
        assertNull(SoundRoute.returnLevel(now = null, left = 12, cap = 20))
        assertNull(SoundRoute.returnLevel(now = 40, left = null, cap = null))
    }

    @Test fun `only the two offered outputs have a name here`() {
        assertEquals(SoundOutput.TV, SoundOutput.of("speaker"))
        assertEquals(SoundOutput.BAR, SoundOutput.of("audioSystem"))
        assertNull(SoundOutput.of("speaker_hdmi"))
        assertNull(SoundOutput.of(null))
    }

    @Test fun `a TV step stays on its scale`() {
        assertEquals(11, SoundRoute.tvStep(10, 1, 100))
        assertNull(SoundRoute.tvStep(100, 1, 100))
        assertNull(SoundRoute.tvStep(0, -1, 100))
    }
}
