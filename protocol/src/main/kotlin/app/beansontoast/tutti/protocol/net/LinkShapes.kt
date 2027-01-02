package app.beansontoast.tutti.protocol.net

/**
 * What a network's LinkProperties carry, as far as the log cares: the interface name and the
 * address and route sets. Compared and counted, never written out.
 */
data class LinkShape(val iface: String?, val addresses: Set<String>, val routes: Set<String>)

/**
 * Says when a LAN network's LinkProperties change, so an address renewal or a route change can be
 * told from a router's fault. [LanLink] only speaks when a device moves to another network; this
 * speaks for the change itself. The first sighting of a network is the baseline. Log lines only;
 * nothing decides on it. Not thread-safe: the caller serialises calls.
 */
class LinkShapes {
    private val seen = HashMap<Long, LinkShape>()

    /** The line to log when the shape of the network [handle] changes, or null. [label] is [NetView.label]. */
    fun changed(handle: Long, label: String, shape: LinkShape): String? {
        val was = seen.put(handle, shape) ?: return null
        if (was == shape) return null
        val parts = listOf(
            if (was.iface != shape.iface) "interface changed" else "interface same",
            part("addresses", was.addresses, shape.addresses),
            part("routes", was.routes, shape.routes),
        )
        return "network: lan $label, link properties changed: ${parts.joinToString(", ")}"
    }

    /** The network is gone: its shape goes with it. */
    fun lost(handle: Long) {
        seen.remove(handle)
    }

    private fun part(noun: String, was: Set<String>, now: Set<String>): String =
        if (was == now) "$noun same" else "$noun changed (${was.size} -> ${now.size})"
}
