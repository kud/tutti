package app.beansontoast.tutti.protocol.net

/** What the phone says as the last screen stops, or while the links are kept; [KeepAlivePolicy] decides from it alone. */
data class KeepAliveInputs(
    /** A screen of the app is started; one restarting for a configuration change counts. */
    val inFront: Boolean,
    /** At least one link (remote, IP control, bar) is online. */
    val linksLive: Boolean,
    /** How long every link has been down; null while one is up. */
    val allLinksDownMs: Long? = null,
    /** The system blocks this app on a LAN network: the sessions have closed their sockets. */
    val networkBlocked: Boolean = false,
    /** The switch-off timer runs, with a foreground service of its own. */
    val sleepTimerActive: Boolean = false,
    /** How long the links have been kept since the last screen stopped. */
    val keptMs: Long = 0,
)

enum class KeepAliveEnd(val label: String) {
    BACK_IN_FRONT("app back in front"),
    SLEEP_TIMER("the sleep timer took over"),
    DISCONNECT("Disconnect pressed"),
    EXPIRED("kept for ${KeepAlivePolicy.KEEP_MS / 60_000} min"),
    LINKS_DOWN("every link down for ${KeepAlivePolicy.LINKS_DOWN_MS / 1000} s"),
}

/**
 * Whether the links outlive the last screen, and for how long.
 *
 * Android cuts a backgrounded app's network after a few seconds, so by default the sessions pause
 * as soon as nothing holds them. A `connectedDevice` foreground service is the one thing that
 * keeps them honest out of sight: while it runs it holds the sessions like any other holder, and
 * when it ends, or was never allowed to start, the ordinary pause applies.
 */
object KeepAlivePolicy {
    /** The links are kept this long after the last screen stopped, at most. */
    const val KEEP_MS = 300_000L

    /** Every link down this long ends it: nothing is being kept ready. */
    const val LINKS_DOWN_MS = 30_000L

    /** Whether to ask for the service as the last screen stops: only for links that are up and usable. */
    fun starts(i: KeepAliveInputs): Boolean =
        !i.inFront && i.linksLive && !i.networkBlocked && !i.sleepTimerActive

    /** Why the running service ends now, or null while it goes on. */
    fun ends(i: KeepAliveInputs): KeepAliveEnd? = when {
        i.inFront -> KeepAliveEnd.BACK_IN_FRONT
        i.sleepTimerActive -> KeepAliveEnd.SLEEP_TIMER
        i.keptMs >= KEEP_MS -> KeepAliveEnd.EXPIRED
        (i.allLinksDownMs ?: 0L) >= LINKS_DOWN_MS -> KeepAliveEnd.LINKS_DOWN
        else -> null
    }

    /** When time alone could next end a running service. */
    fun nextCheckInMs(i: KeepAliveInputs): Long =
        listOfNotNull(KEEP_MS - i.keptMs, i.allLinksDownMs?.let { LINKS_DOWN_MS - it }).min().coerceAtLeast(0L)
}
