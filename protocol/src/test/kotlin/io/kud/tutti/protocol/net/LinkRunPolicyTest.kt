package io.kud.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LinkRunPolicyTest {
    /** Out of sight, links live, linger running, nothing else: the base every row bends. */
    private val away = LinkInputs(
        processStarted = false,
        msSinceStop = 10_000,
        networkBlocked = false,
        sleepTimerActive = false,
        fgsActive = false,
        lingerActive = true,
        mediaControlsLive = false,
        linksLive = true,
    )
    private val front = away.copy(processStarted = true, msSinceStop = null)

    private fun run(i: LinkInputs) = LinkRunPolicy.decide(i).run
    private fun fgs(i: LinkInputs) = LinkRunPolicy.decide(i).fgs

    @Test
    fun `in front the links run`() {
        assertEquals(RunState.Run(RunReason.IN_FRONT), run(front))
        assertEquals(FgsStep.None, fgs(front))
    }

    @Test
    fun `seven seconds after the stop the links still run, at eight they pause`() {
        assertEquals(RunState.Run(RunReason.GRACE), run(away.copy(msSinceStop = 7_000)))
        assertEquals(RunState.Pause(PauseReason.BACKGROUND), run(away.copy(msSinceStop = 8_000)))
        assertEquals(RunState.Pause(PauseReason.BACKGROUND), run(away.copy(msSinceStop = 60_000)))
    }

    @Test
    fun `the grace period asks to be checked again when it ends`() {
        assertEquals(5_000L, LinkRunPolicy.decide(away.copy(msSinceStop = 3_000)).recheckInMs)
        assertNull(LinkRunPolicy.decide(away.copy(msSinceStop = 9_000)).recheckInMs)
    }

    @Test
    fun `a blocked network pauses, in front or not`() {
        assertEquals(RunState.Pause(PauseReason.BLOCKED), run(front.copy(networkBlocked = true)))
        assertEquals(RunState.Pause(PauseReason.BLOCKED), run(away.copy(networkBlocked = true, msSinceStop = 1_000)))
    }

    @Test
    fun `blocked with a foreground service runs`() {
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), run(away.copy(networkBlocked = true, fgsActive = true)))
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), run(away.copy(networkBlocked = true, sleepTimerActive = true)))
    }

    @Test
    fun `back in front runs at once, blocked lifted runs at once`() {
        assertEquals(RunState.Run(RunReason.IN_FRONT), run(front.copy(msSinceStop = null)))
        assertEquals(RunState.Run(RunReason.GRACE), run(away.copy(networkBlocked = false, msSinceStop = 2_000)))
    }

    @Test
    fun `a command holding the links keeps them running out of sight`() {
        assertEquals(RunState.Run(RunReason.HELD), run(away.copy(held = true)))
        assertEquals(RunState.Pause(PauseReason.BLOCKED), run(away.copy(held = true, networkBlocked = true)))
    }

    @Test
    fun `no pause while the sleep timer runs`() {
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), run(away.copy(sleepTimerActive = true)))
    }

    @Test
    fun `the service starts right after the stop when links are live and the linger runs`() {
        assertEquals(FgsStep.Start(FgsHost.OWN), fgs(away.copy(msSinceStop = 0)))
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), run(away.copy(msSinceStop = 0)))
        assertEquals(FgsStep.Start(FgsHost.MEDIA_CONTROLS), fgs(away.copy(msSinceStop = 500, mediaControlsLive = true)))
    }

    @Test
    fun `the service does not start unless every condition holds`() {
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = 0, linksLive = false)))
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = 0, lingerActive = false)))
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = 0, sleepTimerActive = true)))
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = 3_000)), "past the exemption window")
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = null)), "no stop to leave from")
        assertEquals(FgsStep.None, fgs(front))
        assertEquals(FgsStep.None, fgs(away.copy(msSinceStop = 0, disconnected = true)))
    }

    @Test
    fun `a refused start falls back to the pause`() {
        val refused = away.copy(msSinceStop = 0, fgsRefused = true)
        assertEquals(FgsStep.None, fgs(refused))
        assertEquals(RunState.Run(RunReason.GRACE), run(refused))
        assertEquals(RunState.Pause(PauseReason.BACKGROUND), run(refused.copy(msSinceStop = 8_000)))
    }

    @Test
    fun `a running service keeps the links at any distance, until a stop reason`() {
        val held = away.copy(fgsActive = true, msSinceStop = 120_000)
        assertEquals(FgsStep.None, fgs(held))
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), run(held))
    }

    @Test
    fun `the service stops for each of its five reasons`() {
        val held = away.copy(fgsActive = true)
        assertEquals(FgsStep.Stop(FgsStopReason.BACK_IN_FRONT), fgs(held.copy(processStarted = true)))
        assertEquals(FgsStep.Stop(FgsStopReason.SLEEP_TIMER), fgs(held.copy(sleepTimerActive = true)))
        assertEquals(FgsStep.Stop(FgsStopReason.DISCONNECT), fgs(held.copy(disconnected = true)))
        assertEquals(FgsStep.Stop(FgsStopReason.LINGER_EXPIRED), fgs(held.copy(lingerActive = false)))
        assertEquals(FgsStep.Stop(FgsStopReason.LINKS_DOWN), fgs(held.copy(linksLive = false, allLinksDownMs = 30_000)))
        assertEquals(FgsStep.None, fgs(held.copy(linksLive = false, allLinksDownMs = 29_999)))
    }

    @Test
    fun `links down asks to be checked again when the thirty seconds end`() {
        val d = LinkRunPolicy.decide(away.copy(fgsActive = true, linksLive = false, allLinksDownMs = 12_000))
        assertEquals(18_000L, d.recheckInMs)
    }

    @Test
    fun `a linger expiry stops the service and pauses in the same verdict`() {
        val d = LinkRunPolicy.decide(away.copy(fgsActive = true, lingerActive = false))
        assertEquals(FgsStep.Stop(FgsStopReason.LINGER_EXPIRED), d.fgs)
        assertEquals(RunState.Pause(PauseReason.BACKGROUND), d.run)
    }

    @Test
    fun `the sleep timer taking over keeps the links running`() {
        val d = LinkRunPolicy.decide(away.copy(fgsActive = true, sleepTimerActive = true))
        assertEquals(FgsStep.Stop(FgsStopReason.SLEEP_TIMER), d.fgs)
        assertEquals(RunState.Run(RunReason.FOREGROUND_SERVICE), d.run)
    }

    @Test
    fun `disconnect stops the service and pauses at once`() {
        val d = LinkRunPolicy.decide(away.copy(fgsActive = true, disconnected = true, msSinceStop = 1_000))
        assertEquals(FgsStep.Stop(FgsStopReason.DISCONNECT), d.fgs)
        assertEquals(RunState.Pause(PauseReason.DISCONNECTED), d.run)
        assertEquals(RunState.Run(RunReason.IN_FRONT), run(front.copy(disconnected = true)), "the app coming back ends it")
    }

    @Test
    fun `a stop leaves a restarting activity in front, nothing else changes`() {
        val tracker = ForegroundTracker()
        tracker.onStarted()
        tracker.onStopped(changingConfigurations = true)
        assertTrue(tracker.inFront)
        tracker.onStarted()
        tracker.onStopped(changingConfigurations = false)
        assertFalse(tracker.inFront)
    }

    /** Every combination of the boolean inputs, at four distances: the invariants the table rows only sample. */
    @Test
    fun `every combination keeps the invariants`() {
        val times = listOf(null, 0L, 7_999L, 8_000L)
        val downs = listOf<Long?>(null, 30_000L)
        for (bits in 0 until (1 shl 9)) {
            fun bit(n: Int) = bits and (1 shl n) != 0
            for (t in times) for (down in downs) {
                val i = LinkInputs(
                    processStarted = bit(0), msSinceStop = t, networkBlocked = bit(1), sleepTimerActive = bit(2),
                    fgsActive = bit(3), lingerActive = bit(4), mediaControlsLive = bit(5), held = bit(6),
                    linksLive = bit(7), allLinksDownMs = down, disconnected = bit(8), fgsRefused = false,
                )
                val d = LinkRunPolicy.decide(i)
                val fgsHeld = (i.fgsActive && d.fgs !is FgsStep.Stop) || d.fgs is FgsStep.Start || i.sleepTimerActive
                if (fgsHeld && !(i.disconnected && !i.processStarted)) assertIs<RunState.Run>(d.run, "$i")
                if (i.processStarted && !i.networkBlocked && !i.disconnected) assertIs<RunState.Run>(d.run, "$i")
                if (i.processStarted) assertFalse(d.fgs is FgsStep.Start, "$i")
                if (d.fgs is FgsStep.Start) assertTrue(i.linksLive && i.lingerActive && !i.sleepTimerActive && !i.fgsActive, "$i")
                if (d.fgs is FgsStep.Stop) assertTrue(i.fgsActive, "$i")
                if (d.recheckInMs != null) assertTrue(d.recheckInMs > 0, "$i")
            }
        }
    }

    @Test
    fun `the lines name the change, once`() {
        val pause = RunState.Pause(PauseReason.BACKGROUND)
        val run = RunState.Run(RunReason.IN_FRONT)
        assertEquals("links: paused, app out of sight for 8 s, no foreground service", LinkRunPolicy.runLine(run, pause))
        assertEquals("links: resumed, app in front, backoff reset", LinkRunPolicy.runLine(pause, run))
        assertNull(LinkRunPolicy.runLine(pause, pause))
        assertNull(LinkRunPolicy.runLine(run, RunState.Run(RunReason.GRACE)), "a run staying a run says nothing")
        assertEquals(
            "remote session: foreground service stopping, linger expired",
            LinkRunPolicy.fgsLine(FgsStep.Stop(FgsStopReason.LINGER_EXPIRED)),
        )
        assertNull(LinkRunPolicy.fgsLine(FgsStep.None))
    }
}
