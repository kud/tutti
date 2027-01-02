package app.beansontoast.tutti.protocol.atv

/**
 * The phone's text held while typing goes on, sent as one change once the thumbs pause
 * (Erwann, 2026-12-18): letters appearing one by one on the TV while he types on the phone is
 * uncomfortable, he looks at the TV at the end, and apps such as Nuvio search again on every
 * character. [quietMs] after the last change the newest text is due; 0 sends every change at once.
 * Not thread-safe: the caller holds its own lock.
 */
class TypeDebounce(val quietMs: Long) {
    private var pending: String? = null
    private var lastAt = 0L

    /** The phone now reads [text]: returned to send at once when there is no quiet period, else held. */
    fun typed(text: String, now: Long): String? {
        if (quietMs <= 0) return text
        pending = text
        lastAt = now
        return null
    }

    /** The held text once [quietMs] has passed since the last change, taken; null before that. */
    fun due(now: Long): String? {
        val text = pending ?: return null
        if (now - lastAt < quietMs) return null
        pending = null
        return text
    }

    /** Enter, leaving the keyboard, the TV changing field: the held text now, whatever the time. */
    fun flush(): String? = pending.also { pending = null }

    val holding: Boolean get() = pending != null
}
