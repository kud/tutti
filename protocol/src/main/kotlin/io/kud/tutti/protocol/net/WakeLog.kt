package io.kud.tutti.protocol.net

/**
 * Says why the reconnect loops were woken, without flooding the event log: the first emission of a
 * cause speaks, the ones of the same cause within [windowMs] are counted and reported with the next
 * line. A kick fires every few seconds while a wake or a launch waits; one line per window is enough
 * to tell "retain" from "network" from "kick" afterwards. Causes are fixed words, never data.
 * Not thread-safe by itself: [note] is synchronised.
 */
class WakeLog(private val windowMs: Long = WINDOW_MS) {
    private class Seen(var at: Long, var held: Int)

    private val seen = HashMap<String, Seen>()

    /** The line to log for a wake emitted for [cause] at [nowMs], or null while it is held back. */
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

/**
 * What the phone says about its own state when a connect fails, to tell "the LAN is gone" from "the
 * OS is holding the app back": each fact null when it could not be read. Never a name or an address.
 */
data class LanFacts(
    /** Whether Android's active network is the bound LAN network; null with no LAN network bound. */
    val activeIsBound: Boolean?,
    /** Whether the bound LAN network still has the Wi-Fi transport; null with none bound. */
    val boundHasWifi: Boolean?,
    val deviceIdle: Boolean?,
    val powerSave: Boolean?,
    val backgroundRestricted: Boolean?,
) {
    /** "lan: active is bound yes, bound wifi yes, doze no, power save no, background restricted no". */
    fun line(): String = "lan: active is bound ${yn(activeIsBound)}, bound wifi ${yn(boundHasWifi)}, " +
        "doze ${yn(deviceIdle)}, power save ${yn(powerSave)}, background restricted ${yn(backgroundRestricted)}"

    private fun yn(v: Boolean?) = when (v) {
        true -> "yes"
        false -> "no"
        null -> "?"
    }
}
