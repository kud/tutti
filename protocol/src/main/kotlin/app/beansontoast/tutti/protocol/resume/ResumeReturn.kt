package app.beansontoast.tutti.protocol.resume

import app.beansontoast.tutti.protocol.apps.DestinationPlan
import app.beansontoast.tutti.protocol.apps.LaunchPlan
import app.beansontoast.tutti.protocol.apps.LaunchResult
import app.beansontoast.tutti.protocol.apps.LaunchRoute
import app.beansontoast.tutti.protocol.apps.toDestination
import app.beansontoast.tutti.protocol.atv.AppEntry

/** What the TV turned out to show once awake. */
enum class ResumeArrival(val words: String) {
    /** The app is in front by itself: its page is whatever Android kept, so nothing is sent. */
    THERE("already there"),

    /** The TV's home, or another app, stayed in front. */
    ELSEWHERE("elsewhere"),

    /** The TV never said what it shows. */
    UNKNOWN("not said"),
}

/**
 * Watches a TV that just came on until what it shows means something. Pure.
 *
 * Waking, a TV can pass through its home or its screensaver before the app comes back, so home
 * counts only after staying [STEADY_MS]; a screensaver is never an answer. The app in front is
 * waited on to the end of the window: the word may date from before the switch-off while the screen
 * is still dark, and waiting costs nothing when nothing has to be sent.
 */
data class ResumeWatch(
    private val target: String,
    private val startedAt: Long,
    private val limitMs: Long = LIMIT_MS,
    private val front: String? = null,
    private val since: Long = startedAt,
    /** When the TV was first seen anywhere but on the app, for the log. */
    val leftAt: Long? = null,
) {
    /** [foreground] is null while the TV has not said, on this connection, what it shows. */
    fun look(foreground: String?, now: Long): ResumeWatch {
        val app = foreground.takeIf { it !in ResumeTracker.SCREENSAVERS }
        if (app == front) return this
        return copy(front = app, since = now, leftAt = leftAt ?: now.takeIf { app != null && app != target })
    }

    /** The answer at [now], or null while it is too early. */
    fun arrival(now: Long): ResumeArrival? = when {
        front != null && front != target && now - since >= STEADY_MS -> ResumeArrival.ELSEWHERE
        now - startedAt < limitMs -> null
        front == target -> ResumeArrival.THERE
        front != null -> ResumeArrival.ELSEWHERE
        else -> ResumeArrival.UNKNOWN
    }

    /** When to ask [arrival] again if nothing changes before. */
    fun nextAt(now: Long): Long {
        val end = startedAt + limitMs
        val steady = since + STEADY_MS
        return if (front != null && front != target && steady > now) minOf(steady, end) else end
    }

    override fun toString(): String = "ResumeWatch(redacted)"

    companion object {
        /** How long home, or another app, must stay in front before it is the answer. */
        const val STEADY_MS = 2_000L

        /** The whole look, from the moment the TV says it is on. */
        const val LIMIT_MS = 6_000L

        /** After bringing the app back: how long the TV's home gets to come and cover it. */
        const val HOLD_MS = 3_500L
    }
}

/** How a resume brings an app to the front. Pure. */
object ResumePlan {
    /**
     * The route least likely to send the app to its home goes first. `market://launch?id=` has the
     * Play Store start the app as its icon does, and Android brings a task that still exists
     * forward as it was left (developer.android.com, "Tasks and the back stack"). Sony's
     * `setActiveApp` opens the one activity its uri names, in a way Sony does not document; a deep
     * link asks the app to go somewhere by definition, so it is last. [link] (YouTube's video and
     * second) is the place itself and goes before them all.
     */
    fun routes(packageName: String, link: String?, restOnline: Boolean, restUri: String?): DestinationPlan {
        val market = LaunchRoute.AppLink(AppEntry.marketLink(packageName))
        val plain = (listOf<LaunchRoute>(market) + LaunchPlan.routes(packageName, restOnline, restUri)).distinct()
        if (link == null) return DestinationPlan(plain, followUp = null)
        val first = LaunchPlan.toDestination(packageName, link, restOnline, restUri).routes.first()
        return DestinationPlan(listOf(first) + plain, followUp = link)
    }
}

/**
 * The log of one resume: the path it took and its timings, so a diagnostic says what the TV did.
 * Never what was on: no app, no input, no link beyond its kind.
 */
data class ResumeTrace(
    val wokenMs: Long? = null,
    val steps: List<String> = emptyList(),
) {
    fun watched(arrival: ResumeArrival, tookMs: Long, leftMs: Long?): ResumeTrace =
        step("looked $tookMs ms: ${arrival.words}" + leftMs?.let { ", first seen elsewhere at $it ms" }.orEmpty())

    fun launched(result: LaunchResult, tookMs: Long): ResumeTrace {
        val routes = result.attempts.joinToString { attempt ->
            val shown = attempt.foreground
            val kind = kind(attempt.route)
            when {
                !attempt.sent -> "$kind not sent"
                shown == null -> "$kind sent, tv silent"
                shown == result.packageName -> "$kind opened it"
                shown in ResumeTracker.HOMES -> "$kind sent, tv at home"
                else -> "$kind sent, tv on something else"
            }
        }.ifEmpty { "no route" }
        val again = result.followUpSent?.let { if (it) ", link again" else ", link again not sent" }.orEmpty()
        val skipped = result.restSkipped?.let { ", setActiveApp skipped: ${it.words}" }.orEmpty()
        return step("brought to front in $tookMs ms, ${result.verdict.name.lowercase()}: $routes$again$skipped")
    }

    fun step(words: String): ResumeTrace = copy(steps = steps + words)

    fun line(): String = (listOf("resume: " + (wokenMs?.let { "tv on after $it ms" } ?: "tv already on")) + steps).joinToString("; ")

    private fun kind(route: LaunchRoute): String = when (route) {
        is LaunchRoute.Rest -> "setActiveApp"
        is LaunchRoute.AppLink -> when {
            route.link.startsWith("market:") -> "launcher"
            route.link.startsWith(ResumePoint.WATCH) -> "video link"
            else -> "app link"
        }
    }
}
