package app.beansontoast.tutti.protocol.net

/**
 * Which LAN networks the system blocks for this app (a background restriction, data saver, a
 * firewall rule), so an outage it causes can be told from a router's. Only a flip speaks: not
 * blocked is the baseline. Log lines only; nothing decides on it. Not thread-safe: the caller
 * serialises calls.
 */
class BlockedNetworks {
    private val blocked = HashSet<Long>()

    /** The line to log when the flag of the network [handle] flips, or null. [label] is [NetView.label]. */
    fun changed(handle: Long, label: String, isBlocked: Boolean): String? {
        val flipped = if (isBlocked) blocked.add(handle) else blocked.remove(handle)
        if (!flipped) return null
        return "network: lan $label, " + if (isBlocked) "blocked for this app by the system" else "no longer blocked for this app"
    }

    /** The network is gone: its flag goes with it. */
    fun lost(handle: Long) {
        blocked.remove(handle)
    }

    /** True when the system currently blocks [handle] for this app. */
    fun isBlocked(handle: Long): Boolean = handle in blocked

    /** True when at least one LAN network is currently blocked for this app. */
    fun anyBlocked(): Boolean = blocked.isNotEmpty()
}
