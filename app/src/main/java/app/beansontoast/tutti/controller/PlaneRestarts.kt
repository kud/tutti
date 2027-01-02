package app.beansontoast.tutti.controller

import app.beansontoast.tutti.protocol.net.PinPlane
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.update

/**
 * Restarts one TV plane's session and leaves the others up. When a plane's new identity is admitted
 * on its own ([app.beansontoast.tutti.protocol.net.AutoTrust]), only that plane has a pin to read again:
 * restarting every session cut the very link that had just vouched for the TV, and the soundbar's.
 */
class PlaneRestarts {
    private val epochs = PinPlane.entries.associateWith { MutableStateFlow(0) }

    fun restart(plane: PinPlane) {
        epochs.getValue(plane).update { it + 1 }
    }

    /** Runs [session], and again from the start after each [restart] of [plane], the one before ended first. */
    suspend fun run(plane: PinPlane, session: suspend () -> Unit) {
        epochs.getValue(plane).collectLatest { session() }
    }
}
