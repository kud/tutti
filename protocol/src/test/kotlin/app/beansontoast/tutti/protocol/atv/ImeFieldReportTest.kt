package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteEditInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeBatchEdit
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeObject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Erwann's reports on the BRAVIA, 2026-12-18 01:15-01:20, with the c509c3d build:
 * - a field focused, the TV's keyboard up, and the phone never told: typing did nothing;
 * - a letter typed on the TV's own keyboard made the field show up on the phone, and typing
 *   there still did nothing;
 * - "I type, it writes, then it removes it".
 *
 * [Tv] is a field on a clock that takes an edit only with its own input-session counter, echoes
 * after a delay (in order, as on one socket), and can report its text in its own form.
 */
class ImeFieldReportTest {
    private val session = RemoteSession()

    private class Tv(
        val imeCounter: Int = 7,
        var field: Int = 3,
        var delay: (Int) -> Long = { 100 },
        /** The field reports its text without trailing spaces: an echo tutti can't match to an edit. */
        val trims: Boolean = false,
    ) {
        var text = ""
        val keys = mutableListOf<Int>()
        val taken = mutableListOf<String>()
        val refused = mutableListOf<String>()
        private val pending = mutableListOf<Pair<Long, RemoteMessage>>()
        private var last = 0L
        private var n = 0

        fun receive(message: RemoteMessage, now: Long) {
            message.remote_key_inject?.let {
                keys += it.key_code.value
                return
            }
            val edit = message.remote_ime_batch_edit ?: return
            val value = edit.edit_info.last().text_field_status!!.value_
            if (edit.ime_counter != imeCounter) {
                refused += value
                return
            }
            text = value
            taken += value
            field++
            report(now)
        }

        fun report(now: Long) {
            last = maxOf(last, now + delay(n++))
            val said = if (trims) text.trimEnd() else text
            pending += last to RemoteMessage(
                remote_ime_batch_edit = RemoteImeBatchEdit(
                    ime_counter = imeCounter,
                    field_counter = field,
                    edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(said.length, said.length, said))),
                ),
            )
        }

        fun due(now: Long): List<RemoteMessage> {
            val ready = pending.filter { it.first <= now }
            pending.removeAll(ready)
            return ready.map { it.second }
        }
    }

    /** The TV's keyboard starting in an app, with its input-session counter but no field. */
    private fun keyboardStarts(counter: Int) = RemoteMessage(
        remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(counter = counter, app_package = "com.example.tv")),
    )

    private class Link(val session: RemoteSession, val tv: Tv, var state: RemoteState) {
        var now = 0L
        val steps = mutableListOf<TypeStep>()

        /** The phone field, following the mirror as InputView does when no word is composing. */
        var phone = ""

        fun type(text: String, after: Long = 60) {
            tick(after)
            phone = text
            val step = session.type(state, text, now)
            steps += step
            state = step.state
            step.messages.forEach { tv.receive(it, now) }
        }

        fun tick(ms: Long) {
            val end = now + ms
            while (now < end) {
                now = minOf(end, now + 50)
                tv.due(now).forEach { echo ->
                    val step = session.reduce(state, echo, now)
                    state = step.state
                    step.replies.forEach { tv.receive(it, now) }
                    state.ime?.text?.let { if (it != phone) phone = it }
                }
                val settled = session.settle(state, now)
                state = settled.state
                settled.messages.forEach { tv.receive(it, now) }
            }
        }

        /** Types [word] one character at a time on top of whatever the phone field shows. */
        fun typeOn(word: String, after: Long = 60) = word.forEach { type(phone + it, after) }
    }

    @Test
    fun `the handshake declares the ime feature, as androidtvremote2 does`() {
        val ime = 1 shl 2
        assertTrue(RemoteMessages.configure(ClientDeviceInfo()).remote_configure!!.code1 and ime != 0)
        assertTrue(RemoteMessages.setActive().remote_set_active!!.active and ime != 0)
    }

    @Test
    fun `a field the tv never announced takes an edit first, not a key press`() {
        val tv = Tv()
        val link = Link(session, tv, session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyboardStarts(7)).state)
        link.type("h")
        assertTrue(link.steps.single().messages.single().remote_ime_batch_edit != null, "an edit, with the keyboard's counter")
        link.tick(300)
        link.typeOn("ello")
        link.tick(300)
        assertEquals("hello", tv.text)
        assertEquals(emptyList(), tv.keys)
        assertEquals("hello", link.state.ime?.text, "the field is live on the phone")
    }

    @Test
    fun `a box that never answers that first edit gets key presses soon, without any delete`() {
        val tv = Tv(imeCounter = 99)
        val link = Link(session, tv, session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyboardStarts(7)).state)
        link.type("h")
        link.type("hi")
        link.tick(RemoteSession.ACK_UNKNOWN_MS + 200)
        assertEquals(listOf(TextKeys.stroke('h')!!.keyCode, TextKeys.stroke('i')!!.keyCode), tv.keys, "the letters as keys, no delete before them")
    }

    @Test
    fun `after a letter typed on the tv's keyboard, phone typing lands within two seconds even with a stale keyboard counter`() {
        val tv = Tv()
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyboardStarts(5)).state
        // The TV's own keyboard types "a": its field reports it, with the live counters.
        tv.text = "a"
        tv.report(0)
        val link = Link(session, tv, state)
        link.tick(200)
        assertEquals("a", link.state.ime?.text, "the field shows up on the phone")
        link.type("ab")
        link.tick(RemoteSession.RESEND_MS + 300)
        assertEquals("ab", tv.text, "sent again with the field's live counters")
        link.type("abc")
        link.tick(300)
        assertEquals("abc", tv.text, "and from then on each keystroke lands")
        assertEquals(emptyList(), tv.keys)
        state = link.state
        assertEquals(7, state.imeCounter)
    }

    @Test
    fun `fast typing with jittery late echoes the field reports in its own form never deletes what was typed`() {
        val random = Random(18)
        val tv = Tv(delay = { 100L + random.nextLong(700) }, trims = true)
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), keyboardStarts(7)).state
        state = session.reduce(state, RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(
            app_info = RemoteAppInfo(counter = 7, app_package = "com.example.tv"),
            text_field_status = app.beansontoast.tutti.protocol.atv.proto.remote.RemoteTextFieldStatus(counter_field = 3, value_ = ""),
        ))).state
        val link = Link(session, tv, state)
        link.typeOn("hello world, été à Noël")
        link.tick(2_000)
        assertEquals("hello world, été à Noël", tv.text)
        tv.taken.zipWithNext().forEach { (before, after) ->
            assertTrue(after.startsWith(before), "the TV went from '$before' to '$after'")
        }
        assertEquals(emptyList(), tv.keys)
    }

    @Test
    fun `a report that matches none of the texts still on their way never takes the phone field back`() {
        var state = session.reduce(RemoteState(ready = true, currentApp = "com.example.tv"), RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(
            app_info = RemoteAppInfo(counter = 7, app_package = "com.example.tv"),
            text_field_status = app.beansontoast.tutti.protocol.atv.proto.remote.RemoteTextFieldStatus(counter_field = 3, value_ = ""),
        ))).state
        for (text in listOf("hello", "hello ", "hello w")) state = session.type(state, text).state
        fun report(text: String) = RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = 7,
                field_counter = 4,
                edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(text.length, text.length, text))),
            ),
        )
        state = session.reduce(state, report("hello")).state
        // "hello " reported in the field's own form: it matches nothing still on its way.
        state = session.reduce(state, report("hello")).state
        assertEquals("hello w", state.ime?.text, "the phone field keeps what was typed")
        val next = session.type(state, "hello wo").messages.single().remote_ime_batch_edit!!
        assertEquals("hello wo", next.edit_info.single().text_field_status!!.value_)
        // Once nothing of ours is pending, the TV's own change is followed again.
        state = session.reduce(session.type(state, "hello wo").state, report("hello w")).state
        state = session.reduce(state, report("hello wo")).state
        state = session.reduce(state, report("hello world")).state
        assertEquals("hello world", state.ime?.text)
    }
}
