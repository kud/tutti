package io.kud.tutti.ui.remote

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
        assertEquals(listOf(PowerChoice(io.kud.tutti.controller.PowerTarget.TV, on = false)), choices)
    }

    @Test
    fun powerGreetingUsesBarPhraseForSoundbarOnly() {
        val line = pickPowerGreeting(
            target = io.kud.tutti.controller.PowerTarget.BAR,
            lines = listOf("Showtime.", "Hello, screen."),
            barLine = "Sound on.",
            lastLine = null,
            random = kotlin.random.Random(0),
        )
        assertEquals("Sound on.", line)
    }

    @Test
    fun powerGreetingAvoidsImmediateRepeat() {
        val lines = listOf("Showtime.", "Hello, screen.")
        repeat(10) { seed ->
            val next = pickPowerGreeting(
                target = io.kud.tutti.controller.PowerTarget.TV,
                lines = lines,
                barLine = "Sound on.",
                lastLine = "Showtime.",
                random = kotlin.random.Random(seed),
            )
            assertEquals("Hello, screen.", next)
        }
    }
}
