package app.beansontoast.tutti.sleep

import app.beansontoast.tutti.protocol.sleep.SleepFade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SleepTimerPlanTest {
    private val endsAt = 10_000_000L
    private val fadeStart = SleepFade.fadeStartsAt(endsAt)

    @Test
    fun waitsBeforeTheFade() {
        assertEquals(SleepStep.Wait, sleepStep(fadeStart - 1, endsAt, null, 40, barOnline = true))
    }

    @Test
    fun firstFadeStepTakesTheBarsLevelAsTheStart() {
        val step = sleepStep(fadeStart, endsAt, null, 40, barOnline = true)
        assertEquals(SleepStep.Lower(SleepFade.volumeAt(fadeStart, endsAt, 40)!!, 40), step)
    }

    @Test
    fun aHandOnTheRailBelowTheFadeWins() {
        assertEquals(SleepStep.Hold(40), sleepStep(fadeStart + 30_000L, endsAt, 40, 5, barOnline = true))
    }

    @Test
    fun aRaisedLevelIsLoweredAgainFromTheOriginalStart() {
        val now = fadeStart + 60_000L
        val step = sleepStep(now, endsAt, 40, 50, barOnline = true)
        assertEquals(SleepStep.Lower(SleepFade.volumeAt(now, endsAt, 40)!!, 40), step)
    }

    @Test
    fun barDownHoldsWithoutGuessing() {
        assertEquals(SleepStep.Hold(null), sleepStep(fadeStart, endsAt, null, 40, barOnline = false))
        assertEquals(SleepStep.Hold(30), sleepStep(fadeStart, endsAt, 30, null, barOnline = true))
    }

    @Test
    fun switchesOffAtTheEndEvenWithTheBarDown() {
        assertEquals(SleepStep.SwitchOff, sleepStep(endsAt, endsAt, 40, 3, barOnline = false))
    }

    @Test
    fun cancelRestoresOnlyMidFadeWithTheBarUp() {
        val waiting = SleepTimerState(endsAt, exact = true, startVolume = null)
        val fading = SleepTimerState(endsAt, exact = true, startVolume = 40)
        assertNull(sleepRestore(null, fadeStart, 20, barOnline = true))
        assertNull(sleepRestore(waiting, fadeStart - 1, 20, barOnline = true))
        assertNull(sleepRestore(fading, fadeStart + 30_000L, 20, barOnline = false))
        assertEquals(40, sleepRestore(fading, fadeStart + 30_000L, 20, barOnline = true))
        // Already back above where it began: left alone.
        assertNull(sleepRestore(fading, fadeStart + 30_000L, 45, barOnline = true))
    }

    @Test
    fun rowIsOfferedWithADeviceAndDownWhenAllIsOff() {
        assertNull(gentleOffRow(hasDevice = false, powered = null, running = null, offReason = "off"))
        assertEquals(GentleOffRow(null, null), gentleOffRow(hasDevice = true, powered = null, running = null, offReason = "off"))
        assertEquals(GentleOffRow(null, "off"), gentleOffRow(hasDevice = true, powered = false, running = null, offReason = "off"))
        val running = SleepTimerState(endsAt, exact = false)
        assertEquals(GentleOffRow(running, null), gentleOffRow(hasDevice = true, powered = false, running = running, offReason = "off"))
    }

    @Test
    fun anInexactTimerTurnsExactOnceTheGrantArrives() {
        val inexact = SleepTimerState(endsAt, exact = false)
        assertEquals(true, needsExactUpgrade(inexact, exactAllowed = true))
        assertEquals(false, needsExactUpgrade(inexact, exactAllowed = false))
        assertEquals(false, needsExactUpgrade(inexact.copy(exact = true), exactAllowed = true))
        assertEquals(false, needsExactUpgrade(null, exactAllowed = true))
    }

    @Test
    fun switchOffWaitsForLoadedEpochAndEveryConfiguredDevice() {
        // Cold start before DataStore loaded or stale epoch from stopped sessions: not ready.
        assertEquals(false, sleepLinksReady(loaded = false, epochMatches = true, hasTv = true, tvOnline = true, restOnline = true, hasBar = true, barOnline = true))
        assertEquals(false, sleepLinksReady(loaded = true, epochMatches = false, hasTv = true, tvOnline = true, restOnline = true, hasBar = true, barOnline = true))
        // Bar connected first while TV is still handshaking: must wait for TV too.
        assertEquals(false, sleepLinksReady(loaded = true, epochMatches = true, hasTv = true, tvOnline = false, restOnline = false, hasBar = true, barOnline = true))
        // TV ready via REST + bar ready: ready.
        assertEquals(true, sleepLinksReady(loaded = true, epochMatches = true, hasTv = true, tvOnline = false, restOnline = true, hasBar = true, barOnline = true))
        // Single-device setups work with just their own device.
        assertEquals(true, sleepLinksReady(loaded = true, epochMatches = true, hasTv = true, tvOnline = true, restOnline = false, hasBar = false, barOnline = false))
        assertEquals(true, sleepLinksReady(loaded = true, epochMatches = true, hasTv = false, tvOnline = false, restOnline = false, hasBar = true, barOnline = true))
    }

    @Test
    fun fadeOffHoldsVolumeUntilSwitchOff() {
        assertEquals(SleepStep.Hold(null), sleepStep(fadeStart, endsAt, null, 24, barOnline = true, fade = false))
        assertEquals(SleepStep.SwitchOff, sleepStep(endsAt, endsAt, null, 24, barOnline = true, fade = false))
        val noFade = SleepTimerState(endsAt, exact = true, startVolume = 24, fade = false)
        assertEquals(false, noFade.fading(fadeStart))
        assertNull(sleepRestore(noFade, fadeStart, 24, barOnline = true))
    }

    @Test
    fun wakeRestoreWaitsUntilNextPowerOnAndRespectsManualChanges() {
        val pending = app.beansontoast.tutti.platform.data.SleepVolumeRestore(startVolume = 18, fadedTo = 6, armedAt = 1_000L)
        // Still inside shutdown grace window, bar off, or timer active: wait.
        assertEquals(SleepWakeAction.Wait, sleepWakeRestore(pending, timerRunning = false, barOnline = true, barPowered = true, current = 6, now = 3_000L))
        assertEquals(SleepWakeAction.Wait, sleepWakeRestore(pending, timerRunning = false, barOnline = true, barPowered = false, current = 6, now = 10_000L))
        assertEquals(SleepWakeAction.Wait, sleepWakeRestore(pending, timerRunning = true, barOnline = true, barPowered = true, current = 6, now = 10_000L))
        assertEquals(SleepWakeAction.Wait, sleepWakeRestore(pending, timerRunning = false, barOnline = false, barPowered = true, current = 6, now = 10_000L))
        assertEquals(SleepWakeAction.Wait, sleepWakeRestore(pending, timerRunning = false, barOnline = true, barPowered = true, current = null, now = 10_000L))
        // Next power-on with volume still at faded floor: restore start volume.
        assertEquals(SleepWakeAction.Restore(18), sleepWakeRestore(pending, timerRunning = false, barOnline = true, barPowered = true, current = 6, now = 10_000L))
        // Already turned up manually: clear without overwriting.
        assertEquals(SleepWakeAction.Clear, sleepWakeRestore(pending, timerRunning = false, barOnline = true, barPowered = true, current = 14, now = 10_000L))
    }
}
