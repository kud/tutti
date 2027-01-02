package app.beansontoast.tutti.controller

import app.beansontoast.tutti.protocol.net.PinPlane
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaneRestartsTest {
    private val log = mutableListOf<String>()

    private suspend fun session(name: String) {
        log += "$name up"
        try {
            awaitCancellation()
        } finally {
            log += "$name down"
        }
    }

    private suspend fun settle() = repeat(20) { yield() }

    @Test
    fun `restarting ip control leaves the remote up`() = runBlocking {
        val restarts = PlaneRestarts()
        val jobs = launch {
            launch { restarts.run(PinPlane.REMOTE) { session("remote") } }
            launch { restarts.run(PinPlane.REST) { session("rest") } }
        }
        settle()
        log.clear()

        restarts.restart(PinPlane.REST)
        settle()

        assertEquals(listOf("rest down", "rest up"), log)
        jobs.cancelAndJoin()
    }

    @Test
    fun `a session that gave up runs again after a restart`() = runBlocking {
        val restarts = PlaneRestarts()
        var runs = 0
        val job = launch { restarts.run(PinPlane.REMOTE) { runs++ } }
        settle()
        assertEquals(1, runs)

        restarts.restart(PinPlane.REMOTE)
        settle()

        assertEquals(2, runs)
        job.cancelAndJoin()
    }
}
