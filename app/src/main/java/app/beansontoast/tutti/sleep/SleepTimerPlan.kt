package app.beansontoast.tutti.sleep

import app.beansontoast.tutti.platform.data.SleepVolumeRestore
import app.beansontoast.tutti.protocol.sleep.SleepFade

/**
 * A running gentle switch-off timer (docs/architecture.md, "Gentle
 * switch-off timer"). [exact] is false when the phone refused exact alarms, so the UI says it may
 * switch off a few minutes late. [startVolume] is the bar's level when the fade began, null before.
 * [episode] when the end follows the Cast item playing ([app.beansontoast.tutti.protocol.sleep.EpisodeEnd]):
 * [endsAt] then moves with pauses, jumps and rate changes. [fade] is false when the user opted out
 * of lowering the volume before switch-off.
 */
data class SleepTimerState(
    val endsAt: Long,
    val exact: Boolean,
    val startVolume: Int? = null,
    val episode: Boolean = false,
    val fade: Boolean = true,
) {
    fun fading(now: Long): Boolean = fade && SleepFade.phase(now, endsAt) != SleepFade.Phase.WAITING
}

/** What the timer does at one wake-up. */
sealed interface SleepStep {
    /** Before the fade: nothing to send, sleep until [SleepFade.fadeStartsAt]. */
    data object Wait : SleepStep

    /** Lower the bar to [level]; [startVolume] is the level the fade runs from. */
    data class Lower(val level: Int, val startVolume: Int) : SleepStep

    /**
     * Fading (or waiting out the last two minutes with fade off), nothing to send: a hand on the
     * rail kept it at or below the fade, fade is disabled, or the bar is down (its controls go down
     * with its link, so the fade waits for the next step rather than guessing). [startVolume] stays
     * null until the bar has told its level once.
     */
    data class Hold(val startVolume: Int?) : SleepStep

    /** The end: turn off the TV and the bar. */
    data object SwitchOff : SleepStep
}

/**
 * The timer's down rules over [SleepFade]: the fade only ever lowers, only from a level the bar
 * reported, and only while the bar's link is up. The first level it hears becomes the start. When
 * [fade] is false, the last two minutes hold without touching the volume until [SleepStep.SwitchOff].
 */
fun sleepStep(
    now: Long,
    endsAt: Long,
    startVolume: Int?,
    current: Int?,
    barOnline: Boolean,
    fade: Boolean = true,
    floor: Int = SleepFade.DEFAULT_FLOOR,
): SleepStep =
    when (SleepFade.phase(now, endsAt)) {
        SleepFade.Phase.WAITING -> SleepStep.Wait
        SleepFade.Phase.DUE -> SleepStep.SwitchOff
        SleepFade.Phase.FADING -> {
            if (!fade || !barOnline || current == null) {
                SleepStep.Hold(startVolume)
            } else {
                val start = startVolume ?: current
                SleepFade.nextLevel(now, endsAt, start, current, floor)?.let { SleepStep.Lower(it, start) } ?: SleepStep.Hold(start)
            }
        }
    }

/**
 * The level to put back on a cancel, or null to leave the bar alone: only mid-fade, only with the
 * bar's link up, and never above where the fade began ([SleepFade.restoreOnCancel]). The caller
 * still sends it through the volume ceiling and the high-volume guard.
 */
fun sleepRestore(timer: SleepTimerState?, now: Long, current: Int?, barOnline: Boolean): Int? {
    if (timer == null || !timer.fading(now) || !barOnline) return null
    return SleepFade.restoreOnCancel(timer.startVolume, current)
}

/** What [SleepRestoreRunner] does with a pending volume restore from a completed faded timer. */
sealed interface SleepWakeAction {
    /** Bar not back on yet (or still inside the shutdown grace window): keep the pending restore. */
    data object Wait : SleepWakeAction

    /** Bar is back on at the faded level: restore [level] and clear the pending record. */
    data class Restore(val level: Int) : SleepWakeAction

    /** Bar is back on and volume was already changed manually: leave it alone and clear the record. */
    data object Clear : SleepWakeAction
}

/**
 * Decides whether a pending restore from a finished faded timer should fire now. Never fires while
 * a timer is running, while the bar is offline or off, before [armDelayMs] has elapsed since
 * [SleepVolumeRestore.armedAt] (so it cannot race with shutdown), or before the bar reports its volume.
 */
fun sleepWakeRestore(
    pending: SleepVolumeRestore?,
    timerRunning: Boolean,
    barOnline: Boolean,
    barPowered: Boolean?,
    current: Int?,
    now: Long,
    armDelayMs: Long = SLEEP_RESTORE_ARM_DELAY_MS,
): SleepWakeAction {
    if (pending == null || timerRunning || !barOnline || barPowered != true || current == null) return SleepWakeAction.Wait
    if (now < pending.armedAt + armDelayMs) return SleepWakeAction.Wait
    val level = SleepFade.restoreOnWake(pending.startVolume, pending.fadedTo, current)
    return if (level != null) SleepWakeAction.Restore(level) else SleepWakeAction.Clear
}

internal const val SLEEP_RESTORE_ARM_DELAY_MS: Long = 5_000L

/**
 * The Power sheet's switch-off timer row: offered once a device is set up; down, with the reason
 * in words, when neither is on (nothing to switch off). A timer already running is always shown,
 * so it can be cancelled whatever the links say.
 */
data class GentleOffRow(val running: SleepTimerState?, val reason: String?)

fun gentleOffRow(hasDevice: Boolean, powered: Boolean?, running: SleepTimerState?, offReason: String): GentleOffRow? = when {
    running != null -> GentleOffRow(running, null)
    !hasDevice -> null
    powered == false -> GentleOffRow(null, offReason)
    else -> GentleOffRow(null, null)
}

/**
 * Whether a running timer should move to an exact alarm: it runs on an inexact one and the phone
 * now allows exact. Also what clears the "may switch off late" line on the running row.
 */
fun needsExactUpgrade(timer: SleepTimerState?, exactAllowed: Boolean): Boolean =
    timer != null && !timer.exact && exactAllowed

/**
 * Whether every configured device has an online link from this session's epoch, so [SleepTimerService]
 * switches off both the TV and the bar rather than firing as soon as the faster link connects.
 */
internal fun sleepLinksReady(
    loaded: Boolean,
    epochMatches: Boolean,
    hasTv: Boolean,
    tvOnline: Boolean,
    restOnline: Boolean,
    hasBar: Boolean,
    barOnline: Boolean,
): Boolean {
    if (!loaded || !epochMatches) return false
    val tvReady = !hasTv || tvOnline || restOnline
    val barReady = !hasBar || barOnline
    return tvReady && barReady
}
