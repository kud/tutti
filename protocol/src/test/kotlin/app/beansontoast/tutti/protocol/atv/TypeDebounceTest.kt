package app.beansontoast.tutti.protocol.atv

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TypeDebounceTest {
    private val session = RemoteSession()

    private fun field(): RemoteState = RemoteState(
        ready = true,
        currentApp = "com.example.tv",
        imeSession = true,
        imeCounter = 7,
        imeCounterOwn = true,
        fieldCounter = 3,
        ime = ImeField("", "Search", 0, 0),
    )

    @Test
    fun `a burst of typing becomes one edit after the quiet period`() {
        val debounce = TypeDebounce(quietMs = 500)
        val word = "nuvio searches less"
        var now = 0L
        word.indices.forEach { i ->
            now += 40
            assertNull(debounce.typed(word.take(i + 1), now), "nothing goes while typing")
            assertNull(debounce.due(now))
        }
        assertNull(debounce.due(now + 499))
        val text = debounce.due(now + 500)
        assertEquals(word, text)
        assertNull(debounce.due(now + 1_000), "sent once")
        val edits = session.type(field(), text!!, now + 500).messages
        assertEquals(1, edits.size)
        assertEquals(word, edits.single().remote_ime_batch_edit!!.edit_info.single().text_field_status!!.value_)
    }

    @Test
    fun `flush hands over the held text at once, and only once`() {
        val debounce = TypeDebounce(quietMs = 500)
        debounce.typed("abc", 0)
        assertTrue(debounce.holding)
        assertEquals("abc", debounce.flush())
        assertNull(debounce.flush())
        assertNull(debounce.due(10_000))
    }

    @Test
    fun `no quiet period sends every change at once`() {
        val debounce = TypeDebounce(quietMs = 0)
        assertEquals("a", debounce.typed("a", 0))
        assertEquals("ab", debounce.typed("ab", 1))
        assertNull(debounce.flush())
    }
}
