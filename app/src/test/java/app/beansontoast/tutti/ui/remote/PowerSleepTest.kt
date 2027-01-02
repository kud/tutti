package app.beansontoast.tutti.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PowerSleepTest {
    private fun row(code: String?, rest: Boolean, powered: Boolean?) = sleepTimerRow(code, rest, powered, "down", "standby")

    @Test
    fun noSleepKeyNoRow() {
        assertNull(row(null, rest = true, powered = true))
    }

    @Test
    fun theRowGoesDownWithIpControlAndOnStandby() {
        assertEquals(SleepTimerRow(null), row("AAAA", rest = true, powered = true))
        assertEquals(SleepTimerRow(null), row("AAAA", rest = true, powered = null))
        assertEquals(SleepTimerRow("down"), row("AAAA", rest = false, powered = true))
        assertEquals(SleepTimerRow("standby"), row("AAAA", rest = true, powered = false))
    }

    @Test
    fun theTvAloneGetsTheSheetToo() {
        val choices = powerChoices(hasTv = true, tvPowered = true, hasBar = false, barPowered = null, powered = true)
        assertEquals(listOf(PowerChoice(app.beansontoast.tutti.controller.PowerTarget.TV, on = false)), choices)
    }

    @Test
    fun powerIconRestMatchesStandardPowerArc() {
        val rest = powerArcSpec(on = true, morph = 0f)
        assertEquals(-45f, rest.startAngle, 0.001f)
        assertEquals(270f, rest.sweepAngle, 0.001f)
        assertEquals(12f, rest.centerY, 0.001f)
        assertEquals(8f, rest.radius, 0.001f)
    }

    @Test
    fun powerIconMorphsSymmetricallyForWakeAndSleep() {
        val wake = powerArcSpec(on = true, morph = 1f)
        val sleep = powerArcSpec(on = false, morph = 1f)
        // Both smile and resting mouth stay centred around 90 degrees (bottom of the icon).
        assertEquals(90f, wake.startAngle + wake.sweepAngle / 2f, 0.001f)
        assertEquals(90f, sleep.startAngle + sleep.sweepAngle / 2f, 0.001f)
        assertEquals(true, wake.sweepAngle > sleep.sweepAngle)
    }
}
