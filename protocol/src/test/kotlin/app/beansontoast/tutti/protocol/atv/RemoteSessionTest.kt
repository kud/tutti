package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteConfigure
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteDirection
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteEditInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeBatchEdit
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeObject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeShowRequest
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteKeyCode
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.atv.proto.remote.RemotePingRequest
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteSetActive
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteSetVolumeLevel
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteStart
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteTextFieldStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class RemoteSessionTest {
    private val session = RemoteSession(ClientDeviceInfo(model = "Pixel", vendor = "Google"))

    @Test
    fun `answers the configure handshake with our features the tv also offers, as androidtvremote2 does`() {
        // A BRAVIA's usual offer (622: no PING): tutti declares the same, IME included.
        var step = session.reduce(RemoteState(), RemoteMessage(remote_configure = RemoteConfigure(code1 = 622)))
        assertTrue(step.state.ready)
        assertEquals(622, step.replies.single().remote_configure?.code1)
        assertEquals("Pixel", step.replies.single().remote_configure?.device_info?.model)
        var active = session.reduce(step.state, RemoteMessage(remote_set_active = RemoteSetActive()))
        assertEquals(622, active.replies.single().remote_set_active?.active)

        // A TV offering everything gets tutti's whole mask, PING included.
        step = session.reduce(RemoteState(), RemoteMessage(remote_configure = RemoteConfigure(code1 = 1023)))
        assertEquals(623, step.replies.single().remote_configure?.code1)
        active = session.reduce(step.state, RemoteMessage(remote_set_active = RemoteSetActive()))
        assertEquals(623, active.replies.single().remote_set_active?.active)

        // A TV offering only keys and the IME: no more than that.
        step = session.reduce(RemoteState(), RemoteMessage(remote_configure = RemoteConfigure(code1 = 2 or 4)))
        assertEquals(6, step.replies.single().remote_configure?.code1)

        // An empty configure, or set_active before any: tutti's whole mask, never nothing.
        step = session.reduce(RemoteState(), RemoteMessage(remote_configure = RemoteConfigure(code1 = 0)))
        assertEquals(623, step.replies.single().remote_configure?.code1)
        active = session.reduce(RemoteState(), RemoteMessage(remote_set_active = RemoteSetActive()))
        assertEquals(623, active.replies.single().remote_set_active?.active)
    }

    @Test
    fun `echoes pings`() {
        val step = session.reduce(RemoteState(ready = true), RemoteMessage(remote_ping_request = RemotePingRequest(val1 = 42)))
        assertEquals(42, step.replies.single().remote_ping_response?.val1)
    }

    @Test
    fun `tracks power, volume and the foreground app`() {
        var state = session.reduce(RemoteState(), RemoteMessage(remote_start = RemoteStart(started = true))).state
        state = session.reduce(state, RemoteMessage(remote_set_volume_level = RemoteSetVolumeLevel(volume_max = 100, volume_level = 12, volume_muted = false))).state
        state = session.reduce(state, RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(app_package = "com.netflix.ninja")))).state
        assertEquals(true, state.powered)
        assertEquals(TvVolume(12, 100, false), state.volume)
        assertEquals("com.netflix.ninja", state.currentApp)
    }

    @Test
    fun `ime show keeps int5 and the label for the diagnostic probe, and the probe outlives the field`() {
        val show = RemoteMessage(
            remote_ime_show_request = RemoteImeShowRequest(
                remote_text_field_status = RemoteTextFieldStatus(counter_field = 2, value_ = "x", int5 = 129, label = "Search"),
            ),
        )
        val state = session.reduce(RemoteState(ready = true, currentApp = "a"), show).state
        assertEquals(ImeProbe(129, "Search"), state.imeProbe)
        assertEquals(1, state.imeShows)
        assertEquals(1, session.reduce(state, show).state.imeShows, "re-announcing the same field counter is not a new field")
        val nextShow = RemoteMessage(
            remote_ime_show_request = RemoteImeShowRequest(
                remote_text_field_status = RemoteTextFieldStatus(counter_field = 3, value_ = "y", int5 = 129, label = "Search"),
            ),
        )
        assertEquals(2, session.reduce(state, nextShow).state.imeShows)
        val inject = RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(app_package = "b")))
        val after = session.reduce(state, inject).state
        assertNull(after.ime)
        assertEquals(129, after.imeProbe?.int5)
    }

    @Test
    fun `ime show opens the field, its counter outranks a batch edit's, and edits leave the caret after the text`() {
        val show = RemoteMessage(
            remote_ime_show_request = RemoteImeShowRequest(
                remote_text_field_status = RemoteTextFieldStatus(counter_field = 5, value_ = "", label = "Rechercher sur YouTube"),
            ),
        )
        var state = session.reduce(RemoteState(ready = true), show).state
        assertEquals("Rechercher sur YouTube", state.ime?.label)
        assertEquals(5, state.fieldCounter)

        val edit = RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = 9,
                field_counter = 6,
                edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(start = 3, end = 3, value_ = "arte"))),
            ),
        )
        state = session.reduce(state, edit).state
        assertEquals(9, state.imeCounter, "no key inject gave one: the batch edit's is the fallback")
        assertEquals(5, state.fieldCounter, "the show request's stays")
        assertEquals("arte", state.ime?.text)

        val out = RemoteMessages.text("arte concert", state.imeCounter, state.fieldCounter).remote_ime_batch_edit
        assertNotNull(out)
        assertEquals(9, out.ime_counter)
        assertEquals(12, out.edit_info.single().text_field_status?.start)
    }

    @Test
    fun `switching app closes the mirrored field`() {
        val state = RemoteState(currentApp = "a", ime = ImeField("x", "", 1, 1))
        val next = session.reduce(state, RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(app_package = "b")))).state
        assertNull(next.ime)
    }

    @Test
    fun `key builder maps codes and directions`() {
        val inject = RemoteMessages.key(V2Key.DPAD_CENTER, KeyDirection.START_LONG)?.remote_key_inject
        assertEquals(RemoteKeyCode.KEYCODE_DPAD_CENTER, inject?.key_code)
        assertEquals(RemoteDirection.START_LONG, inject?.direction)
        assertNull(RemoteMessages.key(0))
        assertNull(RemoteMessages.key(9_999))
    }

    @Test
    fun `a dropped link forgets the TV's power and volume, keeps the rest`() {
        val live = RemoteState(ready = true, powered = true, volume = TvVolume(12, 100, false), currentApp = "com.example.app")
        val down = live.disconnected()
        assertEquals(false, down.ready)
        assertNull(down.powered)
        assertNull(down.volume)
        assertNull(down.ime)
        assertEquals("com.example.app", down.currentApp)
    }
}
