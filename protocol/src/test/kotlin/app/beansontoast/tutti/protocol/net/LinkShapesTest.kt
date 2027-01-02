package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class LinkShapesTest {
    private val shape = LinkShape("wlan0", setOf("192.168.1.20/24", "fe80::1/64"), setOf("192.168.1.0/24"))

    @Test
    fun `the first sighting and an unchanged shape say nothing`() {
        val shapes = LinkShapes()
        assertNull(shapes.changed(1, "wifi, validated", shape))
        assertNull(shapes.changed(1, "wifi, validated", shape.copy()))
    }

    @Test
    fun `a change is told by counts, never by values`() {
        val shapes = LinkShapes()
        shapes.changed(1, "wifi, validated", shape)
        val line = shapes.changed(1, "wifi, validated", shape.copy(addresses = setOf("192.168.1.21/24")))
        assertEquals(
            "network: lan wifi, validated, link properties changed: interface same, addresses changed (2 -> 1), routes same",
            line,
        )
    }

    @Test
    fun `an interface rename is told without naming it`() {
        val shapes = LinkShapes()
        shapes.changed(1, "ethernet, unvalidated", shape)
        val line = shapes.changed(1, "ethernet, unvalidated", shape.copy(iface = "eth7", routes = emptySet()))
        assertEquals(
            "network: lan ethernet, unvalidated, link properties changed: interface changed, addresses same, routes changed (1 -> 0)",
            line,
        )
    }

    @Test
    fun `each network keeps its own baseline, forgotten once lost`() {
        val shapes = LinkShapes()
        shapes.changed(1, "wifi, validated", shape)
        assertNull(shapes.changed(2, "ethernet, validated", shape.copy(iface = "eth0")))
        shapes.lost(1)
        assertNull(shapes.changed(1, "wifi, validated", shape.copy(addresses = emptySet())))
    }
}
