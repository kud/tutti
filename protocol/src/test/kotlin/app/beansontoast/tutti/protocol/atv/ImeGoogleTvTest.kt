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
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * Erwann, 2026-12-18: « il faudrait corriger le clavier sur tutti, il marche pas bien, il devrait
 * mieux marcher un peu comme dans Google Home ou Google TV ». Each test reproduces one cause
 * found in the code: the caret left before the last character, counters taken from echoes over
 * the field's own, a slow echo turning typing into a wipe and key presses, and letters held
 * back while the TV's editing style was being learnt.
 *
 * [SlowTv] is a field on a clock: it answers each edit after [SlowTv.echoMs] (a BRAVIA under
 * load), replacing or inserting, and takes an edit only with its own input-session counter.
 */
class ImeGoogleTvTest {
    private val session = RemoteSession()

    /**
     * [checksField]: the field counter must be the field's latest, which moves with each edit
     * taken (sofa-remote's model; androidtvremote2 keeps the show request's). [honoursCaret]: an
     * inserting field inserts at its caret and leaves the caret where the edit says.
     */
    private class SlowTv(
        var echoMs: Long,
        val inserts: Boolean = false,
        var text: String = "",
        val checksField: Boolean = false,
        val honoursCaret: Boolean = false,
    ) {
        val imeCounter = 7
        val fieldCounter = 3
        var field = fieldCounter
        var caret = text.length
        var silent = false
        val taken = mutableListOf<String>()
        val keys = mutableListOf<Int>()
        val refused = mutableListOf<String>()
        private val pending = mutableListOf<Pair<Long, RemoteMessage>>()

        fun receive(message: RemoteMessage, now: Long) {
            message.remote_key_inject?.let { key ->
                val code = key.key_code.value
                keys += code
                if (code == V2Key.MOVE_END) caret = text.length
                if (code == V2Key.DEL && caret > 0) {
                    text = text.removeRange(caret - 1, caret)
                    caret--
                    later(now)
                }
                return
            }
            val edit = message.remote_ime_batch_edit ?: return
            val status = edit.edit_info.last().text_field_status!!
            val value = status.value_
            if (edit.ime_counter != imeCounter || (checksField && edit.field_counter != field)) {
                refused += value
                return
            }
            taken += value
            if (!inserts) {
                text = value
                caret = text.length
            } else if (honoursCaret) {
                text = text.substring(0, caret) + value + text.substring(caret)
                caret = status.end.coerceIn(0, text.length)
            } else {
                text += value
                caret = text.length
            }
            field++
            later(now)
        }

        private fun later(now: Long) {
            if (!silent) pending += (now + echoMs) to report()
        }

        fun due(now: Long): List<RemoteMessage> {
            val ready = pending.filter { it.first <= now }
            pending.removeAll(ready)
            return ready.map { it.second }
        }

        fun report() = RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = imeCounter,
                field_counter = field,
                edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(text.length, text.length, text))),
            ),
        )

        fun focus(): List<RemoteMessage> = listOf(
            RemoteMessage(
                remote_ime_key_inject = RemoteImeKeyInject(
                    app_info = RemoteAppInfo(counter = imeCounter, app_package = "com.example.tv"),
                    text_field_status = RemoteTextFieldStatus(counter_field = fieldCounter, value_ = text),
                ),
            ),
            RemoteMessage(
                remote_ime_show_request = RemoteImeShowRequest(
                    RemoteTextFieldStatus(counter_field = fieldCounter, value_ = text, start = text.length, end = text.length, label = "Search"),
                ),
            ),
        )
    }

    private class Link(val session: RemoteSession, val tv: SlowTv) {
        var state = tv.focus().fold(RemoteState(ready = true, currentApp = "com.example.tv")) { s, m -> session.reduce(s, m).state }
        var now = 0L
        val steps = mutableListOf<TypeStep>()

        fun type(text: String, after: Long = 120) {
            tick(after)
            val step = session.type(state, text, now)
            steps += step
            state = step.state
            step.messages.forEach { tv.receive(it, now) }
        }

        /** Time passes in 50 ms steps: due echoes arrive, and the remote's answer watch runs. */
        fun tick(ms: Long) {
            val end = now + ms
            while (now < end) {
                now = minOf(end, now + 50)
                tv.due(now).forEach { echo ->
                    val step = session.reduce(state, echo, now)
                    state = step.state
                    step.replies.forEach { tv.receive(it, now) }
                }
                val settled = session.settle(state, now)
                state = settled.state
                settled.messages.forEach { tv.receive(it, now) }
            }
        }

        fun typeEach(word: String, after: Long = 120) = (1..word.length).forEach { type(word.take(it), after) }
    }

    @Test
    fun `a batch edit leaves the caret after its text, as androidtvremote2 sends it`() {
        val status = RemoteMessages.text("abc", 1, 1).remote_ime_batch_edit!!.edit_info.single().text_field_status!!
        assertEquals(3, status.start)
        assertEquals(3, status.end)
        assertEquals(0, RemoteMessages.text("", 1, 1).remote_ime_batch_edit!!.edit_info.single().text_field_status!!.end)
    }

    @Test
    fun `edits carry the field's own counters, never those of an echo`() {
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        state = session.reduce(state, SlowTv(0).focus().first()).state
        state = session.reduce(
            state,
            RemoteMessage(remote_ime_show_request = RemoteImeShowRequest(RemoteTextFieldStatus(counter_field = 4, value_ = "", label = "Search"))),
        ).state
        // A late echo of an earlier field, with that field's counters.
        state = session.reduce(
            state,
            RemoteMessage(
                remote_ime_batch_edit = RemoteImeBatchEdit(
                    ime_counter = 5,
                    field_counter = 9,
                    edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(0, 0, ""))),
                ),
            ),
        ).state
        val edit = session.type(state, "a").messages.single().remote_ime_batch_edit!!
        assertEquals(7, edit.ime_counter)
        assertEquals(4, edit.field_counter)
    }

    @Test
    fun `with no counters from the field, a batch edit's are taken`() {
        val own = RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = 12,
                field_counter = 6,
                edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(1, 1, "x"))),
            ),
        )
        val state = session.reduce(RemoteState(ready = true), own).state
        val edit = session.type(state, "xy").messages.single().remote_ime_batch_edit!!
        assertEquals(12, edit.ime_counter)
        assertEquals(6, edit.field_counter)
    }

    @Test
    fun `a slow echo after the field has answered never turns typing into keys`() {
        val link = Link(session, SlowTv(echoMs = 100))
        link.type("p")
        link.tick(300)
        link.tv.echoMs = 2_500
        link.typeEach("photo")
        link.tick(3_000)
        assertEquals(emptyList(), link.tv.keys, "no delete, no key press")
        assertFalse(link.state.imeDeaf)
        assertEquals("photo", link.tv.text)
        assertEquals("photo", link.state.ime?.text)
    }

    @Test
    fun `a field that has answered once stays on edits even when it falls silent`() {
        val link = Link(session, SlowTv(echoMs = 100))
        link.type("p")
        link.tick(300)
        link.tv.silent = true
        link.typeEach("pizza")
        link.tick(30_000)
        assertEquals(emptyList(), link.tv.keys)
        assertEquals("pizza", link.tv.text)
    }

    @Test
    fun `a first echo that takes two and a half seconds keeps the field on edits`() {
        val link = Link(session, SlowTv(echoMs = 2_500))
        link.typeEach("news")
        link.tick(3_000)
        assertEquals(emptyList(), link.tv.keys)
        assertFalse(link.state.imeDeaf)
        assertEquals("news", link.tv.text)
    }

    @Test
    fun `typing fast never holds a letter back, in an empty field or one opened with text`() {
        for (opened in listOf("", "dune")) {
            val link = Link(session, SlowTv(echoMs = 800, text = opened))
            val typed = if (opened.isEmpty()) "photo" else "dune 2"
            (opened.length + 1..typed.length).forEach { link.type(typed.take(it), after = 40) }
            link.steps.forEach { step -> assertEquals(1, step.messages.size, "opened='$opened': one edit per keystroke, at once") }
            assertEquals(typed, link.tv.text, "the TV already holds every letter")
            link.tick(2_000)
            assertEquals(typed, link.tv.text)
            assertEquals(typed, link.state.ime?.text)
            assertEquals(ImeStyle.REPLACE, link.state.imeStyle)
        }
    }

    @Test
    fun `french with accents and capitals reaches the tv intact through batch edits`() {
        val link = Link(session, SlowTv(echoMs = 2_000))
        link.typeEach("été à Noël")
        link.tick(3_000)
        assertEquals("été à Noël", link.tv.text)
        assertEquals("été à Noël", link.state.ime?.text)
        assertEquals(emptyList(), link.tv.keys)
        assertTrue(link.steps.all { it.dropped.isEmpty() }, "nothing named as untypable")
    }

    @Test
    fun `on a tv that inserts, fast typing with slow echoes and no hold still converges`() {
        val link = Link(session, SlowTv(echoMs = 400, inserts = true))
        link.typeEach("bravia", after = 60)
        link.tick(3_000)
        assertEquals(ImeStyle.INSERT, link.state.imeStyle)
        assertEquals("bravia", link.tv.text)
        assertEquals("bravia", link.state.ime?.text)
        listOf("bravia ", "bravia 8").forEach { link.type(it, after = 60) }
        link.tick(3_000)
        assertEquals("bravia 8", link.tv.text)
        assertEquals("bravia 8", link.state.ime?.text)
    }

    private fun inject(field: Int, text: String = "", label: String = "", counter: Int = 7) = RemoteMessage(
        remote_ime_key_inject = RemoteImeKeyInject(
            app_info = RemoteAppInfo(counter = counter, app_package = "com.example.tv"),
            text_field_status = RemoteTextFieldStatus(counter_field = field, value_ = text, label = label),
        ),
    )

    @Test
    fun `a field the tv announces only by starting its keyboard opens the view by itself`() {
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        state = session.reduce(state, inject(field = 3, label = "Search YouTube")).state
        assertEquals("", state.ime?.text, "the field is open")
        assertEquals("Search YouTube", state.ime?.label)
        assertEquals(1, state.imeShows)
        // A show request for the same field, if one follows, is not a second field.
        state = session.reduce(
            state,
            RemoteMessage(remote_ime_show_request = RemoteImeShowRequest(RemoteTextFieldStatus(counter_field = 3, value_ = "", label = "Search"))),
        ).state
        assertEquals(1, state.imeShows)
        assertEquals("Search", state.ime?.label)
        // The first letter goes as an edit, at once, with the field's counters.
        val edit = session.type(state, "b").messages.single().remote_ime_batch_edit!!
        assertEquals(7, edit.ime_counter)
        assertEquals(3, edit.field_counter)
    }

    @Test
    fun `a new field in the same app opens the view again`() {
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        state = session.reduce(state, inject(field = 3)).state
        state = session.type(state, "dune").state
        state = session.reduce(state, inject(field = 4, counter = 8)).state
        assertEquals(2, state.imeShows)
        assertEquals("", state.ime?.text)
        assertEquals(8, session.type(state, "a").messages.single().remote_ime_batch_edit!!.ime_counter)
    }

    @Test
    fun `a first letter that only woke the tv's keyboard lands once the session starts, and nothing after it is lost or doubled`() {
        // Erwann, 2026-12-18: the first letter raised the TV's keyboard instead of landing, then
        // nothing worked. Opened from the Keyboard key, no session yet: "a" goes as a key press.
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        var step = session.type(state, "a")
        state = step.state
        assertEquals(TextKeys.stroke('a')!!.keyCode, step.messages.single().remote_key_inject!!.key_code.value)
        // The key woke the TV's keyboard on an empty field: its session starts.
        val tv = SlowTv(echoMs = 0)
        val reply = session.reduce(state, inject(field = tv.fieldCounter))
        state = reply.state
        reply.replies.forEach { tv.receive(it, 0) }
        assertEquals("a", tv.text, "the first letter, sent again as an edit")
        for (text in listOf("ab", "abc")) {
            step = session.type(state, text)
            state = step.state
            assertEquals(1, step.messages.size)
            assertTrue(step.messages.single().remote_ime_batch_edit != null, "an edit, never a key")
            step.messages.forEach { tv.receive(it, 0) }
        }
        tv.due(0).forEach { state = session.reduce(state, it).state }
        assertEquals("abc", tv.text)
        assertEquals("abc", state.ime?.text)
        assertEquals(emptyList(), tv.refused)
    }

    @Test
    fun `a first letter the key did type is not sent again`() {
        var state = session.type(RemoteState(ready = true, currentApp = "com.example.tv"), "a").state
        val reply = session.reduce(state, inject(field = 3, text = "a"))
        assertEquals(emptyList(), reply.replies, "the field holds it: no double")
        state = reply.state
        assertEquals("ab", session.type(state, "ab").messages.single().remote_ime_batch_edit!!.edit_info.single().text_field_status!!.value_)
    }

    @Test
    fun `a first letter typed as a key before a show request lands once the show request comes`() {
        var state = session.type(RemoteState(ready = true, currentApp = "com.example.tv"), "a").state
        val tv = SlowTv(echoMs = 0)
        // The TV's keyboard starts (its input-session counter, no field yet), then shows the field.
        state = session.reduce(
            state,
            RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(counter = 7, app_package = "com.example.tv"))),
        ).state
        val reply = session.reduce(
            state,
            RemoteMessage(remote_ime_show_request = RemoteImeShowRequest(RemoteTextFieldStatus(counter_field = 3, value_ = "", label = "Search"))),
        )
        state = reply.state
        assertEquals("a", state.ime?.text, "the phone field keeps its letter")
        reply.replies.forEach { tv.receive(it, 0) }
        assertEquals("a", tv.text)
        // The other order: the field opens first, and the first letter is an edit.
        val opened = session.reduce(
            RemoteState(ready = true, currentApp = "com.example.tv"),
            RemoteMessage(remote_ime_show_request = RemoteImeShowRequest(RemoteTextFieldStatus(counter_field = 3, value_ = "", label = "Search"))),
        ).state
        assertTrue(session.type(opened, "a").messages.single().remote_ime_batch_edit != null)
    }

    @Test
    fun `a field opened with no input-session counter gets keys soon, not after five seconds`() {
        var state = RemoteState(ready = true, currentApp = "com.example.tv")
        state = session.reduce(state, inject(field = 3, counter = 0)).state
        val tv = SlowTv(echoMs = 100)
        var step = session.type(state, "a", now = 0)
        state = step.state
        step.messages.forEach { tv.receive(it, 0) }
        assertEquals(listOf("a"), tv.refused, "an edit with no counter is dropped")
        step = session.settle(state, now = 2_000)
        step.messages.forEach { tv.receive(it, 2_000) }
        assertTrue(TextKeys.stroke('a')!!.keyCode in tv.keys, "the letter goes as a key within two seconds")
    }

    @Test
    fun `a tv that wants the latest field counter gets the text again once, then every keystroke`() {
        val link = Link(session, SlowTv(echoMs = 100, checksField = true))
        link.type("p")
        link.tick(300)
        assertEquals("p", link.tv.text)
        link.typeEach("photo")
        assertEquals("p", link.tv.text, "edits with the show request's counter are refused")
        link.tick(RemoteSession.ACK_MS + 500)
        assertEquals("photo", link.tv.text, "sent again once with the echo's counters")
        listOf("photos", "photos!").forEach { link.type(it) }
        link.tick(300)
        assertEquals("photos!", link.tv.text, "from then on each keystroke lands")
        assertEquals(emptyList(), link.tv.keys, "never a wipe, never keys")
    }

    @Test
    fun `a tv that keeps the show request's field counter is not moved off it by a slow echo`() {
        val link = Link(session, SlowTv(echoMs = 100))
        link.type("p")
        link.tick(300)
        link.typeEach("photo")
        link.tick(300)
        listOf("photos").forEach { link.type(it) }
        link.tick(300)
        assertEquals("photos", link.tv.text)
        assertEquals(emptyList(), link.tv.refused)
    }

    @Test
    fun `on an inserting tv that honours the caret, two edits into a non-empty field stay in order`() {
        val tv = SlowTv(echoMs = 50, inserts = true, text = "dune", honoursCaret = true)
        val link = Link(session, tv)
        link.state = link.state.copy(imeStyle = ImeStyle.INSERT)
        link.type("dune 2")
        link.tick(200)
        link.type("dune 2 3")
        link.tick(200)
        assertEquals("dune 2 3", tv.text)
        val carets = tv.taken.size
        assertEquals(2, carets)
    }

    @Test
    fun `the first echo's delay is kept for the diagnostic`() {
        val link = Link(session, SlowTv(echoMs = 1_200))
        link.type("a")
        link.tick(1_500)
        val delay = link.state.imeFirstEchoMs
        assertTrue(delay != null && delay in 1_200L..1_300L, "first echo after $delay ms")
    }
}
