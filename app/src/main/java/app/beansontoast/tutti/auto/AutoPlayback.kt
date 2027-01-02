package app.beansontoast.tutti.auto

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.android.EntryPointAccessors
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.diagnostic.AppLog
import app.beansontoast.tutti.protocol.auto.AutoPause
import app.beansontoast.tutti.protocol.auto.AutoPause.Cause
import app.beansontoast.tutti.protocol.auto.AutoPause.Decision
import app.beansontoast.tutti.protocol.cast.CastPlayerState
import app.beansontoast.tutti.protocol.diagnostic.EventLog
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Settings › Automatic, pause during calls (Erwann, 2026-11-12): [onCall], from
 * [CallStateReceiver]. The ledger ([AutoPause]) is kept in its own small file on this phone so a
 * call outlives the process that heard it ring: Android may well stop that process before the
 * call ends.
 */
@Singleton
class AutoPlayback @Inject constructor(
    @ApplicationContext private val context: Context,
    val controller: TuttiController,
) {
    private val lock = Mutex()
    private val file = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
    private var ledger: AutoPause.State = runCatching {
        file.getString(KEY, null)?.let { json.decodeFromString(AutoPause.State.serializer(), it) }
    }.getOrNull() ?: AutoPause.State()

    /**
     * A call rang or went off-hook ([active]), or hung up. Holds the sessions while it decides, so a
     * process woken only for the broadcast connects first (bounded by [LINK_MS]).
     */
    suspend fun onCall(active: Boolean) {
        val loaded = withTimeoutOrNull(LINK_MS) { controller.state.first { it.loaded } } ?: return
        if (!loaded.prefs.pauseForCalls || !callPermission(context)) {
            if (Cause.CALL in ledger.causes) lock.withLock { save(AutoPause.drop(ledger, Cause.CALL)) }
            return
        }
        // Nothing paused for a call and nothing ringing: no reason to wake the TV's link.
        if (!active && Cause.CALL !in ledger.causes) return
        held { if (active) begin(Cause.CALL) else end(Cause.CALL) }
    }

    private suspend fun begin(cause: Cause): Decision = lock.withLock {
        val step = AutoPause.begin(ledger, cause, snapshot(controller.state.value), SystemClock.elapsedRealtime())
        save(step.state)
        act(step.decision)
        step.decision
    }

    private suspend fun end(cause: Cause): Decision = lock.withLock {
        val step = AutoPause.end(ledger, cause, snapshot(controller.state.value), SystemClock.elapsedRealtime())
        save(step.state)
        act(step.decision)
        step.decision
    }

    private suspend fun act(decision: Decision) {
        when (decision) {
            is Decision.Pause -> {
                AppLog.events.record(EventLog.Kind.AUTO, decision.why)
                controller.sendKeyAwait(AutoPause.KEY_PAUSE)
            }
            is Decision.Resume -> {
                AppLog.events.record(EventLog.Kind.AUTO, decision.why)
                val s = controller.state.value
                // The bar starts low before the TV plays, then climbs back to where it was.
                val level = s.volume?.takeIf { s.bar.connected && !s.soundOnTv }
                coroutineScope {
                    val fade = level?.let { target ->
                        async { withTimeoutOrNull(FADE_AWAIT_MS) { controller.fadeBarBackTo(target) } == true }
                    }
                    controller.sendKeyAwait(AutoPause.KEY_PLAY)
                    fade?.await()?.let { whole ->
                        AppLog.events.record(EventLog.Kind.AUTO, if (whole) "bar faded back in" else "bar fade stopped: volume moved or bar down")
                    }
                }
            }
            is Decision.Nothing -> AppLog.events.record(EventLog.Kind.AUTO, decision.why)
        }
    }

    private suspend fun held(action: suspend () -> Unit) {
        val epoch = controller.retainSession()
        try {
            withTimeoutOrNull(LINK_MS) {
                controller.state.first { s ->
                    s.links.epoch == epoch && s.links.tv == Link.ONLINE && s.remote.currentApp != null &&
                        (s.devices.bar == null || s.bar.connected)
                }
            }
            action()
        } finally {
            controller.release()
        }
    }

    private fun snapshot(s: TuttiUiState): AutoPause.Snapshot {
        val cast = controller.castNowPlaying.value
        return AutoPause.Snapshot(
            tvOn = s.links.tv == Link.ONLINE && s.remote.powered != false,
            app = s.remote.currentApp,
            castPlaying = cast?.state?.let { it == CastPlayerState.PLAYING || it == CastPlayerState.BUFFERING },
            // Compared for equality only, in memory and in the private ledger; never logged.
            castItem = cast?.let { (it.title + "\u0000" + it.secondary.orEmpty()).hashCode().toString(16) },
        )
    }

    private fun save(state: AutoPause.State) {
        ledger = state
        file.edit().putString(KEY, json.encodeToString(AutoPause.State.serializer(), state)).apply()
    }

    companion object {
        private const val FILE = "auto_pause"
        private const val KEY = "ledger"

        /** How long a woken process waits for the TV (and the bar) before deciding on what it has. */
        const val LINK_MS = 6_000L
        private const val FADE_AWAIT_MS = 5_000L

        private val json = Json { ignoreUnknownKeys = true }

        fun callPermission(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface AutoEntryPoint {
    fun autoPlayback(): AutoPlayback

    fun nightHours(): NightHoursRunner
}

internal fun Context.autoEntry(): AutoEntryPoint =
    EntryPointAccessors.fromApplication(applicationContext, AutoEntryPoint::class.java)
