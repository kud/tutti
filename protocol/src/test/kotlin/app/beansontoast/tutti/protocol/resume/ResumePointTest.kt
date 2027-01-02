package app.beansontoast.tutti.protocol.resume

import app.beansontoast.tutti.protocol.apps.LaunchAttempt
import app.beansontoast.tutti.protocol.apps.LaunchResult
import app.beansontoast.tutti.protocol.apps.LaunchRoute
import app.beansontoast.tutti.protocol.apps.LaunchVerdict
import app.beansontoast.tutti.protocol.cast.CastNowPlaying
import app.beansontoast.tutti.protocol.cast.CastPlayerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResumePointTest {
    private val youTube = "com.google.android.youtube.tv"
    private val films = "com.example.films"
    private val home = "com.google.android.apps.tv.launcherx"
    private val id = "abcdefghijk"

    private fun cast(at: Long, position: Double = 100.0, duration: Double? = 600.0, state: CastPlayerState = CastPlayerState.PLAYING) =
        CastNowPlaying("Title", null, state, position, duration, 1.0, at, imageUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg")

    private fun on(app: String?, cast: CastNowPlaying? = null, source: String? = null) = ResumeLook(true, app, source, cast)
    private val off = ResumeLook(false, null, null, null)
    private val silent = ResumeLook(null, null, null, null)

    private fun run(vararg looks: Pair<Long, ResumeLook>): ResumeChange {
        var tracker = ResumeTracker()
        var last: ResumeChange = ResumeChange.None
        for ((at, look) in looks) tracker.look(look, at).let { (next, change) ->
            tracker = next
            last = change
        }
        return last
    }

    private fun kept(vararg looks: Pair<Long, ResumeLook>) = (run(*looks) as ResumeChange.Keep).point

    @Test fun `a YouTube video comes back at its second less five`() {
        val point = kept(1_000L to on(youTube, cast(at = 1_000L)), 11_000L to off)
        assertEquals("https://www.youtube.com/watch?v=$id&t=105s", point.link)
    }

    @Test fun `a paused video holds its second, a live one has none`() {
        assertEquals(95L, kept(0L to on(youTube, cast(0L, state = CastPlayerState.PAUSED)), 30_000L to off).positionSec)
        val live = kept(0L to on(youTube, cast(0L, duration = null)), 1_000L to off)
        assertEquals("https://www.youtube.com/watch?v=$id", live.link)
    }

    @Test fun `an old reading or another app keeps the app alone`() {
        val old = kept(0L to on(youTube, cast(0L)), 60_000L to off)
        assertEquals(youTube, old.packageName)
        assertNull(old.link)
        assertNull(kept(0L to on(films, cast(0L)), 1_000L to off).link)
    }

    @Test fun `Cast going quiet as the TV goes off keeps the video, a new app does not inherit it`() {
        assertEquals(id, kept(0L to on(youTube, cast(0L)), 1_000L to on(youTube), 2_000L to off).videoId)
        assertNull(kept(0L to on(films, cast(0L)), 1_000L to on(youTube), 2_000L to off).videoId)
    }

    @Test fun `home for an instant is the TV going off, home for longer is having left`() {
        assertEquals(films, kept(0L to on(films), 1_000L to on(home), 5_000L to off).packageName)
        assertEquals(ResumeChange.Drop, run(0L to on(films), 1_000L to on(home), 12_000L to off))
    }

    @Test fun `an input wins over the app under it`() {
        val point = kept(0L to on(films, source = "extInput:hdmi?port=2"), 1_000L to off)
        assertEquals("extInput:hdmi?port=2", point.source)
        assertNull(point.packageName)
        assertEquals(films, kept(0L to on(films, source = "extInput:hdmi?port=2"), 1_000L to on(films), 2_000L to off).packageName)
    }

    @Test fun `silence changes nothing and dates the point from the last look`() {
        assertEquals(ResumeChange.None, run(0L to on(films), 1_000L to silent))
        assertEquals(0L, kept(0L to on(films), 1_000L to silent, 90_000L to off).seenAt)
        assertEquals(ResumeChange.None, run(0L to off))
        assertEquals(ResumeChange.None, run(0L to on(films), 1_000L to off, 2_000L to off))
    }

    @Test fun `a point lasts a day`() {
        val point = ResumePoint(packageName = films, seenAt = 0L)
        assertTrue(point.validAt(ResumePoint.KEEP_MS - 1))
        assertFalse(point.validAt(ResumePoint.KEEP_MS))
    }

    private fun tracked(vararg looks: Pair<Long, ResumeLook>): ResumeTracker =
        looks.fold(ResumeTracker()) { tracker, (at, look) -> tracker.look(look, at).first }

    @Test fun `a switch-off nobody saw is offered from what was written while the TV was on`() {
        val written = tracked(0L to on(films)).lastSeen(1_000L)!!
        assertEquals(ResumeRecord(seen = ResumePoint(packageName = films, seenAt = 0L), seenOn = true), written)
        val (_, change) = ResumeTracker.restored(written.at(60_000L)).look(off, 60_000L)
        assertEquals(films, (change as ResumeChange.Keep).point.packageName)
    }

    @Test fun `what is written never names a video`() {
        val written = tracked(0L to on(youTube, cast(0L))).lastSeen(1_000L)!!
        assertEquals(youTube, written.seen?.packageName)
        assertNull(written.seen?.videoId)
        assertNull(written.seen?.positionSec)
        assertEquals("ResumeRecord(redacted)", written.toString())
    }

    @Test fun `last seen at home, a missed switch-off drops the older point`() {
        val written = tracked(0L to on(films), 1_000L to on(home), 15_000L to on(home)).lastSeen(15_000L)!!
        assertEquals(ResumeRecord(seenOn = true), written)
        assertEquals(ResumeChange.Drop, ResumeTracker.restored(written).look(off, 60_000L).second)
    }

    @Test fun `home as the link drops is the TV going off, however late that is learnt`() {
        assertEquals(films, kept(0L to on(films), 1_000L to on(home), 2_000L to silent, 90_000L to off).packageName)
    }

    @Test fun `a day later nothing is read back`() {
        val record = ResumeRecord(ResumePoint(packageName = films, seenAt = 0L), ResumePoint(packageName = films, seenAt = 0L), seenOn = true)
        assertEquals(record, record.at(ResumePoint.KEEP_MS - 1))
        assertTrue(record.at(ResumePoint.KEEP_MS).empty)
        assertEquals(ResumeChange.None, ResumeTracker.restored(record.at(ResumePoint.KEEP_MS)).look(off, ResumePoint.KEEP_MS).second)
    }

    @Test fun `the file is written for another place, or the same one much later`() {
        fun seen(app: String, at: Long) = ResumeRecord(seen = ResumePoint(packageName = app, seenAt = at), seenOn = true)
        assertFalse(ResumeTracker.worthWriting(seen(films, 0L), seen(films, 15_000L)))
        assertTrue(ResumeTracker.worthWriting(seen(films, 0L), seen(films, ResumeTracker.REWRITE_MS)))
        assertTrue(ResumeTracker.worthWriting(seen(films, 0L), seen(youTube, 1L)))
        assertTrue(ResumeTracker.worthWriting(seen(films, 0L), ResumeRecord()))
    }

    @Test fun `neither the point nor a launch trace names the video`() {
        val point = kept(0L to on(youTube, cast(0L)), 1_000L to off)
        assertFalse(id in point.toString())
        val trace = LaunchResult(youTube, LaunchVerdict.CONFIRMED, listOf(LaunchAttempt(LaunchRoute.AppLink(point.link!!), true, youTube))).trace()
        assertFalse(id in trace)
        assertTrue("video withheld" in trace)
    }
}
