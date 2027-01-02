package app.beansontoast.tutti.ui.remote

import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.Links
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.controller.TvLevel
import app.beansontoast.tutti.controller.TvState
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.TvDevice
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.bravia.BraviaService
import app.beansontoast.tutti.protocol.bravia.Capabilities
import app.beansontoast.tutti.protocol.bravia.MethodInfo
import app.beansontoast.tutti.protocol.sound.SoundOutput
import app.beansontoast.tutti.protocol.sound.SoundVerdict
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState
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

    private fun knows(output: SoundOutput) = room.copy(sound = SoundVerdict(output, sure = true), soundSure = true, soundOnTv = output == SoundOutput.TV)

    @Test
    fun `a known output is ticked`() {
        assertEquals(SoundOutputView.Ready(SoundOutput.BAR), soundOutputView(knows(SoundOutput.BAR)))
        assertEquals(SoundOutputView.Ready(SoundOutput.TV), soundOutputView(knows(SoundOutput.TV)))
    }

    @Test
    fun `a tap ticks at once, and the tick goes back with the ask`() {
        val asked = knows(SoundOutput.BAR).let { it.copy(tv = it.tv.copy(soundOutputAsked = "speaker")) }
        assertEquals(SoundOutputView.Ready(SoundOutput.TV, asked = true), soundOutputView(asked))
        assertEquals(SoundOutputView.Ready(SoundOutput.BAR), soundOutputView(asked.copy(tv = asked.tv.copy(soundOutputAsked = null))))
    }

    @Test
    fun `a TV that takes the setting and can't say has nothing ticked, only the last choice in words`() {
        assertEquals(
            SoundOutputView.Ready(null, unreported = true, last = SoundOutput.TV),
            soundOutputView(room.copy(sound = SoundVerdict(SoundOutput.TV))),
        )
    }

    @Test
    fun `another output is named, never passed off as one of the two`() {
        assertEquals(SoundOutputView.Ready(null, other = "speaker_hdmi"), soundOutputView(room.copy(sound = SoundVerdict(null, sure = true, other = "speaker_hdmi"))))
    }

    @Test
    fun `a TV that can't be told still lets him say what the volume drives`() {
        val said = SoundOutputView.Ready(SoundOutput.TV, unreported = true, last = SoundOutput.TV, local = true)
        val unsure = room.copy(sound = SoundVerdict(SoundOutput.TV))
        assertEquals(said, soundOutputView(unsure.copy(pskSet = false, links = unsure.links.copy(rest = Link.ABSENT))))
        assertEquals(said, soundOutputView(unsure.copy(links = unsure.links.copy(rest = Link.UNREACHABLE))))
        assertEquals(said, soundOutputView(unsure.copy(tv = unsure.tv.copy(pskRefused = true))))
        assertEquals(said, soundOutputView(unsure.copy(tv = TvState(capabilities = caps("getSoundSettings")))))
    }

    @Test
    fun `hidden without both devices, down with the TV off`() {
        assertEquals(SoundOutputView.Hidden, soundOutputView(room.copy(devices = room.devices.copy(bar = null))))
        assertEquals(SoundOutputView.Asleep, soundOutputView(room.copy(remote = RemoteState(powered = false))))
    }

    @Test
    fun `the rail names a device only with two to tell apart, and says when it isn't sure`() {
        assertEquals(true, knows(SoundOutput.TV).rail.outputSure)
        assertEquals(false, room.copy(sound = SoundVerdict(SoundOutput.BAR)).rail.outputSure)
        assertNull(room.copy(devices = room.devices.copy(tv = null)).rail.outputSure)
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
    fun `the last choice alone does not lift the bar's cap`() {
        val remembered = room.copy(soundOnTv = true, sound = SoundVerdict(SoundOutput.TV))
        assertFalse(remembered.soundOnTvCertain)
        assertTrue(remembered.copy(tvLevel = TvLevel(31, 100, muted = false)).soundOnTvCertain)
        assertTrue(remembered.copy(soundSure = true).soundOnTvCertain)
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
