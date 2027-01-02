package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class BlockedNetworksTest {
    private val label = "wifi, validated"

    @Test
    fun `only a flip speaks, and not blocked is the baseline`() {
        val networks = BlockedNetworks()
        assertNull(networks.changed(1, label, isBlocked = false))
        assertEquals("network: lan wifi, validated, blocked for this app by the system", networks.changed(1, label, isBlocked = true))
        assertNull(networks.changed(1, label, isBlocked = true))
        assertEquals("network: lan wifi, validated, no longer blocked for this app", networks.changed(1, label, isBlocked = false))
        assertNull(networks.changed(1, label, isBlocked = false))
    }

    @Test
    fun `each network has its own flag, dropped when it is lost`() {
        val networks = BlockedNetworks()
        networks.changed(1, label, isBlocked = true)
        assertEquals(true, networks.isBlocked(1))
        assertEquals(false, networks.isBlocked(2))
        assertEquals(true, networks.anyBlocked())
        assertNull(networks.changed(2, label, isBlocked = false))
        networks.lost(1)
        assertEquals(false, networks.isBlocked(1))
        assertEquals(false, networks.anyBlocked())
        assertNull(networks.changed(1, label, isBlocked = false))
    }
}
