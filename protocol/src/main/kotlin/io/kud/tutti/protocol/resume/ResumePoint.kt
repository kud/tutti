package io.kud.tutti.protocol.resume

import io.kud.tutti.protocol.apps.AppShortcuts
import io.kud.tutti.protocol.apps.AppsScreen
import io.kud.tutti.protocol.cast.CastNowPlaying
import io.kud.tutti.protocol.cast.CastPlayerState
import io.kud.tutti.protocol.share.WatchShare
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
 */
data class ResumeTracker(
    private val packageName: String? = null,
    private val source: String? = null,
    private val homeSince: Long? = null,
    private val cast: CastNowPlaying? = null,
    private val seenAt: Long? = null,
    private val wasOn: Boolean = false,
) {
    fun look(look: ResumeLook, now: Long): Pair<ResumeTracker, ResumeChange> = when (look.powered) {
        null -> this to ResumeChange.None
        true -> on(look, now) to ResumeChange.None
        false -> when {
            !wasOn -> this to ResumeChange.None
            else -> copy(wasOn = false) to (point(now)?.let(ResumeChange::Keep) ?: ResumeChange.Drop)
        }
    }

    private fun on(look: ResumeLook, now: Long): ResumeTracker {
        val app = look.foreground
        val seen = copy(seenAt = now, wasOn = true)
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
        if (homeSince != null && now - homeSince > HOME_SETTLE_MS) return null
        if (source != null) return ResumePoint(source = source, seenAt = at)
        val app = packageName ?: return null
        val playing = cast?.takeIf { AppShortcuts.isYouTube(app) && now - it.readAtMillis in 0..CastNowPlaying.MAX_RUN_MS && it.state != CastPlayerState.IDLE }
        val video = WatchShare.youTubeVideoId(playing?.imageUrl)
        // No duration is live content: its position means nothing later.
        val position = playing?.takeIf { video != null && it.durationSec != null }?.positionAt(now)
            ?.let { (it.toLong() - ResumePoint.REWIND_SEC).coerceAtLeast(0) }
        return ResumePoint(packageName = app, videoId = video, positionSec = position, seenAt = at)
    }

    override fun toString(): String = "ResumeTracker(redacted)"

    companion object {
        const val HOME_SETTLE_MS: Long = 10_000L
        private val HOMES = setOf(AppsScreen.GOOGLE_TV_LAUNCHER, "com.google.android.tvlauncher")

        /** The ambient screen: the app under it is still where he was. */
        private val SCREENSAVERS = setOf("com.google.android.backdrop", "com.google.android.apps.tv.dreamx")
    }
}
