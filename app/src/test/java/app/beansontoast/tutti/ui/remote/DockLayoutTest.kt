package app.beansontoast.tutti.ui.remote

import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.platform.data.DockSlot
import org.junit.Assert.assertEquals
import org.junit.Test

class DockLayoutTest {

    private val night = DockSlot(DockAction.ToggleBar("audio.nightmode"))
    private val voice = DockSlot(DockAction.ToggleBar("audio.voiceenhancer"))
    private val empty = DockSlot()

    @Test
    fun theDefaultDockIsOneRowLedByAppsAndKeys() {
        // Erwann, 2026-10-25: no "+ Add" slots on the remote; 2026-10-28: Apps and Keys are pins.
        val dock = DockConfig()
        assertEquals(DockAction.OpenApps, dock.slot(0).primary)
        assertEquals(DockAction.OpenKeys, dock.slot(1).primary)
        val shown = shownPins(dock)
        assertEquals(listOf(listOf(listOf(0, 1, 2, 3))), shown)
        assertEquals(4, dockSpan(shown))
        assertEquals(1, dockRows(shown))
    }

    @Test
    fun aGapKeepsEachPinItsOwnSlot() {
        val shown = shownPins(DockConfig(slots = listOf(night, empty, voice, empty)))
        assertEquals(listOf(listOf(listOf(0, null, 2))), shown)
    }

    @Test
    fun theSeventhSlotStartsTheSecondRow() {
        val slots = List(6) { night } + listOf(voice)
        val shown = shownPins(DockConfig(slots = slots))
        assertEquals(listOf(listOf((0..5).toList(), listOf(6))), shown)
        assertEquals(DockConfig.ROW, dockSpan(shown))
        assertEquals(2, dockRows(shown))
    }

    @Test
    fun anEmptyRowIsLeftOutAndTheDockIsOnePage() {
        // Only row two holds a pin: the dock is one row high. Anything past twelve is never drawn.
        val slots = List(6) { empty } + listOf(empty, night) + List(4) { empty } + listOf(voice)
        val shown = shownPins(DockConfig(slots = slots))
        assertEquals(listOf(listOf(listOf(null, 7))), shown)
        assertEquals(1, dockRows(shown))
        assertEquals(2, dockSpan(shown))
        assertEquals(DockConfig.PAGE_SIZE, DockConfig.ROW * DockConfig.ROWS)
    }

    @Test
    fun aPinPlacedCentralStaysCentral() {
        // Erwann, 2026-10-30: row two as places 8 to 11, 7 and 12 left empty, on purpose.
        val slots = List(6) { night } + listOf(empty) + List(4) { voice } + listOf(empty)
        val shown = shownPins(DockConfig(slots = slots))
        assertEquals(listOf((0..5).toList(), listOf(null, 7, 8, 9, 10)), shown.single())
        assertEquals(DockConfig.ROW, dockSpan(shown))
    }

    @Test
    fun aLongPressOnlySlotStillShows() {
        val holdOnly = DockSlot(secondary = DockAction.ToggleBar("audio.nightmode"))
        assertEquals(listOf(listOf(listOf(null, 1))), shownPins(DockConfig(slots = listOf(empty, holdOnly))))
    }

    @Test
    fun anEmptyDockShowsNoPins() {
        val shown = shownPins(DockConfig(slots = List(4) { empty }))
        assertEquals(emptyList<List<List<Int?>>>(), shown)
        assertEquals(0, dockSpan(shown))
        assertEquals(0, dockRows(shown))
    }
}
