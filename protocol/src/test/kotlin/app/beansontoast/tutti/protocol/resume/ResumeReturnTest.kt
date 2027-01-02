package app.beansontoast.tutti.protocol.resume

import app.beansontoast.tutti.protocol.apps.LaunchAttempt
import app.beansontoast.tutti.protocol.apps.LaunchResult
import app.beansontoast.tutti.protocol.apps.LaunchRoute
import app.beansontoast.tutti.protocol.apps.LaunchVerdict
import app.beansontoast.tutti.protocol.atv.RemoteSession
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.atv.disconnected
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteAppInfo
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteImeKeyInject
import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ResumeReturnTest {
    private val netflix = "com.netflix.ninja"
    private val youTube = "com.google.android.youtube.tv"
    private val home = "com.google.android.apps.tv.launcherx"
    private val ambient = "com.google.android.apps.tv.dreamx"
    private val video = ResumePoint.WATCH + "abcdefghijk&t=95s"

    /** The first answer, and when, as the controller asks: at each report and at [ResumeWatch.nextAt]. */
    private fun watch(vararg reports: Pair<Long, String?>, limit: Long = ResumeWatch.LIMIT_MS): Pair<Long, ResumeArrival> {
        var watch = ResumeWatch(netflix, startedAt = 0L, limitMs = limit)
        val waiting = reports.toMutableList()
        var now = 0L
        while (true) {
            while (waiting.isNotEmpty() && waiting.first().first <= now) watch = watch.look(waiting.removeAt(0).second, now)
            watch.arrival(now)?.let { return now to it }
            now = minOf(watch.nextAt(now), waiting.firstOrNull()?.first ?: Long.MAX_VALUE)
        }
    }

    @Test fun `an app the TV came back on is left alone, once the look is over`() {
        assertEquals(6_000L to ResumeArrival.THERE, watch(0L to netflix))
        assertEquals(6_000L to ResumeArrival.THERE, watch(0L to null, 3_000L to netflix))
    }

    @Test fun `home or the screensaver passing by is not the answer`() {
        assertEquals(6_000L to ResumeArrival.THERE, watch(0L to home, 1_500L to netflix))
        assertEquals(6_000L to ResumeArrival.THERE, watch(0L to ambient, 4_000L to netflix))
    }

    @Test fun `home that stays is the answer, soon`() {
        assertEquals(2_000L to ResumeArrival.ELSEWHERE, watch(0L to home))
        // The app remembered from before the switch-off, then the screen lights up on home.
        assertEquals(5_000L to ResumeArrival.ELSEWHERE, watch(0L to netflix, 3_000L to home))
        assertEquals(6_000L to ResumeArrival.ELSEWHERE, watch(0L to netflix, 5_500L to home))
    }

    @Test fun `a TV that says nothing, or only its screensaver, is unknown`() {
        assertEquals(6_000L to ResumeArrival.UNKNOWN, watch(0L to null))
        assertEquals(6_000L to ResumeArrival.UNKNOWN, watch(0L to ambient))
    }

    @Test fun `the app remembered across a dropped link is not what the TV says`() {
        val session = RemoteSession()
        val said = session.reduce(RemoteState(ready = true), RemoteMessage(remote_ime_key_inject = RemoteImeKeyInject(app_info = RemoteAppInfo(app_package = netflix)))).state
        assertTrue(said.appHeard)
        val dropped = said.disconnected()
        assertEquals(netflix, dropped.currentApp)
        assertFalse(dropped.appHeard)
    }

    @Test fun `the launcher's way first, a deep link last`() {
        val plan = ResumePlan.routes(netflix, link = null, restOnline = true, restUri = "uri")
        assertEquals(
            listOf(LaunchRoute.AppLink("market://launch?id=$netflix"), LaunchRoute.Rest("uri"), LaunchRoute.AppLink("netflix://")),
            plan.routes,
        )
        assertNull(plan.followUp)
    }

    @Test fun `a video is its own place, before every other route`() {
        val plan = ResumePlan.routes(youTube, video, restOnline = false, restUri = null)
        assertEquals(LaunchRoute.AppLink(video), plan.routes.first())
        assertEquals(LaunchRoute.AppLink("market://launch?id=$youTube"), plan.routes[1])
        assertEquals(video, plan.followUp)
    }

    @Test fun `the log says the path and the timings, never what was on`() {
        val result = LaunchResult(
            youTube,
            LaunchVerdict.CONFIRMED,
            listOf(LaunchAttempt(LaunchRoute.AppLink(video), true, home), LaunchAttempt(LaunchRoute.Rest("com.sony.dtv.$youTube"), true, youTube)),
        )
        val line = ResumeTrace(wokenMs = 5_200L).watched(ResumeArrival.ELSEWHERE, 2_000L, 0L).launched(result, 3_400L).line()
        assertEquals(
            "resume: tv on after 5200 ms; looked 2000 ms: elsewhere, first seen elsewhere at 0 ms; " +
                "brought to front in 3400 ms, confirmed: video link sent, tv at home, setActiveApp opened it",
            line,
        )
        assertFalse("youtube" in line.lowercase())
        assertFalse("abcdefghijk" in line)
    }
}
