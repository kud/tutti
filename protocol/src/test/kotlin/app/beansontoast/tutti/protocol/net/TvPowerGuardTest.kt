package app.beansontoast.tutti.protocol.net

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TvPowerGuardTest {
    @Test
    fun `power on followed by app wake within settle window suppresses second toggle`() {
        val first = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 1_000L)
        assertEquals(TvPowerDecision.SEND, first.decision)
        assertTrue(TvPowerGuard.isTurningOn(first.state, nowMs = 2_000L))

        val second = TvPowerGuard.request(first.state, wantOn = true, reported = false, nowMs = 2_500L)
        assertEquals(TvPowerDecision.SUPPRESS, second.decision)
        assertEquals(first.state, second.state)
    }

    @Test
    fun `already in desired reported state suppresses redundant command`() {
        val step = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = true, nowMs = 1_000L)
        assertEquals(TvPowerDecision.SUPPRESS, step.decision)
        assertEquals(TvPowerGuardState(), step.state)
    }

    @Test
    fun `explicit reversal while turning on is allowed`() {
        val on = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 1_000L)
        val off = TvPowerGuard.request(on.state, wantOn = false, reported = false, nowMs = 2_000L)
        assertEquals(TvPowerDecision.SEND, off.decision)
        assertEquals(false, off.state.pending)
        assertFalse(TvPowerGuard.isTurningOn(off.state, nowMs = 2_000L))
    }

    @Test
    fun `observed clears pending immediately once tv reports desired state`() {
        val on = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 1_000L)
        // Still false: stays armed.
        assertEquals(on.state, TvPowerGuard.observed(on.state, reported = false, nowMs = 2_000L))
        // TV confirms active: clears.
        val cleared = TvPowerGuard.observed(on.state, reported = true, nowMs = 3_000L)
        assertEquals(TvPowerGuardState(), cleared)
        assertFalse(TvPowerGuard.isTurningOn(cleared, nowMs = 3_000L))
    }

    @Test
    fun `settle window expires and allows genuine retry`() {
        val on = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 1_000L)
        assertFalse(TvPowerGuard.isTurningOn(on.state, nowMs = 1_000L + TvPowerGuard.SETTLE_MS))
        val retry = TvPowerGuard.request(on.state, wantOn = true, reported = false, nowMs = 1_000L + TvPowerGuard.SETTLE_MS)
        assertEquals(TvPowerDecision.SEND, retry.decision)
    }

    @Test
    fun `clock skew backwards prunes stale state`() {
        val on = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 5_000L)
        assertEquals(TvPowerGuardState(), TvPowerGuard.prune(on.state, nowMs = 4_000L))
    }

    @Test
    fun `sendFailed rolls back only the matching attempt`() {
        val first = TvPowerGuard.request(TvPowerGuardState(), wantOn = true, reported = false, nowMs = 1_000L)
        assertEquals(TvPowerGuardState(), TvPowerGuard.sendFailed(first.state, failedWantOn = true, attemptSinceMs = 1_000L))
        assertEquals(first.state, TvPowerGuard.sendFailed(first.state, failedWantOn = true, attemptSinceMs = 999L))
        assertEquals(first.state, TvPowerGuard.sendFailed(first.state, failedWantOn = false, attemptSinceMs = 1_000L))
    }

    @Test
    fun `arm records wol wake without resetting an existing pending wake`() {
        val armed = TvPowerGuard.arm(TvPowerGuardState(), wantOn = true, nowMs = 1_000L)
        assertTrue(TvPowerGuard.isTurningOn(armed, nowMs = 2_000L))
        assertEquals(armed, TvPowerGuard.arm(armed, wantOn = true, nowMs = 3_000L))
        val follow = TvPowerGuard.request(armed, wantOn = true, reported = null, nowMs = 3_000L)
        assertEquals(TvPowerDecision.SUPPRESS, follow.decision)
    }
}
