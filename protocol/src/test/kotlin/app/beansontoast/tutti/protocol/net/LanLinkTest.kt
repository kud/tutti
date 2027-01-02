package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LanLinkTest {
    private val wifi = NetView(setOf(NetKind.WIFI), validated = true)
    private val wifiUnvalidated = NetView(setOf(NetKind.WIFI), validated = false)
    private val ethernet = NetView(setOf(NetKind.ETHERNET), validated = true)
    private val cellular = NetView(setOf(NetKind.CELLULAR), validated = true)

    // Invented documentation addresses only (RFC 5737): no real network in tests.
    private val tv = "192.0.2.20"
    private val homeReach = LanReach(subnets = listOfNotNull(IpPrefix.of("192.0.2.31", 24)))
    private val vmReach = LanReach(subnets = listOfNotNull(IpPrefix.of("198.51.100.1", 24)))

    @Test
    fun `the first covering lan network carries the device and wakes the loops`() {
        val link = LanLink()
        val step = link.lanAvailable(1, wifi, homeReach)
        assertNull(step.drop)
        assertTrue(step.wake)
        assertEquals(1L, link.route(tv).handle)
    }

    @Test
    fun `an ethernet vm without a route to the tv loses to the wifi that has one`() {
        // The 2026-12-18 field report: the terminal VM's Ethernet came first and took every socket.
        val link = LanLink()
        link.lanAvailable(7, ethernet, vmReach)
        link.lanAvailable(1, wifi, homeReach)
        val route = link.route(tv)
        assertEquals(1L, route.handle)
        assertNotNull(route.log)
        assertTrue(route.log!!.contains("wifi, validated"), route.log)
        assertTrue(route.log!!.contains("ethernet, validated (no subnet or route covers the device)"), route.log)
    }

    @Test
    fun `the vm first and the wifi later moves the device to the wifi`() {
        val link = LanLink()
        link.lanAvailable(7, ethernet, vmReach)
        assertNull(link.route(tv).handle, "the vm does not cover the tv: unbound")
        val step = link.lanAvailable(1, wifi, homeReach)
        assertNull(step.drop, "nothing rode a lan network: nothing to drop")
        assertTrue(step.wake)
        assertEquals(1L, link.routeOf(tv))
    }

    @Test
    fun `only wifi covering the tv carries it`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        assertEquals(1L, link.route(tv).handle)
    }

    @Test
    fun `a route covers the tv as well as a subnet, a default route never does`() {
        val routed = LanReach(routes = listOfNotNull(IpPrefix.of("192.0.2.0", 24)))
        val defaultOnly = LanReach(subnets = vmReach.subnets, routes = listOfNotNull(IpPrefix.of("0.0.0.0", 0)))
        val link = LanLink()
        link.lanAvailable(7, ethernet, defaultOnly)
        assertNull(link.route(tv).handle)
        link.lanAvailable(2, ethernet, routed)
        assertEquals(2L, link.route(tv).handle)
    }

    @Test
    fun `no covering network leaves the sockets unbound`() {
        val link = LanLink()
        link.lanAvailable(7, ethernet, vmReach)
        val route = link.route(tv)
        assertNull(route.handle)
        assertTrue(route.log!!.contains("left unbound"), route.log)
        assertNull(LanLink().route(tv).handle, "no lan network at all: unbound")
    }

    @Test
    fun `addresses not known yet cover nothing, and the device moves once they are`() {
        val link = LanLink()
        link.lanAvailable(1, wifi)
        assertNull(link.route(tv).handle)
        val step = link.lanReach(1, homeReach)
        assertNull(step.drop)
        assertTrue(step.wake)
        assertEquals(1L, link.routeOf(tv))
    }

    @Test
    fun `a device stays on its network while it still covers it`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        link.route(tv)
        val step = link.lanAvailable(2, ethernet, homeReach)
        assertNull(step.drop)
        assertEquals(1L, link.route(tv).handle)
        assertNull(link.route(tv).log, "no change, no line")
    }

    @Test
    fun `network unreachable passes that network over for the device`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        assertEquals(1L, link.route(tv).handle)
        val step = link.unreachable(tv, 1)
        assertNotNull(step.log)
        assertNull(step.drop)
        assertNull(link.route(tv).handle)
        assertEquals(LanLink.Step.NONE, link.unreachable(tv, 1))
        // New addresses on that network: worth another try.
        link.lanReach(1, LanReach(subnets = homeReach.subnets + vmReach.subnets))
        assertEquals(1L, link.route(tv).handle)
    }

    @Test
    fun `a default flip to cellular and back never drops the links`() {
        // The 2026-11-12 pattern: wifi loses validation, the default goes to cellular, then comes back.
        val link = LanLink()
        link.defaultChanged(1, wifi)
        link.lanAvailable(1, wifi, homeReach)
        link.route(tv)
        assertNull(link.lanCapabilities(1, wifiUnvalidated).drop)
        val away = link.defaultChanged(2, cellular)
        assertNull(away.drop)
        assertFalse(away.wake, "links are bound to the lan: nothing to retry")
        assertNull(link.lanCapabilities(1, wifi).drop)
        assertNull(link.defaultChanged(1, wifi).drop)
        assertEquals(1L, link.routeOf(tv))
    }

    @Test
    fun `losing the network a device rides drops the links and unbinds`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        link.route(tv)
        val step = link.lanLost(1)
        assertNotNull(step.drop)
        assertNull(link.routeOf(tv))
    }

    @Test
    fun `losing a network no device rides drops nothing`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        link.lanAvailable(7, ethernet, vmReach)
        link.route(tv)
        assertNull(link.lanLost(7).drop)
        assertEquals(LanLink.Step.NONE, link.lanLost(9))
        assertEquals(1L, link.routeOf(tv))
    }

    @Test
    fun `a network that stops covering the device moves it and drops the links`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        link.lanAvailable(2, ethernet, LanReach(routes = homeReach.subnets))
        link.route(tv)
        val step = link.lanReach(1, vmReach)
        assertNotNull(step.drop)
        assertEquals(2L, link.routeOf(tv))
    }

    @Test
    fun `the same lan network offered again changes nothing`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        assertEquals(LanLink.Step.NONE, link.lanAvailable(1, wifi, homeReach))
    }

    @Test
    fun `with no lan network a new default is worth a retry, never a drop`() {
        val link = LanLink()
        val step = link.defaultChanged(3, wifi)
        assertNull(step.drop)
        assertTrue(step.wake)
    }

    @Test
    fun `validation flips are logged once each, other capability changes not at all`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        link.route(tv)
        assertNull(link.lanCapabilities(1, wifi).log)
        assertNotNull(link.lanCapabilities(1, wifiUnvalidated).log)
        assertNull(link.lanCapabilities(1, wifiUnvalidated).log)
        link.defaultChanged(1, wifi)
        assertNull(link.defaultCapabilities(1, wifi).log)
        assertNotNull(link.defaultCapabilities(1, wifiUnvalidated).log)
    }

    @Test
    fun `log lines name transports, validation and reasons, never an address or a handle`() {
        val link = LanLink()
        val lines = listOfNotNull(
            link.lanAvailable(42, wifi, homeReach).log,
            link.lanAvailable(44, ethernet, vmReach).log,
            link.route(tv).log,
            link.defaultChanged(43, cellular).log,
            link.lanCapabilities(42, wifiUnvalidated).log,
            link.unreachable(tv, 42).log,
            link.lanLost(44).log,
            link.lanLost(42).log,
        )
        assertEquals(8, lines.size)
        for (line in lines) {
            assertFalse(Regex("\\d").containsMatchIn(line), "no handle, address or number in \"$line\"")
            assertTrue(line.startsWith("network: "), line)
        }
        assertEquals("wifi, unvalidated", wifiUnvalidated.label)
    }

    @Test
    fun `prefixes match on whole and partial bytes, and only their own family`() {
        val tvBytes = IpAddress.parse(tv)!!
        assertTrue(IpPrefix.of("192.0.2.0", 24)!!.contains(tvBytes))
        assertTrue(IpPrefix.of("192.0.2.16", 28)!!.contains(tvBytes))
        assertFalse(IpPrefix.of("192.0.2.32", 28)!!.contains(tvBytes))
        assertFalse(IpPrefix.of("0.0.0.0", 0)!!.contains(tvBytes))
        assertFalse(IpPrefix.of("2001:db8::1", 64)!!.contains(tvBytes))
        assertTrue(IpPrefix.of("2001:db8::", 64)!!.contains(IpAddress.parse("[2001:db8::20]")!!))
        assertNull(IpAddress.parse("tv.local"))
        assertNull(IpAddress.parse("192.0.2.256"))
    }

    @Test
    fun `network unreachable is told apart from other failures`() {
        val android = java.net.ConnectException("failed to connect: connect failed: ENETUNREACH (Network is unreachable)")
        assertTrue(NetErrors.isNetworkUnreachable(java.io.IOException("wrapped", android)))
        assertTrue(NetErrors.isNetworkUnreachable(java.net.NoRouteToHostException("Network is unreachable (connect failed)")))
        assertFalse(NetErrors.isNetworkUnreachable(java.net.SocketTimeoutException("connect timed out")))
    }

    @Test
    fun `two missed polls are tolerated, the third reads unreachable`() {
        var misses = 0
        misses = PollMisses.next(misses, answered = false)
        assertFalse(PollMisses.unreachable(misses))
        misses = PollMisses.next(misses, answered = false)
        assertFalse(PollMisses.unreachable(misses))
        misses = PollMisses.next(misses, answered = false)
        assertTrue(PollMisses.unreachable(misses))
        assertEquals(0, PollMisses.next(misses, answered = true))
    }

    @Test
    fun `transient network unreachable expires after ttl and restores wifi binding`() {
        var now = 1_000L
        val link = LanLink(clock = { now }, refusedTtlMs = 60_000L)
        link.lanAvailable(1, wifi, homeReach)
        assertEquals(1L, link.route(tv).handle)
        link.unreachable(tv, 1)
        assertNull(link.route(tv).handle)

        now += 59_999L
        assertNull(link.route(tv).handle)

        now += 1L
        assertEquals(1L, link.route(tv).handle)
    }

    @Test
    fun `clearRefused restores wifi binding immediately and wakes loops`() {
        val link = LanLink()
        link.lanAvailable(1, wifi, homeReach)
        assertEquals(1L, link.route(tv).handle)
        link.unreachable(tv, 1)
        assertNull(link.route(tv).handle)

        val step = link.clearRefused()
        assertTrue(step.wake)
        assertEquals(1L, link.routeOf(tv))
        assertEquals(LanLink.Step.NONE, link.clearRefused())
    }
}
