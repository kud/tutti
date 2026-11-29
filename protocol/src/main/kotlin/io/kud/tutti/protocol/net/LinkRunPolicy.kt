package io.kud.tutti.protocol.net

/** What the phone says now; everything [LinkRunPolicy] decides from, so the decision is a pure table. */
data class LinkInputs(
    /** Some activity of the app is started (the process is in front); a configuration change counts as still in front. */
    val processStarted: Boolean,
    /** Milliseconds since the last activity stopped; null if it never did (a process born without a screen counts from its start). */
    val msSinceStop: Long?,
    /** The system blocks this app's traffic on the bound LAN network (`onBlockedStatusChanged`). */
    val networkBlocked: Boolean,
    val sleepTimerActive: Boolean,
    /** The remote-session foreground service is running, or its start has been asked for and not answered. */
    val fgsActive: Boolean,
    /** The release linger runs: the sessions outlive the last screen for a few minutes. */
    val lingerActive: Boolean,
    /** The media-control notification is posted (the shade's player). */
    val mediaControlsLive: Boolean,
    /** Something holds the sessions beyond the linger (a command from the shade, a widget, the fade): a hand is on the remote. */
    val held: Boolean = false,
    /** At least one link (remote, IP control, bar) is online. */
    val linksLive: Boolean = false,
    /** How long every link has been down; null while one is up. */
    val allLinksDownMs: Long? = null,
    /** The Disconnect action of the notification was pressed and the app has not come back since. */
    val disconnected: Boolean = false,
    /** The system refused the foreground service start since the app last came to the front. */
    val fgsRefused: Boolean = false,
)

enum class PauseReason(val label: String) {
    BLOCKED("the system blocks the app's network"),
    BACKGROUND("app out of sight for ${LinkRunPolicy.BACKGROUND_PAUSE_MS / 1000} s, no foreground service"),
    DISCONNECTED("disconnected from the notification"),
}

enum class RunReason(val label: String) {
    IN_FRONT("app in front"),
    FOREGROUND_SERVICE("foreground service held"),
    HELD("held by a command"),
    GRACE("just left, grace period"),
}

sealed interface RunState {
    data class Run(val reason: RunReason) : RunState

    data class Pause(val reason: PauseReason) : RunState
}

/** Which notification is the foreground service's one: never two. */
enum class FgsHost(val label: String) { MEDIA_CONTROLS("the media controls notification"), OWN("its own notification") }

enum class FgsStopReason(val label: String) {
    BACK_IN_FRONT("app back in front"),
    SLEEP_TIMER("the sleep timer took over"),
    DISCONNECT("Disconnect pressed"),
    LINGER_EXPIRED("linger expired"),
    LINKS_DOWN("every link down for ${LinkRunPolicy.LINKS_DOWN_STOP_MS / 1000} s"),
}

sealed interface FgsStep {
    data object None : FgsStep

    data class Start(val host: FgsHost) : FgsStep

    data class Stop(val reason: FgsStopReason) : FgsStep
}

/** The verdict: run or pause the link loops, start or stop the foreground service, and when to ask again. */
data class LinkDecision(val run: RunState, val fgs: FgsStep, val recheckInMs: Long?)

/**
 * Whether the link loops run, and whether a foreground service keeps the process worth running.
 *
 * Android cuts a backgrounded app's network after a few seconds, so sockets kept "for the linger"
 * only look alive: they are closed honestly instead (pause), and reopened at once, backoff reset,
 * when the app returns, a command needs them, or the block lifts. A `connectedDevice` foreground
 * service, started the moment the last screen stops while links are live and the linger runs, is
 * the one thing that keeps them honest in the background; neither pause fires while one is held
 * (this one, or the sleep timer's). The controller only executes the answer.
 */
object LinkRunPolicy {
    /** Out of sight this long, with nothing holding the links, they pause. */
    const val BACKGROUND_PAUSE_MS = 8_000L

    /** Every link down this long ends the foreground service: nothing is being kept ready. */
    const val LINKS_DOWN_STOP_MS = 30_000L

    /** The foreground service may start only this soon after the last screen stopped (the exemption of leaving the visible state). */
    const val START_WINDOW_MS = 2_000L

    fun decide(i: LinkInputs): LinkDecision {
        val fgs = fgsStep(i)
        val fgsHeld = (i.fgsActive && fgs !is FgsStep.Stop) || fgs is FgsStep.Start || i.sleepTimerActive
        val away = i.msSinceStop ?: Long.MAX_VALUE
        val run: RunState = when {
            i.disconnected && !i.processStarted -> RunState.Pause(PauseReason.DISCONNECTED)
            fgsHeld -> RunState.Run(RunReason.FOREGROUND_SERVICE)
            i.networkBlocked -> RunState.Pause(PauseReason.BLOCKED)
            i.processStarted -> RunState.Run(RunReason.IN_FRONT)
            i.held -> RunState.Run(RunReason.HELD)
            away >= BACKGROUND_PAUSE_MS -> RunState.Pause(PauseReason.BACKGROUND)
            else -> RunState.Run(RunReason.GRACE)
        }
        val graceLeft = if (run is RunState.Run && run.reason == RunReason.GRACE) BACKGROUND_PAUSE_MS - away else null
        val downLeft = if (i.fgsActive && fgs !is FgsStep.Stop) i.allLinksDownMs?.let { LINKS_DOWN_STOP_MS - it } else null
        val recheck = listOfNotNull(graceLeft, downLeft).filter { it > 0 }.minOrNull()
        return LinkDecision(run, fgs, recheck)
    }

    private fun fgsStep(i: LinkInputs): FgsStep {
        if (i.fgsActive) {
            val why = when {
                i.processStarted -> FgsStopReason.BACK_IN_FRONT
                i.sleepTimerActive -> FgsStopReason.SLEEP_TIMER
                i.disconnected -> FgsStopReason.DISCONNECT
                !i.lingerActive -> FgsStopReason.LINGER_EXPIRED
                (i.allLinksDownMs ?: 0L) >= LINKS_DOWN_STOP_MS -> FgsStopReason.LINKS_DOWN
                else -> null
            }
            return why?.let { FgsStep.Stop(it) } ?: FgsStep.None
        }
        val justLeft = i.msSinceStop?.let { it in 0..START_WINDOW_MS } == true
        val wanted = !i.processStarted && justLeft && i.linksLive && i.lingerActive && !i.sleepTimerActive &&
            !i.disconnected && !i.fgsRefused
        return if (wanted) FgsStep.Start(if (i.mediaControlsLive) FgsHost.MEDIA_CONTROLS else FgsHost.OWN) else FgsStep.None
    }

    /** The one event-log line for a change of verdict; null while nothing changed. */
    fun runLine(before: RunState?, now: RunState): String? {
        if (before == now) return null
        return when (now) {
            is RunState.Pause -> "links: paused, ${now.reason.label}"
            is RunState.Run -> if (before is RunState.Pause) "links: resumed, ${now.reason.label}, backoff reset" else null
        }
    }

    fun fgsLine(step: FgsStep): String? = when (step) {
        FgsStep.None -> null
        is FgsStep.Start -> "remote session: foreground service starting on ${step.host.label}"
        is FgsStep.Stop -> "remote session: foreground service stopping, ${step.reason.label}"
    }
}
