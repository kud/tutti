package app.beansontoast.tutti.protocol.net

/**
 * In-flight TV power transition state held by [TvPowerGuard].
 *
 * [pending] is the power state last commanded (`true` = turning on, `false` = turning off) until
 * the TV confirms it or [TvPowerGuard.SETTLE_MS] passes.
 */
data class TvPowerGuardState(
    val pending: Boolean? = null,
    val sinceMs: Long? = null,
)

enum class TvPowerDecision { SEND, SUPPRESS }

data class TvPowerStep(val state: TvPowerGuardState, val decision: TvPowerDecision)

/**
 * Prevents a second Power toggle from undoing an in-flight wake or switch-off while the TV is
 * still booting or going to standby.
 *
 * Example: pressing Power while the TV is asleep, then tapping YouTube 1 s later before the TV
 * reports `powered == true`, used to trigger a second `KEYCODE_POWER` toggle that switched the TV
 * back off. [request] suppresses duplicate commands for the same target state until the TV reports
 * it ([observed]) or [SETTLE_MS] elapses, while still allowing an explicit reversal (`wantOn != pending`).
 */
object TvPowerGuard {
    /** Covers BRAVIA wake-from-standby (2-6 s) and WOL handoff without locking out a genuine retry. */
    const val SETTLE_MS: Long = 10_000L

    fun request(
        state: TvPowerGuardState,
        wantOn: Boolean,
        reported: Boolean?,
        nowMs: Long,
        settleMs: Long = SETTLE_MS,
    ): TvPowerStep {
        val active = prune(state, nowMs, settleMs)
        if (active.pending == wantOn) return TvPowerStep(active, TvPowerDecision.SUPPRESS)
        if (active.pending == null && reported == wantOn) return TvPowerStep(active, TvPowerDecision.SUPPRESS)
        return TvPowerStep(TvPowerGuardState(pending = wantOn, sinceMs = nowMs), TvPowerDecision.SEND)
    }

    /** Records an in-flight transition without sending a toggle (e.g. WOL already woke the TV). */
    fun arm(
        state: TvPowerGuardState,
        wantOn: Boolean,
        nowMs: Long,
        settleMs: Long = SETTLE_MS,
    ): TvPowerGuardState {
        val active = prune(state, nowMs, settleMs)
        return if (active.pending == wantOn) active else TvPowerGuardState(pending = wantOn, sinceMs = nowMs)
    }

    /** Clears [TvPowerGuardState.pending] as soon as the TV confirms the commanded power state. */
    fun observed(
        state: TvPowerGuardState,
        reported: Boolean?,
        nowMs: Long,
        settleMs: Long = SETTLE_MS,
    ): TvPowerGuardState {
        val active = prune(state, nowMs, settleMs)
        return if (active.pending != null && reported == active.pending) TvPowerGuardState() else active
    }

    /** Rolls back only the failed attempt so a genuine retry is not suppressed. */
    fun sendFailed(state: TvPowerGuardState, failedWantOn: Boolean, attemptSinceMs: Long): TvPowerGuardState =
        if (state.pending == failedWantOn && state.sinceMs == attemptSinceMs) TvPowerGuardState() else state

    fun isTurningOn(state: TvPowerGuardState, nowMs: Long, settleMs: Long = SETTLE_MS): Boolean =
        prune(state, nowMs, settleMs).pending == true

    fun prune(state: TvPowerGuardState, nowMs: Long, settleMs: Long = SETTLE_MS): TvPowerGuardState {
        val since = state.sinceMs ?: return TvPowerGuardState()
        return if (state.pending == null || nowMs - since >= settleMs || nowMs < since) TvPowerGuardState() else state
    }
}
