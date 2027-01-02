package app.beansontoast.tutti.protocol.cast

import app.beansontoast.tutti.protocol.cast.CastFixtures.NOW
import app.beansontoast.tutti.protocol.cast.proto.CastMessage
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.security.cert.X509Certificate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class CastSessionTest {
    private class FakeCast : CastConnection {
        val inbox = Channel<ByteArray>(Channel.UNLIMITED)
        val sent = mutableListOf<CastMessage>()
        override val peerCertificate: X509Certificate = CastFixtures.tls
        override val incoming: Flow<ByteArray> = inbox.consumeAsFlow()
        override suspend fun send(bytes: ByteArray) { sent += CastFrameDecoder().feed(bytes) }
        override fun close() { inbox.close() }
        fun deliver(m: CastMessage) { inbox.trySend(CastFraming.encode(m)) }
    }

    private fun fromTv(source: String, namespace: String, json: String) = CastFraming.text(source, CastSession.SENDER, namespace, json)

    @Test fun `verifies, then follows the app in front, and reports its media`() = runTest {
        val tv = FakeCast()
        val seen = mutableListOf<CastNowPlaying?>()
        val session = CastSession(tv, { seen += it.nowPlaying }, clock = { NOW }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        assertEquals(listOf(CastDeviceAuth.NAMESPACE), tv.sent.map { it.namespace })

        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        runCurrent()
        assertEquals(listOf(CastNamespaces.CONNECTION, CastNamespaces.RECEIVER), tv.sent.drop(1).map { it.namespace })

        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.HEARTBEAT, """{"type":"PING"}"""))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER,
            """{"type":"RECEIVER_STATUS","status":{"applications":[{"appId":"APP1","transportId":"t-1","namespaces":[{"name":"${CastNamespaces.MEDIA}"}]}]}}"""))
        runCurrent()
        val after = tv.sent.drop(3)
        assertEquals("""{"type":"PONG"}""", after[0].payload_utf8)
        assertEquals(listOf("t-1", "t-1"), after.drop(1).map { it.destination_id })
        assertEquals(listOf(CastNamespaces.CONNECTION, CastNamespaces.MEDIA), after.drop(1).map { it.namespace })

        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","status":[{"mediaSessionId":1,"playerState":"PLAYING","currentTime":3,"media":{"duration":90,"metadata":{"title":"Sample Title"}}}]}"""))
        runCurrent()
        assertEquals("Sample Title", seen.last()?.title)

        tv.close()
        assertEquals(CastEnd.Closed("eof"), run.await())
        assertNull(seen.last())
        run.cancel()
    }

    @Test fun `the media status is re-read on the refresh tick and every reading reaches the diagnostic`() = runTest {
        val tv = FakeCast()
        val seen = mutableListOf<CastNowPlaying?>()
        val readings = mutableListOf<CastReading>()
        val session = CastSession(
            tv, { seen += it.nowPlaying }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root),
            onReading = { readings += it },
        )
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER,
            """{"type":"RECEIVER_STATUS","status":{"applications":[{"appId":"APP1","transportId":"t-1","namespaces":[{"name":"${CastNamespaces.MEDIA}"}]}]}}"""))
        runCurrent()
        fun mediaGets() = tv.sent.count { it.namespace == CastNamespaces.MEDIA && it.payload_utf8?.contains("GET_STATUS") == true }
        assertEquals(1, mediaGets())
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","requestId":3,"status":[{"mediaSessionId":1,"playerState":"PLAYING","currentTime":100,"media":{"duration":2589,"metadata":{"title":"Sample Title"}}}]}"""))
        runCurrent()

        testScheduler.advanceTimeBy(CastSession.REFRESH_MS + 1)
        runCurrent()
        assertEquals(2, mediaGets(), "the media status was not re-read")
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","requestId":5,"status":[{"mediaSessionId":1,"playerState":"PLAYING","currentTime":115}]}"""))
        runCurrent()
        assertEquals(listOf(100.0, 115.0), readings.map { it.currentTime })
        assertEquals(listOf(true, true), readings.map { it.answer })
        val latest = seen.last()!!
        assertEquals(2589.0, latest.durationSec)
        assertEquals(125.0, latest.positionAt(latest.readAtMillis + 10_000))

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `an unverified device gets nothing but the challenge, and its status is ignored`() = runTest {
        val tv = FakeCast()
        val seen = mutableListOf<CastNowPlaying?>()
        val session = CastSession(tv, { seen += it.nowPlaying }, clock = { NOW }, nonce = CastFixtures.nonce())
        val run = async { session.run() }
        runCurrent()
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","status":[{"playerState":"PLAYING","media":{"metadata":{"title":"Sample Title"}}}]}"""))
        // Signed by the test PKI, which the bundled Google roots do not trust.
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        assertEquals(CastEnd.Untrusted(CastAuthFailure.UNTRUSTED_CHAIN), run.await())
        assertEquals(1, tv.sent.size)
        assertEquals(listOf<CastNowPlaying?>(null), seen)
    }

    @Test fun `silence is unknown, another app is a stop, and an empty status is asked again on the next heartbeat`() = runTest {
        val tv = FakeCast()
        val reports = mutableListOf<CastReport>()
        val session = CastSession(tv, { reports += it }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        fun app(id: String, transport: String) =
            """{"type":"RECEIVER_STATUS","status":{"applications":[{"appId":"$id","transportId":"$transport","namespaces":[{"name":"${CastNamespaces.MEDIA}"}]}]}}"""
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        runCurrent()
        assertEquals(listOf<CastReport>(CastReport.Unknown), reports)
        fun mediaGets() = tv.sent.count { it.namespace == CastNamespaces.MEDIA && it.payload_utf8?.contains("GET_STATUS") == true }
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","status":[{"mediaSessionId":1,"playerState":"PLAYING","currentTime":3,"media":{"duration":90,"metadata":{"title":"Sample Title"}}}]}"""))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, """{"type":"MEDIA_STATUS","status":[]}"""))
        runCurrent()
        assertEquals(CastReport.Unknown, reports.last())
        val before = mediaGets()
        testScheduler.advanceTimeBy(CastSession.HEARTBEAT_MS + 1)
        runCurrent()
        assertEquals(before + 1, mediaGets(), "an empty status waits for the refresh instead of the next heartbeat")

        // The same app on a new transport says nothing; another app is a confirmed end.
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-2")))
        runCurrent()
        assertEquals(CastReport.Unknown, reports.last())
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP2", "t-3")))
        runCurrent()
        assertEquals(CastReport.Stopped, reports.last())

        tv.close()
        run.await()
        assertEquals(CastReport.Unknown, reports.last(), "the end of a session is silence, not a stop")
        run.cancel()
    }

    private fun app(id: String, transport: String) =
        """{"type":"RECEIVER_STATUS","status":{"applications":[{"appId":"$id","transportId":"$transport","namespaces":[{"name":"${CastNamespaces.MEDIA}"}]}]}}"""

    private val episode =
        """{"type":"MEDIA_STATUS","requestId":4,"status":[{"mediaSessionId":7,"playerState":"PAUSED","currentTime":61.5,""" +
            """"media":{"contentId":"https://cdn.example/stream/abc123.m3u8","duration":2589,"metadata":{"metadataType":2,""" +
            """"title":"Sample Show","artist":"S1:E5 – Sample Episode","images":[{"url":"https://image.tmdb.org/t/p/w500/sample.jpg"}]}}}]}"""

    @Test fun `a transport the app closes is found again by asking the receiver`() = runTest {
        val tv = FakeCast()
        val reports = mutableListOf<CastReport>()
        val session = CastSession(tv, { reports += it }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, episode))
        runCurrent()
        assertEquals("Sample Show", reports.last().nowPlaying?.title)
        fun receiverGets() = tv.sent.count { it.namespace == CastNamespaces.RECEIVER && it.payload_utf8?.contains("GET_STATUS") == true }
        val before = receiverGets()

        // The app closes our virtual connection but stays in front on the same transport: the
        // receiver has nothing new to push, so tutti has to ask.
        tv.deliver(fromTv("t-1", CastNamespaces.CONNECTION, """{"type":"CLOSE"}"""))
        runCurrent()
        assertEquals(CastReport.Unknown, reports.last())
        assertEquals(before + 1, receiverGets(), "a closed transport asks the receiver at once")

        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        runCurrent()
        val reconnect = tv.sent.takeLast(2)
        assertEquals(listOf("t-1", "t-1"), reconnect.map { it.destination_id })
        assertEquals(listOf(CastNamespaces.CONNECTION, CastNamespaces.MEDIA), reconnect.map { it.namespace })
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, episode))
        runCurrent()
        assertEquals("Sample Show", reports.last().nowPlaying?.title)

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `with no media app known, the refresh asks the receiver instead of nothing`() = runTest {
        val tv = FakeCast()
        val session = CastSession(tv, { }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        runCurrent()
        fun receiverGets() = tv.sent.count { it.namespace == CastNamespaces.RECEIVER && it.payload_utf8?.contains("GET_STATUS") == true }
        assertEquals(1, receiverGets())
        testScheduler.advanceTimeBy(CastSession.REFRESH_MS + 1)
        runCurrent()
        assertEquals(2, receiverGets(), "a receiver status we missed is asked for on the refresh")
        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `with a media app known, the refresh also asks the receiver and follows an app it never pushed`() = runTest {
        val tv = FakeCast()
        val reports = mutableListOf<CastReport>()
        val session = CastSession(tv, { reports += it }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, episode))
        runCurrent()
        assertEquals("Sample Show", reports.last().nowPlaying?.title)
        fun receiverGets() = tv.sent.count { it.namespace == CastNamespaces.RECEIVER && it.payload_utf8?.contains("GET_STATUS") == true }
        val before = receiverGets()

        // Another app came to the front from the TV's own remote and the receiver pushed nothing.
        testScheduler.advanceTimeBy(CastSession.REFRESH_MS + 1)
        runCurrent()
        assertEquals(before + 1, receiverGets(), "the refresh asks the receiver even with an app known")

        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP2", "t-2")))
        runCurrent()
        assertEquals(CastReport.Stopped, reports.last(), "another app in front ends the old item")
        val follow = tv.sent.takeLast(2)
        assertEquals(listOf("t-2", "t-2"), follow.map { it.destination_id })
        assertEquals(listOf(CastNamespaces.CONNECTION, CastNamespaces.MEDIA), follow.map { it.namespace })
        tv.deliver(fromTv("t-2", CastNamespaces.MEDIA,
            """{"type":"MEDIA_STATUS","status":[{"mediaSessionId":3,"playerState":"PLAYING","currentTime":5,"media":{"duration":60,"metadata":{"title":"Other Title"}}}]}"""))
        runCurrent()
        assertEquals("Other Title", reports.last().nowPlaying?.title)

        // The same app on the same transport, asked again, changes nothing.
        val sentBefore = tv.sent.size
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP2", "t-2")))
        runCurrent()
        assertEquals(sentBefore, tv.sent.size)
        assertEquals("Other Title", reports.last().nowPlaying?.title)

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `the event log lines carry states and presence, never the title, episode, image or stream`() = runTest {
        val tv = FakeCast()
        val lines = mutableListOf<String>()
        val session = CastSession(tv, { }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root), onEvent = { lines += it })
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, episode))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, episode))
        tv.deliver(fromTv("t-1", CastNamespaces.MEDIA, """{"type":"MEDIA_STATUS","status":[]}"""))
        tv.deliver(fromTv("t-1", CastNamespaces.CONNECTION, """{"type":"CLOSE"}"""))
        runCurrent()
        tv.close()
        run.await()

        assertEquals(
            listOf(
                "device auth verified",
                "receiver apps: APP1(media)",
                "media app APP1 in front",
                "PAUSED, title yes, position yes, duration yes, images yes, first image allowed yes, answer, same session: playing",
                "media status empty: unknown",
                "media app APP1: transport closed, asking the receiver again",
            ),
            lines,
            "an unchanged status is logged once",
        )
        val all = lines.joinToString("\n")
        for (secret in listOf("Sample Show", "S1:E5", "Sample Episode", "tmdb", "sample.jpg", "abc123", "cdn.example", "t-1", "61.5", "2589")) {
            assertFalse(secret in all, "the log holds $secret")
        }
        run.cancel()
    }

    @Test fun `unanswered media polls re-connect the virtual transport without dropping the session`() = runTest {
        val tv = FakeCast()
        val session = CastSession(tv, { }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        runCurrent()
        fun appConnects() = tv.sent.count { it.destination_id == "t-1" && it.namespace == CastNamespaces.CONNECTION }
        assertEquals(1, appConnects())

        // Poll 1 happened on start (unanswered=1). Next heartbeat sends poll 2 (unanswered=2).
        testScheduler.advanceTimeBy(CastSession.HEARTBEAT_MS + 1)
        runCurrent()
        assertEquals(1, appConnects())

        // Third poll sees 2 consecutive unanswered polls and re-CONNECTs before GET_STATUS.
        testScheduler.advanceTimeBy(CastSession.HEARTBEAT_MS + 1)
        runCurrent()
        assertEquals(2, appConnects(), "expected virtual transport re-CONNECT after 2 unanswered polls")

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `refreshNow polls both the media app and the receiver immediately`() = runTest {
        val tv = FakeCast()
        val session = CastSession(tv, { }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, app("APP1", "t-1")))
        runCurrent()
        fun mediaGets() = tv.sent.count { it.namespace == CastNamespaces.MEDIA && it.payload_utf8?.contains("GET_STATUS") == true }
        fun receiverGets() = tv.sent.count { it.namespace == CastNamespaces.RECEIVER && it.payload_utf8?.contains("GET_STATUS") == true }
        val mediaBefore = mediaGets()
        val receiverBefore = receiverGets()

        session.refreshNow()
        assertEquals(mediaBefore + 1, mediaGets())
        assertEquals(receiverBefore + 1, receiverGets())

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `a new sessionId on the same transportId reconnects and asks for status`() = runTest {
        val tv = FakeCast()
        val session = CastSession(tv, { }, clock = { NOW + testScheduler.currentTime }, nonce = CastFixtures.nonce(), roots = listOf(CastFixtures.root))
        val run = async { session.run() }
        runCurrent()
        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        fun appWithSession(sessionId: String) =
            """{"type":"RECEIVER_STATUS","status":{"applications":[{"appId":"APP1","transportId":"t-1","sessionId":"$sessionId","namespaces":[{"name":"${CastNamespaces.MEDIA}"}]}]}}"""
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, appWithSession("s-1")))
        runCurrent()
        fun appConnects() = tv.sent.count { it.destination_id == "t-1" && it.namespace == CastNamespaces.CONNECTION }
        assertEquals(1, appConnects())

        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, appWithSession("s-2")))
        runCurrent()
        assertEquals(2, appConnects(), "a new sessionId on the same transportId must re-CONNECT")

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `onReady fires once on first RECEIVER_STATUS and logs verified and receiver apps even without a media app`() = runTest {
        val tv = FakeCast()
        val events = mutableListOf<String>()
        var readyCount = 0
        val session = CastSession(
            tv,
            onReport = {},
            clock = { NOW + testScheduler.currentTime },
            nonce = CastFixtures.nonce(),
            roots = listOf(CastFixtures.root),
            onEvent = { events += it },
            onReady = { readyCount++ },
        )
        val run = async { session.run() }
        runCurrent()
        assertEquals(0, readyCount)

        tv.deliver(CastFraming.binary(CastSession.RECEIVER, CastSession.SENDER, CastDeviceAuth.NAMESPACE, CastFixtures.reply()))
        runCurrent()
        assertEquals(0, readyCount)
        assertEquals(listOf("device auth verified"), events)

        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, """{"type":"RECEIVER_STATUS","status":{"applications":[]}}"""))
        runCurrent()
        assertEquals(1, readyCount)
        assertEquals(listOf("device auth verified", "receiver apps: none"), events)

        // A second identical RECEIVER_STATUS neither fires onReady again nor spams the event log.
        tv.deliver(fromTv(CastSession.RECEIVER, CastNamespaces.RECEIVER, """{"type":"RECEIVER_STATUS","status":{"applications":[]}}"""))
        runCurrent()
        assertEquals(1, readyCount)
        assertEquals(listOf("device auth verified", "receiver apps: none"), events)

        tv.close()
        run.await()
        run.cancel()
    }

    @Test fun `cancelling before RECEIVER_STATUS never triggers onReady`() = runTest {
        val tv = FakeCast()
        var readyCount = 0
        val session = CastSession(
            tv,
            onReport = {},
            clock = { NOW },
            nonce = CastFixtures.nonce(),
            roots = listOf(CastFixtures.root),
            onReady = { readyCount++ },
        )
        val run = async { session.run() }
        runCurrent()
        run.cancel()
        runCurrent()
        assertEquals(0, readyCount)
    }
}
