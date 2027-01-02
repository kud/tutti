package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage

/**
 * The last [capacity] typing frames on the Remote v2 link, both ways, for the diagnostic report:
 * edits, key presses, the TV's keyboard starting, show requests, with their counters, lengths
 * and carets, and the counters tutti will use next. Never the text itself (a field can be a
 * password): only its length. Everything else on the link (pings, volume) stays out.
 */
class ImeWireLog(private val capacity: Int = 60) {
    private val entries = ArrayDeque<String>()
    private var origin: Long? = null

    fun sent(message: RemoteMessage, at: Long) = describe(message)?.let { record("tx $it", at) }

    /** A frame from the TV, and the counters and session state it left tutti with. */
    fun received(message: RemoteMessage, after: RemoteState, at: Long) = describe(message)?.let {
        record("rx $it → use ime=${after.imeCounter} field=${after.fieldCounter}${flags(after)}", at)
    }

    fun lines(): List<String> = synchronized(entries) { entries.toList() }

    private fun record(text: String, at: Long) = synchronized(entries) {
        val start = origin ?: at.also { origin = it }
        entries.addLast("+${at - start}ms $text")
        while (entries.size > capacity) entries.removeFirst()
    }

    private fun flags(s: RemoteState): String = buildString {
        if (s.imeSession) append(" session")
        if (s.imeProbing) append(" probing")
        if (s.imeAnswered) append(" answered")
        if (s.imeDeaf) append(" keys")
        if (s.imeEchoCounters) append(" echo-counters")
        if (s.ime != null) append(" field-open")
    }

    companion object {
        /** One line for a typing frame, or null for anything else. */
        fun describe(m: RemoteMessage): String? {
            m.remote_ime_batch_edit?.let { e ->
                val f = e.edit_info.lastOrNull()?.text_field_status
                return "edit ime=${e.ime_counter} field=${e.field_counter} len=${f?.value_?.length ?: 0} caret=${f?.start ?: 0}/${f?.end ?: 0}"
            }
            m.remote_key_inject?.let { k -> return "key ${k.key_code.value} ${k.direction.name}" }
            m.remote_ime_key_inject?.let { i ->
                val f = i.text_field_status
                val field = if (f == null) "no field" else "field=${f.counter_field} len=${f.value_.length} label=${f.label.length}ch"
                return "keyboard app=${i.app_info?.app_package.orEmpty()} counter=${i.app_info?.counter ?: 0} $field"
            }
            m.remote_ime_show_request?.let { s ->
                val f = s.remote_text_field_status ?: return "show (no field)"
                return "show field=${f.counter_field} len=${f.value_.length} caret=${f.start}/${f.end} int5=${f.int5} label=${f.label.length}ch"
            }
            return null
        }
    }
}
