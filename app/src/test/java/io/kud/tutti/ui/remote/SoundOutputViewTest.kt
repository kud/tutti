package io.kud.tutti.ui.remote

import io.kud.tutti.controller.Link
import io.kud.tutti.controller.Links
import io.kud.tutti.controller.TuttiUiState
import io.kud.tutti.controller.TvLevel
import io.kud.tutti.controller.TvState
import io.kud.tutti.platform.data.AppPrefs
import io.kud.tutti.platform.data.BarDevice
import io.kud.tutti.platform.data.Devices
import io.kud.tutti.platform.data.TvDevice
import io.kud.tutti.protocol.atv.RemoteState
import io.kud.tutti.protocol.bravia.BraviaService
import io.kud.tutti.protocol.bravia.Capabilities
import io.kud.tutti.protocol.bravia.MethodInfo
import io.kud.tutti.protocol.sound.SoundOutput
import io.kud.tutti.protocol.theatre.TheatreFeature
import io.kud.tutti.protocol.theatre.TheatreState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SoundOutputViewTest {
    private fun caps(vararg names: String) = Capabilities(mapOf(BraviaService.AUDIO to names.map { MethodInfo(it, "1.1") }), "test")

    private val readable = caps("getSoundSettings", "setSoundSettings")
    private val room = TuttiUiState(
        devices = Devices(tv = TvDevice(name = "TV", host = "192.168.0.10"), bar = BarDevice(name = "Bar", host = "192.168.0.11")),
        links = Links(tv = Link.ONLINE, rest = Link.ONLINE, bar = Link.ONLINE),
        remote = RemoteState(ready = true, powered = true),
        pskSet = true,
        tv = TvState(capabilities = readable, soundOutput = "audioSystem"),
        bar = TheatreState(connected = true, confirmed = mapOf(TheatreFeature.VOLUME.key to "12", TheatreFeature.MUTE.key to "off")),
        volume = 12,
        volumeCap = 20,
    )

    @Test
    fun `the TV's word is ticked`() {
        assertEquals(SoundOutputView.Ready(SoundOutput.BAR), soundOutputView(room))
        assertEquals(SoundOutputView.Ready(SoundOutput.TV), soundOutputView(room.copy(tv = room.tv.copy(soundOutput = "speaker"))))
    }

    @Test
    fun `a tap ticks at once, and the tick goes back with the ask`() {
        val asked = room.copy(tv = room.tv.copy(soundOutputAsked = "speaker"))
        assertEquals(SoundOutputView.Ready(SoundOutput.TV, asked = true), soundOutputView(asked))
        assertEquals(SoundOutputView.Ready(SoundOutput.BAR), soundOutputView(asked.copy(tv = asked.tv.copy(soundOutputAsked = null))))
    }

    @Test
    fun `a TV that can't say has nothing ticked, only the last choice in words`() {
        val mute = room.copy(tv = TvState(capabilities = caps("setSoundSettings")), prefs = AppPrefs(tvSoundOutput = "speaker"))
        assertEquals(SoundOutputView.Ready(null, unreported = true, last = SoundOutput.TV), soundOutputView(mute))
    }

    @Test
    fun `another output is named, never passed off as one of the two`() {
        assertEquals(SoundOutputView.Ready(null, other = "speaker_hdmi"), soundOutputView(room.copy(tv = room.tv.copy(soundOutput = "speaker_hdmi"))))
    }

    @Test
    fun `hidden, to set up, or down, each for its own reason`() {
        assertEquals(SoundOutputView.Hidden, soundOutputView(room.copy(devices = room.devices.copy(bar = null))))
        assertEquals(SoundOutputView.Hidden, soundOutputView(room.copy(tv = TvState(capabilities = caps("getSoundSettings")))))
        assertEquals(SoundOutputView.SetUp, soundOutputView(room.copy(pskSet = false)))
        assertEquals(SoundOutputView.SetUp, soundOutputView(room.copy(tv = room.tv.copy(pskRefused = true))))
        assertEquals(SoundOutputView.Down(asleep = true), soundOutputView(room.copy(remote = RemoteState(powered = false))))
        assertEquals(SoundOutputView.Down(asleep = false), soundOutputView(room.copy(links = room.links.copy(rest = Link.UNREACHABLE))))
    }

    @Test
    fun `the rail shows the device that plays, and keeps the bar's limits off the TV`() {
        val bar = room.rail
        assertFalse(bar.onTv)
        assertEquals(12, bar.shown)
        assertEquals(20, bar.cap)

        val tv = room.copy(soundOnTv = true, tvLevel = TvLevel(31, 100, muted = true)).rail
        assertTrue(tv.onTv)
        assertEquals(31, tv.shown)
        assertNull(tv.cap)
        assertNull(tv.guardLine)
        assertTrue(tv.muted)
    }

    @Test
    fun `the last choice alone is not taken for the TV's word`() {
        val remembered = room.copy(soundOnTv = true, tv = TvState(capabilities = caps("setSoundSettings")), prefs = AppPrefs(tvSoundOutput = "speaker"))
        assertFalse(remembered.soundOnTvCertain)
        assertTrue(remembered.copy(tvLevel = TvLevel(31, 100, muted = false)).soundOnTvCertain)
        assertTrue(room.copy(soundOnTv = true, tv = room.tv.copy(soundOutput = "speaker")).soundOnTvCertain)
    }

    @Test
    fun `a TV with no level still steps, and never shows the bar's`() {
        val rail = room.copy(soundOnTv = true, tvLevel = null).rail
        assertFalse(rail.live)
        assertTrue(rail.canStep)
        assertNull(rail.shown)
        assertFalse(room.copy(soundOnTv = true, tvLevel = null, links = Links(bar = Link.ONLINE)).rail.canStep)
    }
}
