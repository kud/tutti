package io.kud.tutti.protocol.net

/**
 * Whether the app is in front, from the started and stopped activities, so each link drop in the
 * event log can be lined up with the app's foreground state (diagnostics only, nothing reads it
 * back). Only the first activity started and the last one stopped speak: a screen handing over to
 * another one (one starts before the other stops) says nothing. A stop caused by a configuration
 * change is tagged, as the start that follows it at once is not a real return.
 */
class ForegroundTracker {
    private var started = 0
    private var restarting = false

    /**
     * Whether the app is in front: an activity is started, or the last one stopped for a
     * configuration change and its replacement is on its way (that is not leaving).
     */
    val inFront: Boolean
        @Synchronized get() = started > 0 || restarting

    /** The line for an activity that started, or null if the app was already in front. */
    @Synchronized
    fun onStarted(): String? {
        restarting = false
        return if (++started == 1) "app: foreground" else null
    }

    /** The line for an activity that stopped, or null while another one is still started. */
    @Synchronized
    fun onStopped(changingConfigurations: Boolean): String? {
        if (started == 0) return null
        if (--started > 0) return null
        restarting = changingConfigurations
        return if (changingConfigurations) "app: background (configuration change)" else "app: background"
    }
}

/** The lines of the release linger: how long the sessions outlive the last screen. */
object LingerLines {
    fun started(millis: Long): String = "app: last holder released, sessions linger ${millis / 1000} s"

    fun cancelled(): String = "app: retained again, linger cancelled"

    fun expired(stopped: Boolean): String =
        if (stopped) "app: linger expired, sessions stopped" else "app: linger expired, held again, sessions kept"
}
