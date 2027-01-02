package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteEditInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeBatchEdit
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeObject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeShowRequest
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteStart
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteTextFieldStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Closed-loop Clear tests (Erwann, 2026-12-27):
 * 1. Instant one-shot range delete (`start = 0, end = len, value = ""`) clears in one frame when supported.
 * 2. TVs that ignore range delete fall back cleanly to `MOVE_END` + `DEL` and remember `UNSUPPORTED`.
 * 3. If the TV drops some `DEL` keys and leaves trailing characters, `reconcileClear` sees `tvSaid`
 *    is still non-empty and automatically wipes the leftovers.
 * 4. Moving the caret with `DPAD_LEFT` marks `caretOff`, so the next clear or edit moves to the end first.
 */
class ImeClearTest {
    private val session = RemoteSession()

    private class ClearTv(
        var text: String = "",
        val supportsRangeDelete: Boolean = false,
        var dropFirstDels: Int = 0,
        val silentRangeDelete: Boolean = false,
        val ignoreMoveEnd: Boolean = false,
    ) {
        val imeCounter = 7
        var fieldCounter = 3
        var caret = text.length
        val keys = mutableListOf<Int>()
        val edits = mutableListOf<RemoteImeObject>()

        fun focus(): List<RemoteMessage> = listOf(
            RemoteMessage(
                remote_ime_key_inject = RemoteImeKeyInject(
                    app_info = RemoteAppInfo(counter = imeCounter, app_package = "com.example.tv"),
                    text_field_status = RemoteTextFieldStatus(counter_field = fieldCounter, value_ = text),
                ),
            ),
            RemoteMessage(
                remote_ime_show_request = RemoteImeShowRequest(
                    RemoteTextFieldStatus(counter_field = fieldCounter, value_ = text, start = caret, end = caret, label = "Search"),
                ),
            ),
        )

        fun receive(message: RemoteMessage): List<RemoteMessage> {
            message.remote_key_inject?.let { key ->
                val code = key.key_code.value
                keys += code
                when (code) {
                    V2Key.MOVE_END -> if (!ignoreMoveEnd) caret = text.length
                    V2Key.DPAD_LEFT -> if (caret > 0) caret--
                    V2Key.DEL -> {
                        if (dropFirstDels > 0) {
                            dropFirstDels--
                            return emptyList()
                        }
                        if (caret > 0) {
                            text = text.removeRange(caret - 1, caret)
                            caret--
                            return listOf(echo())
                        }
                    }
                    V2Key.FORWARD_DEL -> {
                        if (caret < text.length) {
                            text = text.removeRange(caret, caret + 1)
                            return listOf(echo())
                        }
                    }
                }
                return emptyList()
            }
            val edit = message.remote_ime_batch_edit ?: return emptyList()
            val obj = edit.edit_info.last().text_field_status!!
            edits += obj
            if (obj.start < obj.end && obj.value_.isEmpty()) {
                if (supportsRangeDelete) {
                    val s = obj.start.coerceIn(0, text.length)
                    val e = obj.end.coerceIn(s, text.length)
                    text = text.removeRange(s, e)
                    caret = s
                    fieldCounter++
                    return listOf(echo())
                }
                // Pure-insert TV: inserting "" is a no-op.
                return if (silentRangeDelete) emptyList() else listOf(echo())
            }
            text = text.substring(0, caret) + obj.value_ + text.substring(caret)
            caret += obj.value_.length
            fieldCounter++
            return listOf(echo())
        }

        fun echo(): RemoteMessage = RemoteMessage(
            remote_ime_batch_edit = RemoteImeBatchEdit(
                ime_counter = imeCounter,
                field_counter = fieldCounter,
                edit_info = listOf(RemoteEditInfo(insert = 1, text_field_status = RemoteImeObject(caret, caret, text))),
            ),
        )
    }

    private fun startInsert(tv: ClearTv): RemoteState =
        tv.focus().fold(RemoteState(ready = true, currentApp = "com.example.tv", imeStyle = ImeStyle.INSERT)) { s, m ->
            session.reduce(s, m).state
        }

    private fun deliverAll(tv: ClearTv, initial: RemoteState, outgoing: List<RemoteMessage>, now: Long): RemoteState {
        var state = initial
        val queue = ArrayDeque(outgoing)
        while (queue.isNotEmpty()) {
            val responses = tv.receive(queue.removeFirst())
            for (resp in responses) {
                val step = session.reduce(state, resp, now)
                state = step.state
                queue.addAll(step.replies)
            }
        }
        return state
    }

    @Test
    fun `a tv supporting range delete clears the entire field in one frame without DEL keys`() {
        val tv = ClearTv(text = "les quatre cents coups", supportsRangeDelete = true)
        var state = startInsert(tv)

        val step = session.type(state, "", now = 1_000L)
        assertEquals(1, step.messages.size)
        val obj = step.messages.single().remote_ime_batch_edit!!.edit_info.single().text_field_status!!
        assertEquals(0, obj.start)
        assertEquals("les quatre cents coups".length, obj.end)
        assertEquals("", obj.value_)

        state = deliverAll(tv, step.state, step.messages, now = 1_050L)
        assertEquals("", tv.text)
        assertEquals(emptyList(), tv.keys, "zero DEL keys needed")
        assertEquals(RangeClearSupport.SUPPORTED, state.imeRangeClear)
        assertFalse(state.imeClearing)
    }

    @Test
    fun `a pure-insert tv that echoes unchanged text on range delete falls back immediately and remembers UNSUPPORTED`() {
        val tv = ClearTv(text = "matrix", supportsRangeDelete = false, silentRangeDelete = false)
        var state = startInsert(tv)

        val step = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, step.state, step.messages, now = 1_050L)

        assertEquals("", tv.text)
        assertEquals(RangeClearSupport.UNSUPPORTED, state.imeRangeClear)
        assertFalse(state.imeClearing)
        assertEquals(V2Key.MOVE_END, tv.keys.first())
        assertTrue(tv.keys.count { it == V2Key.DEL } >= "matrix".length)

        // Second clear skips the range probe and goes straight to MOVE_END + DEL.
        tv.keys.clear()
        tv.edits.clear()
        val typed = session.type(state, "dune", now = 2_000L)
        state = deliverAll(tv, typed.state, typed.messages, now = 2_050L)
        assertEquals("dune", tv.text)
        tv.edits.clear()
        val clear2 = session.type(state, "", now = 3_000L)
        assertTrue(clear2.messages.first().remote_key_inject?.key_code?.value == V2Key.MOVE_END)
        state = deliverAll(tv, clear2.state, clear2.messages, now = 3_050L)
        assertEquals("", tv.text)
        assertTrue(tv.edits.isEmpty(), "second clear never repeats the range probe")
    }

    @Test
    fun `a pure-insert tv that silently ignores range delete falls back after CLEAR_RANGE_TIMEOUT_MS`() {
        val tv = ClearTv(text = "inception", supportsRangeDelete = false, silentRangeDelete = true)
        var state = startInsert(tv)

        val step = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, step.state, step.messages, now = 1_050L)
        assertEquals("inception", tv.text, "range delete was silently ignored")
        assertTrue(state.imeClearing)
        assertEquals(RemoteSession.CLEAR_RANGE_TIMEOUT_MS, RemoteSession.settleDelayMs(state))

        val settled = session.settle(state, now = 1_000L + RemoteSession.CLEAR_RANGE_TIMEOUT_MS)
        assertEquals(RangeClearSupport.UNSUPPORTED, settled.state.imeRangeClear)
        state = deliverAll(tv, settled.state, settled.messages, now = 1_300L)
        assertEquals("", tv.text)
        assertFalse(state.imeClearing)
    }

    @Test
    fun `dropped DEL keys that leave trailing characters are automatically cleaned up by reconcileClear`() {
        // Simulates a busy BRAVIA dropping 5 DEL keys out of an 8-key burst, leaving "mat" behind.
        val tv = ClearTv(text = "matrix", supportsRangeDelete = false, dropFirstDels = 5)
        var state = startInsert(tv).copy(imeRangeClear = RangeClearSupport.UNSUPPORTED)

        val clear = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, clear.state, clear.messages, now = 1_100L)
        // First pass left characters behind because 5 DELs were dropped (6+2 - 5 = 3 deleted -> "mat" left).
        assertEquals("mat", tv.text)
        assertEquals("mat", state.tvSaid)
        assertEquals("", state.ime?.text, "phone field stays empty while clear reconciles")
        assertTrue(state.imeClearing)

        val delay = RemoteSession.settleDelayMs(state)!!
        val retry = session.settle(state, now = 1_000L + delay)
        assertEquals(V2Key.MOVE_END, retry.messages.first().remote_key_inject?.key_code?.value)
        state = deliverAll(tv, retry.state, retry.messages, now = 1_000L + delay + 50L)
        assertEquals("", tv.text, "leftover trailing characters wiped cleanly on reconciliation")
        assertFalse(state.imeClearing)
    }

    @Test
    fun `arrow key moves caret off end, so next clear sends MOVE_END first and leaves no trailing chars`() {
        val tv = ClearTv(text = "avatar", supportsRangeDelete = false)
        var state = startInsert(tv).copy(imeRangeClear = RangeClearSupport.UNSUPPORTED)

        // User moves cursor left 3 times on the TV (caret now at "ava|tar").
        repeat(3) {
            tv.receive(RemoteMessages.key(V2Key.DPAD_LEFT)!!)
            state = session.onKeySent(state, V2Key.DPAD_LEFT)
        }
        assertEquals(3, tv.caret)
        assertTrue(state.caretOff)

        val clear = session.type(state, "", now = 1_000L)
        assertEquals(V2Key.MOVE_END, clear.messages.first().remote_key_inject?.key_code?.value)
        state = deliverAll(tv, clear.state, clear.messages, now = 1_050L)
        assertEquals("", tv.text, "MOVE_END ensured trailing 'tar' was also deleted")
    }

    @Test
    fun `clear works even before ImeStyle is learnt (UNKNOWN style) without hanging`() {
        val tv = ClearTv(text = "", supportsRangeDelete = false, silentRangeDelete = true)
        var state = tv.focus().fold(RemoteState(ready = true, currentApp = "com.example.tv")) { s, m ->
            session.reduce(s, m).state
        }
        // First burst into empty field leaves ImeStyle as UNKNOWN.
        val typed = session.type(state, "bonjour", now = 1_000L)
        state = deliverAll(tv, typed.state, typed.messages, now = 1_050L)
        assertEquals(ImeStyle.UNKNOWN, state.imeStyle)
        assertEquals("bonjour", tv.text)

        // Tapping Clear runs closed-loop clear instead of sending a silent start=0,end=0 no-op.
        val clear = session.type(state, "", now = 2_000L)
        state = deliverAll(tv, clear.state, clear.messages, now = 2_050L)
        assertTrue(state.imeClearing)
        val settled = session.settle(state, now = 2_000L + RemoteSession.CLEAR_RANGE_TIMEOUT_MS)
        state = deliverAll(tv, settled.state, settled.messages, now = 2_500L)
        assertEquals("", tv.text)
        assertFalse(state.imeClearing)
    }

    @Test
    fun `when a TV app ignores MOVE_END with caret mid-word, retry uses FORWARD_DEL to wipe trailing chars`() {
        val tv = ClearTv(text = "avatar", supportsRangeDelete = false, ignoreMoveEnd = true)
        tv.caret = 3 // "ava|tar"
        var state = startInsert(tv).copy(imeRangeClear = RangeClearSupport.UNSUPPORTED, tvCaretEnd = 6)

        val clear = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, clear.state, clear.messages, now = 1_050L)
        // MOVE_END was ignored, so DEL wiped "ava" and left "tar" after caret=0.
        assertEquals("tar", tv.text)
        assertTrue(state.imeClearing)

        val delay = RemoteSession.settleDelayMs(state)!!
        val retry = session.settle(state, now = 1_000L + delay)
        assertTrue(retry.messages.any { it.remote_key_inject?.key_code?.value == V2Key.FORWARD_DEL })
        state = deliverAll(tv, retry.state, retry.messages, now = 1_000L + delay + 50L)
        assertEquals("", tv.text, "FORWARD_DEL wiped trailing 'tar' even when MOVE_END was ignored")
        assertFalse(state.imeClearing)
    }

    @Test
    fun `typing immediately after an unconfirmed range Clear deletes leftovers instead of concatenating`() {
        val tv = ClearTv(text = "bonjour", supportsRangeDelete = false, silentRangeDelete = true)
        var state = startInsert(tv)

        // Clear sends range probe (silently ignored by TV: TV still holds "bonjour").
        val clear = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, clear.state, clear.messages, now = 1_050L)
        assertEquals("bonjour", tv.text)
        assertTrue(state.imeClearing)

        // User immediately types "dune" before CLEAR_RANGE_TIMEOUT_MS fires.
        val next = session.type(state, "dune", now = 1_150L)
        state = deliverAll(tv, next.state, next.messages, now = 1_200L)
        assertEquals("dune", tv.text, "leftover 'bonjour' was deleted before inserting 'dune'")
    }

    @Test
    fun `empty show_request with bumped field_counter after Clear stays on same field and never bumps imeShows`() {
        val tv = ClearTv(text = "matrix", supportsRangeDelete = true)
        var state = startInsert(tv)
        val showsBefore = state.imeShows

        val clear = session.type(state, "", now = 1_000L)
        state = deliverAll(tv, clear.state, clear.messages, now = 1_050L)
        assertEquals("", tv.text)
        assertTrue(state.imeEchoes.isEmpty())

        // TV sends a follow-up RemoteImeShowRequest confirming empty text with an incremented counter_field.
        val showConfirm = RemoteMessage(
            remote_ime_show_request = RemoteImeShowRequest(
                RemoteTextFieldStatus(counter_field = tv.fieldCounter + 1, value_ = "", start = 0, end = 0, label = "Search"),
            ),
        )
        state = session.reduce(state, showConfirm, now = 1_100L).state
        assertEquals(showsBefore, state.imeShows, "empty confirmation must not trigger a fake hand-over or wipe Undo")
    }

    @Test
    fun `dropped DEL during autocorrect on an inserting TV is repaired automatically by reconcileSync`() {
        val tv = ClearTv(text = "hjgt that", supportsRangeDelete = false)
        var state = startInsert(tv).copy(imeRangeClear = RangeClearSupport.UNSUPPORTED)

        // Gboard replaces "that" with "the" (needs 2 DELs + insert "e"), but TV drops 1 DEL!
        tv.dropFirstDels = 1
        val edit = session.type(state, "hjgt the", now = 1_000L)
        state = deliverAll(tv, edit.state, edit.messages, now = 1_100L)
        // Because 1 DEL was dropped, TV holds "hjgt thae" while phone holds "hjgt the".
        assertEquals("hjgt thae", tv.text)
        assertEquals("hjgt thae", state.tvSaid)
        assertEquals("hjgt the", state.ime?.text)
        assertTrue(RemoteSession.needsSyncRepair(state))

        val repairAt = RemoteSession.settleAtMs(state)!!
        val repair = session.settle(state, now = repairAt)
        assertTrue(repair.messages.isNotEmpty())
        state = deliverAll(tv, repair.state, repair.messages, now = repairAt + 50L)
        assertEquals("hjgt the", tv.text, "reconcileSync automatically converged the TV back to the phone text")
        assertFalse(RemoteSession.needsSyncRepair(state))
    }

    @Test
    fun `empty show_request or counterless key_inject without field closes the open TV field`() {
        val tv = ClearTv(text = "dune")
        val open = startInsert(tv)
        assertNotNull(open.ime)

        val closedByShow = session.reduce(
            open,
            RemoteMessage(remote_ime_show_request = RemoteImeShowRequest(remote_text_field_status = null)),
        ).state
        assertNull(closedByShow.ime)

        val closedByInject = session.reduce(
            open,
            RemoteMessage(
                remote_ime_key_inject = RemoteImeKeyInject(
                    app_info = RemoteAppInfo(counter = 0, app_package = "com.example.tv"),
                    text_field_status = null,
                ),
            ),
        ).state
        assertNull(closedByInject.ime)

        val closedByStandby = session.reduce(
            open,
            RemoteMessage(remote_start = RemoteStart(started = false)),
        ).state
        assertNull(closedByStandby.ime)
    }

    @Test
    fun `definitive exit and media keys clear a stale TV text field immediately`() {
        val open = startInsert(ClearTv(text = "dune"))
        assertNotNull(open.ime)
        for (key in listOf(V2Key.HOME, V2Key.SETTINGS, V2Key.TV_INPUT, V2Key.MEDIA_PLAY_PAUSE, V2Key.MEDIA_PLAY)) {
            assertNull(session.onKeySent(open, key).ime, "key $key must close stale IME field")
        }
    }

    @Test
    fun `single Back keeps the field open while a second consecutive Back closes it`() {
        val open = startInsert(ClearTv(text = "dune"))
        val afterFirstBack = session.onKeySent(open, V2Key.BACK)
        assertNotNull(afterFirstBack.ime, "first Back may only dismiss the TV on-screen keyboard")
        assertEquals(1, afterFirstBack.imeBackCount)

        // Typing resets the Back counter.
        val afterType = session.type(afterFirstBack, "dune 2", now = 1_000L).state
        assertEquals(0, afterType.imeBackCount)

        // Two consecutive Back presses close the stale field.
        val afterSecondBack = session.onKeySent(afterFirstBack, V2Key.BACK)
        assertNull(afterSecondBack.ime, "second consecutive Back leaves the search box")
    }
}
