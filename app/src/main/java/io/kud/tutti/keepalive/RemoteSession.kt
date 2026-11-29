package io.kud.tutti.keepalive

import android.content.Context
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.kud.tutti.platform.diagnostic.AppLog
import io.kud.tutti.protocol.diagnostic.EventLog
import io.kud.tutti.protocol.net.FgsHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Whether the app is in front, as the controller's link policy reads it ([io.kud.tutti.protocol.net.LinkRunPolicy]).
 * Fed by the activity callbacks of [io.kud.tutti.TuttiApplication]; a process born without a
 * screen counts as having left at its start.
 */
object AppFront {
    /** [stoppedAt] is `SystemClock.elapsedRealtime()` when the last screen stopped; null while in front. */
    data class State(val inFront: Boolean, val stoppedAt: Long?)

    private val mutable = MutableStateFlow(State(inFront = false, stoppedAt = SystemClock.elapsedRealtime()))
    val state: StateFlow<State> = mutable.asStateFlow()

    fun update(inFront: Boolean) {
        mutable.update { if (it.inFront == inFront) it else State(inFront, if (inFront) null else SystemClock.elapsedRealtime()) }
    }
}

/**
 * The remote-session foreground service as the controller sees it: asked for, running, or refused
 * by the system. Process-wide, like [io.kud.tutti.sleep.SleepTimers]; gone with the process.
 */
object RemoteSession {
    data class State(
        /** [RemoteSessionService] called `startForeground`. */
        val active: Boolean = false,
        /** A start was asked for and the service has not answered yet. */
        val starting: Boolean = false,
        /** The system refused the start, since the last [reset]. */
        val refused: Boolean = false,
    )

    private val mutable = MutableStateFlow(State())
    val state: StateFlow<State> = mutable.asStateFlow()

    internal fun set(transform: (State) -> State) = mutable.update(transform)

    /** Forgets a refusal: the app is back in front, where a start is allowed again. */
    fun reset() {
        mutable.update { if (it.refused) it.copy(refused = false) else it }
    }

    /**
     * Asks for the service on [host]. Must run while the app has just left the screen (the
     * exemption of leaving the visible state); a refusal is the system's, and says so in the log.
     */
    fun start(context: Context, host: FgsHost) {
        mutable.update { it.copy(starting = true) }
        try {
            ContextCompat.startForegroundService(
                context,
                RemoteSessionService.intent(context, RemoteSessionService.ACTION_START).putExtra(RemoteSessionService.EXTRA_HOST, host.name),
            )
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException (API 31, an IllegalStateException) or a refused type.
            refuse(e.javaClass.simpleName)
        }
    }

    /** Ends the service in-process; a service not running (or not yet) has nothing to end. */
    fun stop() {
        RemoteSessionService.running?.end()
    }

    internal fun refuse(kind: String) {
        mutable.update { it.copy(starting = false, active = false, refused = true) }
        AppLog.events.record(EventLog.Kind.CONNECTION, "remote session: foreground service refused ($kind), falling back to the pause")
    }
}
