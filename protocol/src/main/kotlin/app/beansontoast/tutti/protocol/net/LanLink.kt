package app.beansontoast.tutti.protocol.net

/** What a network carries, as far as the link rules care. Never a name, an address or an id. */
enum class NetKind(val label: String) { WIFI("wifi"), ETHERNET("ethernet"), CELLULAR("cellular"), VPN("vpn"), OTHER("other") }

/** A network as [LanLink] sees it: its transports and whether Android validated it. */
data class NetView(val kinds: Set<NetKind>, val validated: Boolean) {
    /** "wifi, validated": what the event log may say about a network. */
    val label: String
        get() = (kinds.ifEmpty { setOf(NetKind.OTHER) }.sortedBy { it.ordinal }.joinToString("+") { it.label }) +
            if (validated) ", validated" else ", unvalidated"
}

/**
 * Which network the LAN sockets to each device ride, and when a change to it ends the links.
 *
 * Every socket to the TV and the bar is bound to a Wi-Fi or Ethernet network that carries the
 * living room (a "LAN network"), never left to follow Android's default network. The default
 * flips to cellular whenever Wi-Fi briefly loses validation ("switch to mobile data"), and an
 * unbound socket to a private address then leaves over cellular and times out until Wi-Fi is
 * default again: 10 to 50 s with every plane down, on 2026-11-12 (dev.10, Android 17), repeating
 * every 20 to 70 s while the app was in front. A default flip says nothing about the living room,
 * so it never drops a link; only the network a device rides going away or changing does.
 *
 * A LAN network is used for a device only when its subnets or routes cover the device's address
 * ([LanReach]). On 2026-12-18 (0.3.3, Pixel, Android 17) the phone also had an Ethernet network
 * from its Linux terminal VM: Android offered it first, every socket was bound to it, and every
 * connect failed at once with ENETUNREACH while Wi-Fi reached the TV. So every LAN network on
 * offer is tracked, each device rides one that covers it (the one it already rides, else the most
 * specific, validated, Wi-Fi first), and with none covering its sockets stay unbound and follow
 * the default. A network that answered ENETUNREACH for a device is passed over for it until that
 * network's addresses change ([unreachable]).
 *
 * Handles are opaque (the platform's network handle) and devices are keyed by their address:
 * compared, never logged. Not thread-safe: the caller serialises calls.
 */
class LanLink(
    private val clock: () -> Long = { System.nanoTime() / 1_000_000L },
    private val refusedTtlMs: Long = REFUSED_TTL_MS,
) {
    /** What the caller does after an event: drop the links (and why), end reconnect backoffs, log a line. */
    data class Step(val drop: String? = null, val wake: Boolean = false, val log: String? = null) {
        companion object {
            val NONE = Step()
        }
    }

    /** The network sockets to a device ride ([handle], null: unbound, on the default), and the line to log when it changed. */
    data class Route(val handle: Long?, val log: String?)

    private class Offer(var view: NetView, var reach: LanReach)

    /** LAN networks on offer, oldest first. */
    private val offers = LinkedHashMap<Long, Offer>()

    /** Per device address, the network its sockets ride now (null: unbound), for devices seen by [route]. */
    private val routes = LinkedHashMap<String, Long?>()

    /** (device address, network) pairs that answered ENETUNREACH, stamped with [clock] so transient faults expire. */
    private val refused = HashMap<Pair<String, Long>, Long>()

    private var defaultHandle: Long? = null
    private var defaultView: NetView? = null

    /** Networks on offer, for tests and diagnostics. */
    val offered: Set<Long> get() = offers.keys.toSet()

    /** The network sockets to [target] ride now, without choosing again; null: unbound. */
    fun routeOf(target: String): Long? = routes[target]

    /**
     * The network for a new socket to [target] (an IP literal). Keeps the device on the network it
     * rides while that one still covers it; logs only when the choice changes.
     */
    fun route(target: String): Route {
        pruneRefused()
        val had = routes.containsKey(target)
        val before = routes[target]
        val choice = choose(target, before)
        if (!had && routes.size >= MAX_DEVICES) routes.remove(routes.keys.first())
        routes[target] = choice.handle
        return Route(choice.handle, choice.log.takeIf { !had || before != choice.handle })
    }

    /** A LAN network is on offer (again), with what it reaches if already known. */
    fun lanAvailable(handle: Long, view: NetView, reach: LanReach = LanReach.UNKNOWN): Step {
        pruneRefused()
        val known = offers[handle]
        if (known != null) {
            known.view = view
            if (!reach.known || reach == known.reach) return Step.NONE
            return lanReach(handle, reach)
        }
        offers[handle] = Offer(view, reach)
        val moved = reroute()
        // Sockets opened meanwhile may have had no covering network: the loops should try now.
        return Step(
            drop = moved.drop,
            wake = true,
            log = "network: lan ${view.label} available, ${reachLabel(reach)}" + moved.suffix,
        )
    }

    /** What a LAN network reaches changed (Android's LinkProperties): devices move off it if it no longer covers them. */
    fun lanReach(handle: Long, reach: LanReach): Step {
        pruneRefused()
        val offer = offers[handle] ?: return Step.NONE
        val cleared = refused.keys.removeAll { it.second == handle }
        if (offer.reach == reach) {
            if (!cleared) return Step.NONE
            val moved = reroute()
            if (moved.suffix.isEmpty()) return Step(wake = moved.wake)
            return Step(drop = moved.drop, wake = moved.wake, log = "network: lan ${offer.view.label} refreshed" + moved.suffix)
        }
        offer.reach = reach
        val moved = reroute()
        if (moved.suffix.isEmpty()) return Step(wake = moved.wake)
        return Step(drop = moved.drop, wake = moved.wake, log = "network: lan ${offer.view.label} now ${reachLabel(reach)}" + moved.suffix)
    }

    /** A LAN network is gone: links riding it drop, and their devices move to another covering network or unbound. */
    fun lanLost(handle: Long): Step {
        val offer = offers.remove(handle) ?: return Step.NONE
        refused.keys.removeAll { it.second == handle }
        val rode = routes.values.any { it == handle }
        val moved = reroute()
        if (!rode) return Step(log = "network: lan ${offer.view.label} lost, no device rode it" + moved.suffix)
        return Step(
            drop = "the lan network was lost",
            wake = moved.wake,
            log = "network: lan ${offer.view.label} lost, links dropped" + moved.suffix,
        )
    }

    /** Capabilities of a LAN network changed: logged only when validation flips on one a device rides. */
    fun lanCapabilities(handle: Long, view: NetView): Step {
        val offer = offers[handle] ?: return Step.NONE
        val was = offer.view
        offer.view = view
        if (was.validated == view.validated || routes.values.none { it == handle }) return Step.NONE
        return Step(log = "network: lan now ${view.label}, links kept")
    }

    /**
     * A bound socket to [target] on [handle] failed with ENETUNREACH: that network cannot reach
     * the device whatever its addresses say. Passed over for it temporarily ([refusedTtlMs]); the
     * caller retries unbound.
     */
    fun unreachable(target: String, handle: Long): Step {
        pruneRefused()
        val key = target to handle
        if (key in refused) return Step.NONE
        refused[key] = clock()
        val label = offers[handle]?.view?.label ?: "?"
        if (routes[target] != handle) return Step(log = "network: lan $label could not reach a device (network unreachable), passed over for it")
        val choice = choose(target, null)
        routes[target] = choice.handle
        return Step(log = "network: lan $label could not reach a device (network unreachable); " + choice.log.removePrefix("network: "))
    }

    /**
     * Clears transient ENETUNREACH refusals (for [handle], or every network when null), e.g. on
     * foreground return or when Android lifts a background network block, and re-routes devices.
     */
    fun clearRefused(handle: Long? = null): Step {
        val cleared = if (handle == null) {
            val had = refused.isNotEmpty()
            refused.clear()
            had
        } else {
            refused.keys.removeAll { it.second == handle }
        }
        if (!cleared) return Step.NONE
        val moved = reroute()
        if (moved.suffix.isEmpty()) return Step(wake = moved.wake)
        return Step(drop = moved.drop, wake = moved.wake, log = "network: cleared transient refusal" + moved.suffix)
    }

    /**
     * Android's default network changed (or is gone, [handle] null). Never a drop: links ride their
     * LAN network. A device with no covering network follows the default, so a new one is worth a
     * reconnect attempt.
     */
    fun defaultChanged(handle: Long?, view: NetView?): Step {
        if (handle == defaultHandle) return Step.NONE
        defaultHandle = handle
        defaultView = view
        val now = view?.label ?: "none"
        val riding = routes.values.filterNotNull().distinct().mapNotNull { offers[it]?.view?.label }
        val kept = if (riding.isNotEmpty()) "links kept on lan ${riding.joinToString(" and ")}" else "no lan network covers a device, sockets unbound"
        val unbound = routes.isEmpty() || routes.values.any { it == null }
        return Step(wake = unbound && handle != null, log = "network: default now $now; $kept")
    }

    /** Capabilities of the default network changed: logged only when its validation flips. */
    fun defaultCapabilities(handle: Long, view: NetView): Step {
        if (handle != defaultHandle) return Step.NONE
        val was = defaultView
        defaultView = view
        if (was == null || was.validated == view.validated) return Step.NONE
        return Step(log = "network: default now ${view.label}")
    }

    private fun pruneRefused() {
        if (refused.isEmpty()) return
        val now = clock()
        refused.entries.removeAll { (_, at) -> now - at >= refusedTtlMs || now < at }
    }

    private class Choice(val handle: Long?, val log: String)

    private class Moved(val drop: String?, val wake: Boolean, val suffix: String)

    /** Chooses again for every device seen: a device leaving a network drops the links, one finding a network wakes the loops. */
    private fun reroute(): Moved {
        var drop: String? = null
        var wake = false
        val lines = mutableListOf<String>()
        for (target in routes.keys.toList()) {
            val before = routes[target]
            val choice = choose(target, before)
            if (choice.handle == before) continue
            routes[target] = choice.handle
            lines += choice.log.removePrefix("network: ")
            if (before != null) drop = "the lan network changed"
            if (choice.handle != null) wake = true
        }
        return Moved(drop, wake, lines.joinToString("") { "; $it" })
    }

    private fun choose(target: String, current: Long?): Choice {
        val address = IpAddress.parse(target)
            ?: return Choice(null, "network: a device's address is not an ip literal, its sockets left unbound")
        val reasons = LinkedHashMap<Long, String?>()
        for ((handle, offer) in offers) {
            reasons[handle] = when {
                (target to handle) in refused -> null
                else -> offer.reach.covers(address)
            }
        }
        val covering = reasons.filterValues { it != null }.keys
        val chosen = current?.takeIf { it in covering }
            ?: covering.maxWithOrNull(
                compareBy<Long>(
                    { offers.getValue(it).reach.match(address) },
                    { offers.getValue(it).view.validated },
                    { NetKind.WIFI in offers.getValue(it).view.kinds },
                ).thenByDescending { offers.keys.indexOf(it) },
            )
        val passed = offers.filterKeys { it != chosen }.map { (handle, offer) ->
            val why = when {
                (target to handle) in refused -> "network unreachable before"
                reasons[handle] != null -> "a better match won"
                !offer.reach.known -> "its addresses are not known yet"
                else -> "no subnet or route covers the device"
            }
            "${offer.view.label} ($why)"
        }
        val passedLine = if (passed.isEmpty()) "" else "; passed over " + passed.joinToString(", ")
        if (chosen == null) {
            val none = if (offers.isEmpty()) "no lan network on offer" else "no lan network covers a device"
            return Choice(null, "network: $none, its sockets left unbound on the default$passedLine")
        }
        val offer = offers.getValue(chosen)
        return Choice(chosen, "network: a device rides lan ${offer.view.label}, ${reasons[chosen]}$passedLine")
    }

    private fun reachLabel(reach: LanReach): String = when {
        !reach.known -> "addresses not known yet"
        else -> "with ${count(reach.subnets.size, "subnet")} and ${count(reach.routes.size, "route")}"
    }

    private fun count(n: Int, noun: String): String = when (n) {
        0 -> "no ${noun}s"
        1 -> "one $noun"
        else -> "several ${noun}s"
    }

    companion object {
        /** The TV, the bar and a Cast device or two: more distinct addresses than this is churn. */
        private const val MAX_DEVICES = 8

        /** How long an ENETUNREACH refusal lasts before Wi-Fi is retried on its own. */
        const val REFUSED_TTL_MS = 60_000L
    }
}

/**
 * How many polls in a row may go unanswered before the TV's IP control reads UNREACHABLE.
 * One missed poll is a blip (a Wi-Fi hiccup, a busy TV): a red link and a full rediscovery for
 * it cost more than the 10 s the next poll takes to tell.
 */
object PollMisses {
    const val TOLERATED = 2

    /** The count after a poll: reset by an answer, one more for a miss. */
    fun next(misses: Int, answered: Boolean): Int = if (answered) 0 else misses + 1

    /** True once [misses] in a row are more than the link tolerates. */
    fun unreachable(misses: Int): Boolean = misses > TOLERATED
}
