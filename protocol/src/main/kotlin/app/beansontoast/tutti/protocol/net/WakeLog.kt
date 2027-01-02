package app.beansontoast.tutti.protocol.net

/**
 * Says why the reconnect loops were woken, without flooding the event log: the first wake of a
 * cause speaks, the ones of the same cause within [windowMs] are counted and reported with the next
 * line. A kick fires every few seconds while a wake or a launch waits; one line per window is enough
 * to tell "retain" from "network" from "kick" afterwards. Causes are fixed words, never data.
 */
class WakeLog(private val windowMs: Long = WINDOW_MS) {
    private class Seen(val at: Long, var held: Int)

    private val seen = HashMap<String, Seen>()

    /** The line to log for a wake for [cause] at [nowMs], or null while it is held back. */
    @Synchronized
    fun note(cause: String, nowMs: Long): String? {
        val last = seen[cause]
        if (last != null && nowMs - last.at < windowMs) {
            last.held++
            return null
        }
        val held = last?.held ?: 0
        seen[cause] = Seen(nowMs, 0)
        return "wake: $cause" + if (held > 0) " (+$held more since the last line)" else ""
    }

    companion object {
        const val WINDOW_MS = 30_000L
    }
}
