package io.kud.tutti.keepalive

import android.content.Context
import android.util.Log
import androidx.core.content.ContextCompat
import io.kud.tutti.controller.Link
import io.kud.tutti.controller.Links
import io.kud.tutti.controller.TuttiController
import io.kud.tutti.platform.diagnostic.AppLog
import io.kud.tutti.platform.net.LanRoute
import io.kud.tutti.protocol.diagnostic.EventLog
import io.kud.tutti.protocol.net.KeepAliveInputs
import io.kud.tutti.protocol.net.KeepAlivePolicy
import io.kud.tutti.sleep.SleepTimers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Whether a screen of the app is in front, fed by the activity callbacks of [io.kud.tutti.TuttiApplication]. */
object AppFront {
    private val mutable = MutableStateFlow(false)
    val inFront: StateFlow<Boolean> = mutable.asStateFlow()

    internal fun update(value: Boolean) {
        mutable.value = value
    }
}

/** Asks for [KeepAliveService] as the remote leaves the screen, when [KeepAlivePolicy] says it is worth it. */
object KeepAlive {
    /**
     * Call once the screen has stopped: Android lets an app that has just left the visible state
     * start a foreground service. If it refuses, the sessions pause as they would without one.
     */
    fun onScreenLeft(context: Context, controller: TuttiController) {
        val inputs = KeepAliveInputs(
            inFront = AppFront.inFront.value,
            linksLive = controller.state.value.links.anyLive(),
            networkBlocked = LanRoute.blocked.value,
            sleepTimerActive = SleepTimers.state.value != null,
        )
        if (!KeepAlivePolicy.starts(inputs)) return
        try {
            ContextCompat.startForegroundService(context, KeepAliveService.intent(context, KeepAliveService.ACTION_START))
        } catch (e: Exception) {
            // ForegroundServiceStartNotAllowedException (API 31, an IllegalStateException) or a refused type.
            refused(e)
        }
    }

    internal fun refused(e: Exception) = log("keep alive: foreground service refused (${e.javaClass.simpleName}), the links pause")

    internal fun log(line: String) {
        Log.i("tutti.app", line)
        AppLog.events.record(EventLog.Kind.CONNECTION, line)
    }
}

internal fun Links.anyLive(): Boolean = tv == Link.ONLINE || rest == Link.ONLINE || bar == Link.ONLINE
