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

    /** The line for an activity that started, or null if the app was already in front. */
    @Synchronized
    fun onStarted(): String? = if (++started == 1) "app: foreground" else null

    /** The line for an activity that stopped, or null while another one is still started. */
    @Synchronized
    fun onStopped(changingConfigurations: Boolean): String? {
        if (started == 0) return null
        if (--started > 0) return null
        return if (changingConfigurations) "app: background (configuration change)" else "app: background"
    }
}

/** The line for the sessions stopped on purpose, so it is not read as an outage. */
object SessionLines {
    fun stopped(afterMillis: Long): String = "app: no holder for ${afterMillis / 1000} s, sessions stopped"
}
