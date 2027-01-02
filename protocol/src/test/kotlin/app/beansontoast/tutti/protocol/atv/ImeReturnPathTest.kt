package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteEditInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeBatchEdit
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeObject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeShowRequest
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteTextFieldStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Seam tests across `InputView`'s tvVersion sync, [TypeDebounce], and [RemoteSession]:
 * verifies that our own debounced flushes, late echoes, follow-up show requests, and normalized
 * TV reports never snap the phone's text field back, while genuine TV-side edits still come through.
 */
class ImeReturnPathTest {
    private val session = RemoteSession()

    private fun batchEdit(text: String, ime: Int = 7, field: Int = 3) = RemoteMessage(
        remote_ime_batch_edit = RemoteImeBatchEdit(
            ime_counter = ime,
            field_counter = field,
            edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(text.length, text.length, text))),
        ),
    )

    private fun showRequest(text: String, field: Int = 3, label: String = "Search") = RemoteMessage(
        remote_ime_show_request = RemoteImeShowRequest(
            remote_text_field_status = RemoteTextFieldStatus(
                counter_field = field,
                value_ = text,
                start = text.length,
                end = text.length,
                label = label,
            ),
        ),
    )

    private fun keyInject(text: String, ime: Int = 7, field: Int = 3, label: String = "Search") = RemoteMessage(
        remote_ime_key_inject = RemoteImeKeyInject(
            app_info = RemoteAppInfo(counter = ime, app_package = "com.example.tv"),
            text_field_status = RemoteTextFieldStatus(
                counter_field = field,
                value_ = text,
                start = text.length,
                end = text.length,
                label = label,
            ),
        ),
    )

    /** Simulates InputView's tvVersion + handOvers sync together with TypeDebounce and RemoteSession. */
    private class PhoneHarness(private val session: RemoteSession) {
        val debounce = TypeDebounce(AtvRemote.TYPE_QUIET_MS)
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        var now = 0L
        var phone = ""
        var lastTvVersion = 0
        var lastShows = 0
        var handOvers = 0
        val sent = mutableListOf<RemoteMessage>()

        fun type(text: String, at: Long = now) {
            now = at
            phone = text
            debounce.typed(text, now)?.let { sendNow(it) }
        }

        fun advanceTo(at: Long) {
            now = at
            debounce.due(now)?.let { sendNow(it) }
            syncUi()
        }

        fun receive(message: RemoteMessage, at: Long = now) {
            now = at
            if (debounce.holding && (message.remote_ime_show_request != null || message.remote_ime_key_inject != null)) {
                val after = session.reduce(state, message, now, holding = true).state
                if (after.imeShows != state.imeShows || after.currentApp != state.currentApp || (state.ime != null && after.ime == null)) {
                    debounce.flush()?.let { sendNow(it) }
                }
            }
            val step = session.reduce(state, message, now, holding = debounce.holding)
            state = step.state
            sent += step.replies
            syncUi()
        }

        private fun sendNow(text: String) {
            val step = session.type(state, text, now)
            state = step.state
            sent += step.messages
            syncUi()
        }

        /** Mirrors InputView: adopts state.ime.text only on tvVersion or handOver changes. */
        private fun syncUi() {
            if (state.imeShows != lastShows) {
                if (lastShows > 0 && state.ime != null) {
                    handOvers++
                    phone = state.ime!!.text
                }
                lastShows = state.imeShows
            }
            if (state.imeTvVersion != lastTvVersion) {
                lastTvVersion = state.imeTvVersion
                state.ime?.let { phone = it.text }
            }
        }
    }

    @Test
    fun `our own debounced flush never snaps back a space, backspace or clear typed right after`() {
        val h = PhoneHarness(session)
        h.receive(keyInject(""), at = 0)
        h.receive(showRequest(""), at = 10)
        assertEquals("", h.phone)

        h.type("bon", at = 100)
        // Flush fires at 600 ms -> state.ime.text moves "" -> "bon", tvVersion must stay unchanged.
        val versionBeforeFlush = h.state.imeTvVersion
        h.advanceTo(600)
        assertEquals("bon", h.state.ime?.text)
        assertEquals(versionBeforeFlush, h.state.imeTvVersion)

        // User types a space, then backspaces, then clears: phone never snaps back.
        h.type("bon ", at = 610)
        assertEquals("bon ", h.phone)
        h.receive(batchEdit("bon"), at = 650)
        assertEquals("bon ", h.phone, "echo of previous burst during debounce must not erase the space")

        h.type("bo", at = 700)
        h.advanceTo(1_200)
        assertEquals("bo", h.phone)
        assertEquals("bo", h.state.ime?.text)

        h.type("", at = 1_210)
        h.receive(batchEdit("bo"), at = 1_250)
        assertEquals("", h.phone, "echo of 'bo' after Clear must not restore cleared text")
    }

    @Test
    fun `tv echo arriving during debounce window never overwrites phone text`() {
        val h = PhoneHarness(session)
        h.receive(keyInject(""), at = 0)
        h.type("bat", at = 50)
        h.advanceTo(550)
        // First echo pops "bat" from imeEchoes.
        h.receive(batchEdit("bat", field = 4), at = 600)
        assertTrue(h.state.imeEchoes.isEmpty())

        // User starts typing the next word (held in debounce).
        h.type("batman", at = 700)
        assertTrue(h.debounce.holding)

        // Late or duplicate TV report arrives while debounce is holding.
        h.receive(batchEdit("ba", field = 4), at = 800)
        assertEquals("batman", h.phone)
        assertEquals(0, h.handOvers)

        h.advanceTo(1_200)
        assertEquals("batman", h.state.ime?.text)
        assertEquals("batman", h.phone)
    }

    @Test
    fun `follow-up show request or key inject after batch edit does not reset field or trigger hand-over`() {
        val h = PhoneHarness(session)
        h.receive(keyInject("", field = 3), at = 0)
        h.receive(showRequest("", field = 3), at = 10)
        val initialShows = h.state.imeShows

        h.type("hello", at = 100)
        h.advanceTo(600)
        // TV echoes via batch edit (popping imeEchoes), then re-announces the field with bumped counter.
        h.receive(batchEdit("hello", field = 4), at = 650)
        assertTrue(h.state.imeEchoes.isEmpty())

        // User starts typing more before the follow-up show request arrives.
        h.type("hello w", at = 700)
        h.receive(showRequest("hello", field = 4), at = 720)
        assertEquals(initialShows, h.state.imeShows, "follow-up show request is the same field")
        assertEquals(0, h.handOvers, "must not fire hand-over haptic or reset phone text")
        assertEquals("hello w", h.phone)
        assertTrue(h.state.imeAnswered, "field state must not be wiped by fieldGone()")

        // Same for a follow-up key inject carrying our text with a bumped field counter.
        h.receive(keyInject("hello", field = 5), at = 740)
        assertEquals(initialShows, h.state.imeShows)
        assertEquals(0, h.handOvers)
        assertEquals("hello w", h.phone)

        // A genuinely new field (different counter, empty text) still hands over cleanly.
        h.receive(showRequest("", field = 6, label = "Password"), at = 900)
        assertEquals(initialShows + 1, h.state.imeShows)
        assertEquals(1, h.handOvers)
        assertEquals("", h.phone)
    }

    @Test
    fun `normalized tv echo settles imeSentAt so enter does not stall and stalled does not resend`() {
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyInject("")).state
        state = session.type(state, "hello ", now = 100).state
        assertEquals(100L, state.imeSentAt)

        // TV trims the trailing space when echoing back.
        state = session.reduce(state, batchEdit("hello", field = 4), now = 200).state
        assertNull(state.imeSentAt, "normalized echo answered the edit: no stall or Enter block")
        assertEquals("hello ", state.ime?.text, "phone keeps its trailing space")
        assertTrue(session.settle(state, now = 10_000).messages.isEmpty(), "no ghost resend after ACK_MS")
    }

    @Test
    fun `genuine tv-side change when phone is idle still updates phone via imeTvVersion`() {
        val h = PhoneHarness(session)
        h.receive(keyInject(""), at = 0)
        h.type("arte", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("arte", field = 4), at = 650)
        val versionAfterEcho = h.state.imeTvVersion

        // User picks an autocomplete suggestion on the TV while the phone is idle.
        h.receive(batchEdit("arte concert", field = 5), at = 1_500)
        assertEquals(versionAfterEcho + 1, h.state.imeTvVersion)
        assertEquals("arte concert", h.phone)
    }

    @Test
    fun `settleDelayMs wakes at RESEND_MS when alternate counters differ, not ACK_MS`() {
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        state = session.reduce(
            state,
            RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(counter = 5, app_package = "com.example.tv"))),
        ).state
        // TV reports a field edit with live counter 7.
        state = session.reduce(state, batchEdit("a", ime = 7, field = 3), now = 100).state
        // Phone types with stale own counter 5 while echoImeCounter is 7.
        state = session.type(state, "ab", now = 200).state
        assertEquals(RemoteSession.RESEND_MS, RemoteSession.settleDelayMs(state))
    }

    @Test
    fun `pure deletion on an insert tv does not leave a duplicate entry in imeEchoes`() {
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyInject("batman")).state
        state = state.copy(imeStyle = ImeStyle.INSERT)
        val step = session.type(state, "bat", now = 100)
        assertEquals(3, step.messages.size)
        assertEquals(listOf("batma", "batm", "bat"), step.state.imeEchoes)
    }

    @Test
    fun `stale prefix show request with bumped counter never resets mid-word typing`() {
        val h = PhoneHarness(session)
        h.receive(keyInject("", field = 3), at = 0)
        h.receive(showRequest("", field = 3), at = 10)
        val initialShows = h.state.imeShows

        h.type("loups ga", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("loups ga", field = 4), at = 650)

        // User continues typing "loups garous" and flushes; TV answers "loups garous", then a
        // delayed show_request with a bumped field counter carries the earlier prefix "loups ga".
        h.type("loups garous", at = 700)
        h.advanceTo(1_200)
        h.receive(batchEdit("loups garous", field = 5), at = 1_250)
        h.receive(showRequest("loups ga", field = 6), at = 1_300)

        assertEquals(initialShows, h.state.imeShows, "stale prefix show_request is the same field")
        assertEquals(0, h.handOvers, "must not hand over or reset phone text mid-word")
        assertEquals("loups garous", h.phone)
    }

    @Test
    fun `late duplicate prefix batch edit within grace window never snaps phone back`() {
        val h = PhoneHarness(session)
        h.receive(keyInject("", field = 3), at = 0)
        h.type("loups ga", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("loups ga", field = 4), at = 650)

        h.type("loups garous", at = 700)
        h.advanceTo(1_200)
        h.receive(batchEdit("loups garous", field = 5), at = 1_250)
        val version = h.state.imeTvVersion

        // Delayed duplicate echo of "loups ga" arrives right after typing finished.
        h.receive(batchEdit("loups ga", field = 4), at = 1_350)
        assertEquals(version, h.state.imeTvVersion, "stale prefix echo must not bump tvVersion")
        assertEquals("loups garous", h.phone)
    }

    @Test
    fun `delayed echo of pre-backspace word never snaps phone back or corrupts tvText`() {
        val h = PhoneHarness(session)
        h.state = h.state.copy(imeStyle = ImeStyle.INSERT)
        h.receive(keyInject("", field = 3), at = 0)
        h.type("loups", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("loups", field = 4), at = 650)

        // User hits Backspace -> "loup", TV confirms "loup", then sends a delayed duplicate "loups".
        h.type("loup", at = 700)
        h.advanceTo(1_200)
        h.receive(batchEdit("loup", field = 5), at = 1_250)
        val version = h.state.imeTvVersion

        h.receive(batchEdit("loups", field = 4), at = 1_400)
        assertEquals(version, h.state.imeTvVersion, "pre-backspace echo must not bump tvVersion")
        assertEquals("loup", h.phone)
        assertEquals("loup", h.state.tvText, "tvText must remain accurate for subsequent INSERT deltas")
    }

    @Test
    fun `delayed echo of pre-autocorrect word via batch edit or show request never snaps phone back`() {
        val h = PhoneHarness(session)
        h.state = h.state.copy(imeStyle = ImeStyle.INSERT)
        h.receive(keyInject("", field = 3), at = 0)
        h.receive(showRequest("", field = 3), at = 10)
        val initialShows = h.state.imeShows

        h.type("lpups", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("lpups", field = 4), at = 650)

        // Gboard autocorrects "lpups" -> "loups".
        h.type("loups", at = 700)
        h.advanceTo(1_200)
        h.receive(batchEdit("loups", field = 5), at = 1_250)
        val version = h.state.imeTvVersion

        // Stale echo of "lpups" arrives both as a batch edit and as a follow-up show_request.
        h.receive(batchEdit("lpups", field = 4), at = 1_400)
        h.receive(showRequest("lpups", field = 6), at = 1_450)
        assertEquals(initialShows, h.state.imeShows)
        assertEquals(version, h.state.imeTvVersion)
        assertEquals("loups", h.phone)
        assertEquals("loups", h.state.tvText)
    }

    @Test
    fun `trailing-space trimmed echo drains imeEchoes cleanly and keeps phone space`() {
        val h = PhoneHarness(session)
        h.state = h.state.copy(imeStyle = ImeStyle.INSERT)
        h.receive(keyInject("", field = 3), at = 0)
        h.type("loups ", at = 100)
        h.advanceTo(600)
        val version = h.state.imeTvVersion

        // TV trims the trailing space when echoing.
        h.receive(batchEdit("loups", field = 4), at = 650)
        assertEquals(version, h.state.imeTvVersion)
        assertEquals("loups ", h.phone)
        assertTrue(h.state.imeEchoes.isEmpty(), "normalized echo must drain imeEchoes cleanly")
    }

    @Test
    fun `late echo of trial before never cancels trial or snaps phone back`() {
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyInject("loups")).state
        state = session.type(state, "loups garous", now = 100).state
        assertTrue(state.imeTrial != null)
        // Simulate imeEchoes drained while trial is still awaiting verdict, and a late "loups" arrives.
        state = state.copy(imeEchoes = emptyList())
        val version = state.imeTvVersion

        val after = session.reduce(state, batchEdit("loups", field = 4), now = 200).state
        assertEquals(version, after.imeTvVersion)
        assertEquals("loups garous", after.ime?.text)
        assertTrue(after.imeTrial != null, "late echo of trial.before must keep trial alive")
    }

    @Test
    fun `pre-seeded INSERT style sends only delta on second word with zero trial or deletes`() {
        val h = PhoneHarness(session)
        h.state = h.state.copy(imeStyle = ImeStyle.INSERT)
        h.receive(keyInject("", field = 3), at = 0)

        h.type("loups", at = 100)
        h.advanceTo(600)
        h.receive(batchEdit("loups", field = 4), at = 650)
        h.sent.clear()

        // Second word after pause: sends ONLY " garous" (no whole-string trial, no DEL keys).
        h.type("loups garous", at = 700)
        h.advanceTo(1_200)
        assertNull(h.state.imeTrial)
        assertEquals(1, h.sent.size)
        assertEquals(
            " garous",
            h.sent.single().remote_ime_batch_edit?.edit_info?.single()?.text_field_status?.value_,
        )
    }
}


