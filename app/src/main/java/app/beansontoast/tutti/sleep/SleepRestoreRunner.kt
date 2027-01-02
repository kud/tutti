package app.beansontoast.tutti.sleep

import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.diagnostic.AppLog
import app.beansontoast.tutti.protocol.diagnostic.EventLog
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Puts the bar's volume back where it stood before a faded switch-off, the next time the bar powers
 * on. Mirrors [app.beansontoast.tutti.auto.NightHoursRunner]: no alarm or WorkManager, runs whenever the live
 * state updates while the process is alive, and clears the pending record once restored or once a
 * manual volume change is seen.
 */
@Singleton
class SleepRestoreRunner @Inject constructor(
    private val controller: TuttiController,
    private val store: TuttiStore,
) {
    private val started = AtomicBoolean(false)
    private val lock = Mutex()
    private var handledArmedAt: Long? = null

    fun start() {
        if (!started.compareAndSet(false, true)) return
        controller.scope.launch {
            controller.state.collect { look(it) }
        }
    }

    private suspend fun look(s: TuttiUiState) = lock.withLock {
        if (!s.loaded) return@withLock
        val pending = s.prefs.sleepRestore ?: run {
            handledArmedAt = null
            return@withLock
        }
        if (handledArmedAt == pending.armedAt) return@withLock
        when (
            val action = sleepWakeRestore(
                pending = pending,
                timerRunning = SleepTimers.state.value != null,
                barOnline = s.links.bar == Link.ONLINE,
                barPowered = s.bar.liveOn(TheatreFeature.POWER),
                current = s.volume,
                now = System.currentTimeMillis(),
            )
        ) {
            SleepWakeAction.Wait -> Unit
            is SleepWakeAction.Restore -> {
                handledArmedAt = pending.armedAt
                controller.restoreBarVolume(action.level)
                AppLog.events.record(EventLog.Kind.AUTO, "switch-off timer: restored volume to ${action.level}")
                store.updatePrefs { if (it.sleepRestore == pending) it.copy(sleepRestore = null) else it }
            }
            SleepWakeAction.Clear -> {
                handledArmedAt = pending.armedAt
                store.updatePrefs { if (it.sleepRestore == pending) it.copy(sleepRestore = null) else it }
            }
        }
    }
}
