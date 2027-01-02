package app.beansontoast.tutti.protocol.resume

import app.beansontoast.tutti.protocol.apps.AppShortcuts
import app.beansontoast.tutti.protocol.apps.AppsScreen
import app.beansontoast.tutti.protocol.cast.CastNowPlaying
import app.beansontoast.tutti.protocol.cast.CastPlayerState
import app.beansontoast.tutti.protocol.share.WatchShare
import kotlinx.serialization.Serializable

/**
 * What the TV showed when it went off, for the card's "Resume" (Erwann, 2026-12-30: « un bouton
 * pour revenir pile poil où on était avant d'éteindre la TV »): an app or an input, and for
 * YouTube the video and the second. Viewing data: [toString] never prints it, nothing logs it, and
 * it is kept on this phone only, for [KEEP_MS] at most.
 */
@Serializable
data class ResumePoint(
    val packageName: String? = null,
    /** An input or a channel, as the TV names it; it wins over [packageName]. */
    val source: String? = null,
    val videoId: String? = null,
    val positionSec: Long? = null,
    /** When the TV was last seen on, wall clock. */
    val seenAt: Long,
) {
    /** The link that opens the video where it was, or null for the app as it comes. */
    val link: String?
        get() = videoId?.let { id -> WATCH + id + positionSec?.takeIf { it > 0 }?.let { "&t=${it}s" }.orEmpty() }

    fun validAt(now: Long): Boolean = now - seenAt in 0 until KEEP_MS

    override fun toString(): String = "ResumePoint(redacted)"

    companion object {
        const val KEEP_MS: Long = 24 * 60 * 60 * 1000L

        /** A little before, so the thread of what was said is picked up. */
        const val REWIND_SEC: Long = 5L

        const val WATCH: String = "https://www.youtube.com/watch?v="

        /** A link as a log may carry it: one that names a video loses its id and its time. */
        fun loggable(link: String): String = if (link.startsWith(WATCH)) "https://www.youtube.com/watch (video withheld)" else link
    }
}

/**
 * What this phone keeps for "Resume", one file: [kept], the point on offer, and what the TV was last
 * seen on ([seen], the app or input alone, never a video), for a switch-off tutti did not witness.
 * [seenOn] with no [seen] means it was last seen on with nowhere to go back to (its home).
 */
@Serializable
data class ResumeRecord(val kept: ResumePoint? = null, val seen: ResumePoint? = null, val seenOn: Boolean = false) {
    val empty: Boolean get() = kept == null && !seenOn

    /** Nothing older than a day is read back. */
    fun at(now: Long): ResumeRecord {
        val freshSeen = seen?.takeIf { it.validAt(now) }
        return ResumeRecord(kept?.takeIf { it.validAt(now) }, freshSeen, seenOn && (seen == null || freshSeen != null))
    }

    override fun toString(): String = "ResumeRecord(redacted)"
}

/** One look at the TV. [powered] null is no news at all: the rest is then ignored. */
data class ResumeLook(val powered: Boolean?, val foreground: String?, val source: String?, val cast: CastNowPlaying?)

/** What to do with the kept point after a look. */
sealed interface ResumeChange {
    data object None : ResumeChange
    data class Keep(val point: ResumePoint) : ResumeChange
    data object Drop : ResumeChange
}

/**
 * Follows what the TV shows and, when it goes off, says where to come back to. Pure.
 *
 * A TV going off often shows its home or screensaver for an instant first, so home counts as "he
 * left the app" only after [HOME_SETTLE_MS]. A video counts while its last Cast reading is fresh
 * ([CastNowPlaying.MAX_RUN_MS]): an older one may have ended, and the app alone beats a wrong video.
 *
 * A switch-off tutti did not see (the link down, the process gone) is settled at the next look that
 * finds the TV off: the last place it was seen on is offered, never a point older than that.
 */
data class ResumeTracker(
    private val packageName: String? = null,
    private val source: String? = null,
    private val homeSince: Long? = null,
    private val cast: CastNowPlaying? = null,
    private val seenAt: Long? = null,
    private val wasOn: Boolean = false,
    /** When the TV stopped being heard: home time is not counted past it. */
    private val silentSince: Long? = null,
) {
    fun look(look: ResumeLook, now: Long): Pair<ResumeTracker, ResumeChange> = when (look.powered) {
        null -> copy(silentSince = silentSince ?: now) to ResumeChange.None
        true -> on(look, now) to ResumeChange.None
        false -> when {
            !wasOn -> this to ResumeChange.None
            else -> copy(wasOn = false) to (point(now)?.let(ResumeChange::Keep) ?: ResumeChange.Drop)
        }
    }

    private fun on(look: ResumeLook, now: Long): ResumeTracker {
        val app = look.foreground
        val seen = copy(seenAt = now, wasOn = true, silentSince = null)
        return when {
            look.source != null -> seen.copy(packageName = null, source = look.source, homeSince = null, cast = null)
            app == null || app in SCREENSAVERS -> seen
            app in HOMES -> seen.copy(homeSince = homeSince ?: now)
            app != packageName || source != null -> seen.copy(packageName = app, source = null, homeSince = null, cast = look.cast)
            else -> seen.copy(homeSince = null, cast = look.cast ?: cast)
        }
    }

    private fun point(now: Long): ResumePoint? {
        val at = seenAt ?: return null
        if (atHome(now)) return null
        if (source != null) return ResumePoint(source = source, seenAt = at)
        val app = packageName ?: return null
        val playing = cast?.takeIf { AppShortcuts.isYouTube(app) && now - it.readAtMillis in 0..CastNowPlaying.MAX_RUN_MS && it.state != CastPlayerState.IDLE }
        val video = WatchShare.youTubeVideoId(playing?.imageUrl)
        // No duration is live content: its position means nothing later.
        val position = playing?.takeIf { video != null && it.durationSec != null }?.positionAt(now)
            ?.let { (it.toLong() - ResumePoint.REWIND_SEC).coerceAtLeast(0) }
        return ResumePoint(packageName = app, videoId = video, positionSec = position, seenAt = at)
    }

    private fun atHome(now: Long): Boolean = homeSince != null && (silentSince ?: now) - homeSince > HOME_SETTLE_MS

    /** What to write down while the TV is on, in case its switch-off goes unseen; null when it is not on. */
    fun lastSeen(now: Long): ResumeRecord? {
        if (!wasOn) return null
        return ResumeRecord(seen = point(now)?.copy(videoId = null, positionSec = null), seenOn = true)
    }

    override fun toString(): String = "ResumeTracker(redacted)"

    companion object {
        const val HOME_SETTLE_MS: Long = 10_000L

        /** How often a TV that stays on is looked at again, so a long stay at home is noticed. */
        const val LOOK_EVERY_MS: Long = 15_000L

        /** How old the written [ResumeRecord.seen] may grow while nothing changes. */
        const val REWRITE_MS: Long = 5 * 60_000L

        /** Picks up after a restart: the TV was last seen as [record] says, and is not heard yet. */
        fun restored(record: ResumeRecord): ResumeTracker =
            if (!record.seenOn) {
                ResumeTracker()
            } else {
                ResumeTracker(packageName = record.seen?.packageName, source = record.seen?.source, seenAt = record.seen?.seenAt, wasOn = true)
            }

        /** Whether [now] is worth writing over [written]: another place, or the same one much later. */
        fun worthWriting(written: ResumeRecord, now: ResumeRecord): Boolean {
            if (written.kept != now.kept || written.seenOn != now.seenOn) return true
            val a = written.seen
            val b = now.seen
            return a?.packageName != b?.packageName || a?.source != b?.source || (a != null && b != null && b.seenAt - a.seenAt >= REWRITE_MS)
        }

        internal val HOMES = setOf(AppsScreen.GOOGLE_TV_LAUNCHER, "com.google.android.tvlauncher")

        /** The ambient screen: the app under it is still where he was. */
        internal val SCREENSAVERS = setOf("com.google.android.backdrop", "com.google.android.apps.tv.dreamx")
    }
}
