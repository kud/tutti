package app.beansontoast.tutti.protocol.theatre

import app.beansontoast.tutti.protocol.net.Connection
import app.beansontoast.tutti.protocol.net.TcpConnector
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Framing, decoder variants, paced refresh and the wire log: what the Bar 9 might do differently. */
class TheatreWireTest {
    // region framing

    @Test
    fun `objects with no delimiter at all are split`() {
        val out = JsonStreamSplitter().feed("""{"id":1,"type":"result","value":"ACK"}{"type":"notify","feature":"main.mute","value":"on"}""".encodeToByteArray())
        assertEquals(2, out.size)
        assertIs<TheatreInbound.Notify>(TheatreCodec.decode(out[1]))
    }

    @Test
    fun `newline, CRLF and NUL separators all work`() {
        val text = "{\"a\":1}\n{\"b\":2}\r\n{\"c\":3}\u0000{\"d\":4}"
        assertEquals(listOf("""{"a":1}""", """{"b":2}""", """{"c":3}""", """{"d":4}"""), JsonStreamSplitter().feed(text.encodeToByteArray()))
    }

    @Test
    fun `an object cut across reads, braces in strings and a split multibyte character`() {
        val whole = """{"feature":"x","value":"a}{\"b é"}""".encodeToByteArray()
        val splitter = JsonStreamSplitter()
        val cut = whole.size - 3 // inside the two bytes of é, or just after
        assertTrue(splitter.feed(whole.copyOfRange(0, cut)).isEmpty())
        val out = splitter.feed(whole.copyOfRange(cut, whole.size))
        assertEquals(listOf(whole.decodeToString()), out)
        assertEquals("a}{\"b é", (TheatreCodec.decode(out[0]) as TheatreInbound.Notify).value)
    }

    @Test
    fun `an oversized object is dropped and the next one still arrives`() {
        val splitter = JsonStreamSplitter(maxObjectBytes = 16)
        val out = splitter.feed("""{"value":"${"x".repeat(40)}"}{"ok":1}""".encodeToByteArray())
        assertEquals(listOf("""{"ok":1}"""), out)
    }

    // endregion

    // region decoder variants

    @Test
    fun `a string id is matched like a number`() {
        assertEquals(TheatreInbound.Result(7, "main.power", "on"), TheatreCodec.decode("""{"id":"7","type":"result","feature":"main.power","value":"on"}"""))
    }

    @Test
    fun `numeric and boolean values keep their text`() {
        assertEquals("21", (TheatreCodec.decode("""{"id":2,"type":"result","feature":"main.volumestep","value":21}""") as TheatreInbound.Result).value)
        assertEquals("true", (TheatreCodec.decode("""{"type":"notify","feature":"audio.nightmode","value":true}""") as TheatreInbound.Notify).value)
    }

    @Test
    fun `type in another case is accepted`() {
        assertIs<TheatreInbound.Result>(TheatreCodec.decode("""{"id":1,"type":"Result","value":"ACK"}"""))
        assertIs<TheatreInbound.Notify>(TheatreCodec.decode("""{"type":"NOTIFY","feature":"main.mute","value":"on"}"""))
    }

    @Test
    fun `no type is a result with an id, a notify with a feature and no id`() {
        assertEquals(TheatreInbound.Result(4, null, "off"), TheatreCodec.decode("""{"id":4,"value":"off"}"""))
        assertEquals(TheatreInbound.Notify("main.mute", "on"), TheatreCodec.decode("""{"feature":"main.mute","value":"on"}"""))
        assertIs<TheatreInbound.Malformed>(TheatreCodec.decode("""{"feature":"main.mute"}"""))
    }

    @Test
    fun `an unknown type is still not trusted`() {
        assertIs<TheatreInbound.Malformed>(TheatreCodec.decode("""{"id":1,"type":"hello","value":"on"}"""))
    }

    @Test
    fun `a result without feature fills the feature its id asked for`() {
        val sent = TheatreReducer.reduce(TheatreState(connected = true), TheatreEvent.Sent(TheatreOutbound.GetRequest(9, "audio.nightmode"), 0, 3_000))
        val answered = TheatreReducer.reduce(sent, TheatreEvent.Received(TheatreCodec.decode("""{"id":"9","type":"result","value":"off"}""")))
        assertEquals("off", answered.confirmed["audio.nightmode"])
    }

    @Test
    fun `a get that times out is silent until the bar speaks of it`() {
        var state = TheatreReducer.reduce(TheatreState(connected = true), TheatreEvent.Sent(TheatreOutbound.GetRequest(3, "audio.aav"), 0, 3_000))
        state = TheatreReducer.reduce(state, TheatreEvent.Tick(3_000))
        assertEquals(setOf("audio.aav"), state.silent)
        assertTrue(TheatreFeature.AUTO_VOLUME in state.missing())
        state = TheatreReducer.reduce(state, TheatreEvent.Received(TheatreInbound.Notify("audio.aav", "on")))
        assertTrue(state.silent.isEmpty())
        assertFalse(TheatreFeature.AUTO_VOLUME in state.missing())
    }

    // endregion

    // region client

    @Test
    fun `answers with no newline reach the state`() = runTest {
        val connection = FakeConnection()
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        connection.answer = { id, feature -> """{"feature":"$feature","id":$id,"type":"result","value":"on"}""" }
        connection.delimiter = ""
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        assertEquals("on", client.state.value.value(TheatreFeature.NIGHT))
        assertEquals(TheatreFeature.everyday.size, connection.sent.size)
        client.disconnect()
    }

    @Test
    fun `refresh never has more than three gets waiting and re-asks the silent ones once`() = runTest {
        val connection = FakeConnection()
        val silent = setOf(TheatreFeature.IMAX.key, TheatreFeature.DRC.key)
        connection.answer = { id, feature -> if (feature in silent) null else """{"id":$id,"type":"result","feature":"$feature","value":"on"}""" }
        connection.answerAfterMillis = 200
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        assertTrue(connection.maxWaiting <= 3, "at most three in flight, saw ${connection.maxWaiting}")
        val asked = connection.sentFeatures()
        assertEquals(TheatreFeature.everyday.size + silent.size, asked.size)
        silent.forEach { key -> assertEquals(2, asked.count { it == key }) }
        assertTrue((asked.toSet() intersect TheatreFeature.NEVER_ASKED).isEmpty())
        assertEquals(silent, client.state.value.silent)
        assertEquals(TheatreFeature.everyday.size - silent.size, client.state.value.confirmed.size)
        client.disconnect()
    }

    @Test
    fun `refresh missing asks only what was neither answered nor refused`() = runTest {
        val connection = FakeConnection()
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        connection.sent.clear()
        connection.answer = { id, feature ->
            if (feature == TheatreFeature.IMAX.key) """{"id":$id,"type":"result","feature":"$feature","value":"ERR"}""" else """{"id":$id,"type":"result","feature":"$feature","value":"off"}"""
        }
        val job = launch { client.refreshMissing() }
        advanceTimeBy(600_000)
        job.join()
        connection.sent.clear()
        launch { client.refreshMissing() }.join()
        assertTrue(connection.sent.isEmpty(), "everything answered or refused: nothing left to ask")
        assertTrue(TheatreFeature.IMAX.key in client.state.value.refused)
        client.disconnect()
    }

    @Test
    fun `the wire log keeps raw reads and requests, scrubbed`() = runTest {
        val connection = FakeConnection()
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10")
        runCurrent()
        connection.pushRaw("""{"type":"notify","feature":"network.ipaddress","value":"192.168.1.30"}{"type":"notify","feature":"system.serialnumber","value":"S01234567"}""" + "\r\n")
        runCurrent()
        val lines = client.wire.lines()
        assertTrue(lines.any { it.contains(" > ") && it.contains("\"type\":\"get\"") && it.endsWith("\\n") })
        val read = lines.last { it.contains(" < ") }
        assertTrue(read.endsWith("\\r\\n"), read)
        assertFalse(read.contains("192.168"), read)
        assertFalse(read.contains("S01234567"), read)
        client.disconnect()
    }

    @Test
    fun `a set the bar leaves unanswered is asked again, and its story stays pinned in the wire log`() = runTest {
        val connection = FakeConnection()
        val spatial = TheatreFeature.SPATIAL_360
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        connection.answer = { id, feature -> """{"id":$id,"type":"result","feature":"$feature","value":"off"}""" }
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        assertEquals("off", client.state.value.value(spatial))

        // The bar says nothing to the set, then reports Sound Mapping on when asked again.
        connection.answer = { id, feature -> """{"id":$id,"type":"result","feature":"$feature","value":"on"}""" }
        connection.sent.clear()
        launch { client.setToggle(spatial, true) }
        advanceTimeBy(5_000)
        runCurrent()
        assertEquals(listOf("audio.360ssm", "audio.360ssm"), connection.sentFeatures(), "the set, then one get")
        assertEquals("on", client.state.value.value(spatial))
        assertTrue(client.state.value.refusedValues(spatial).isEmpty())

        // A hundred more exchanges roll the ring, never the pinned story.
        repeat(100) { client.wire.note("filler $it") }
        val story = client.wire.lines().single { it.startsWith("last set audio.360ssm:") }
        assertTrue("set \"on\"" in story && "no answer within 3000ms" in story, story)
        client.disconnect()
    }

    @Test
    fun `the pinned story records the bar's own reply to a set`() {
        val log = TheatreWireLog(clock = { 0 })
        log.pin("audio.360ssm", "#4 set \"on\"", fresh = true)
        log.pin("audio.360ssm", "#4 result \"NAK\" after 120ms")
        log.pin("audio.360ssm", "#9 set \"off\"", fresh = true)
        assertEquals(listOf("last set audio.360ssm: #9 set \"off\""), log.lines())
    }

    @Test
    fun `the wire log keeps only the last entries`() {
        val log = TheatreWireLog(capacity = 3, clock = { 0 })
        repeat(5) { log.sent("line $it") }
        assertEquals(listOf("+0ms > line 2", "+0ms > line 3", "+0ms > line 4"), log.lines())
    }

    @Test
    fun `detail readouts are asked only when technical details opens, never on connect or in the re-ask`() = runTest {
        val connection = FakeConnection()
        connection.answer = { id, feature ->
            when (feature) {
                TheatreFeature.TV_AV_SYNC.key -> """{"id":$id,"type":"result","feature":"$feature","value":"ERR"}"""
                TheatreFeature.NETWORK_DHCP.key -> null
                else -> """{"id":$id,"type":"result","feature":"$feature","value":"on"}"""
            }
        }
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        val details = TheatreFeature.details.map { it.key }.toSet()
        assertTrue((connection.sentFeatures().toSet() intersect details).isEmpty(), "connect asked a detail")

        connection.sent.clear()
        client.refreshMissing()
        assertTrue((connection.sentFeatures().toSet() intersect details).isEmpty(), "the re-ask asked a detail")

        connection.sent.clear()
        client.refreshDetails()
        assertEquals(details, connection.sentFeatures().toSet())
        assertTrue(connection.sent.all { "\"type\":\"get\"" in it })
        assertEquals("on", client.state.value.value(TheatreFeature.TEMPERATURE))
        assertTrue(TheatreFeature.TV_AV_SYNC.key in client.state.value.refused)

        // A refused readout is not asked again; a silent one is.
        connection.sent.clear()
        client.refreshDetails()
        val again = connection.sentFeatures()
        assertFalse(TheatreFeature.TV_AV_SYNC.key in again)
        assertTrue(TheatreFeature.NETWORK_DHCP.key in again)
        client.disconnect()
    }

    @Test
    fun `detail readouts are read-only and never set`() = runTest {
        for (feature in TheatreFeature.details) {
            assertEquals(FeatureKind.ReadOnly, feature.kind, feature.name)
            assertFalse(feature.notifies, feature.name)
            assertFalse(feature.key in TheatreFeature.NEVER_ASKED, feature.name)
        }
        val connection = FakeConnection()
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10")
        advanceTimeBy(600_000)
        runCurrent()
        connection.sent.clear()
        for (feature in TheatreFeature.details) client.set(feature, "off")
        runCurrent()
        assertTrue(connection.sent.isEmpty(), connection.sent.toString())
        client.disconnect()
    }

    @Test
    fun `the wire log blanks the bar's own name`() {
        val line = TheatreWireLog.scrub("""{"id":7,"type":"result","feature":"system.devicename","value":"Salon de Camille"}""")
        assertFalse("Camille" in line, line)
        assertTrue("system.devicename" in line, line)
    }

    @Test
    fun `verifyFirst refreshes volume before marking connected`() = runTest {
        val first = FakeConnection()
        first.answer = { id, feature ->
            val value = if (feature == TheatreFeature.VOLUME.key) "20" else "on"
            """{"id":$id,"type":"result","feature":"$feature","value":"$value"}"""
        }
        val second = FakeConnection()
        second.answer = { id, feature ->
            val value = if (feature == TheatreFeature.VOLUME.key) "35" else "on"
            """{"id":$id,"type":"result","feature":"$feature","value":"$value"}"""
        }
        val queue = ArrayDeque(listOf(first, second))
        val connector = object : TcpConnector {
            override suspend fun connect(host: String, port: Int): Connection = queue.removeFirst()
        }
        val client = TheatreClient(connector, backgroundScope, clock = { testScheduler.currentTime })
        client.connect("192.0.2.10", verifyFirst = true, verifyTimeoutMillis = 2_500)
        assertEquals("20", client.state.value.confirmed[TheatreFeature.VOLUME.key])
        client.disconnect()
        // Volume changed on Sony's remote while disconnected: reconnect reads fresh volume before connected=true.
        client.connect("192.0.2.10", verifyFirst = true, verifyTimeoutMillis = 2_500)
        assertTrue(client.state.value.connected)
        assertEquals("35", client.state.value.confirmed[TheatreFeature.VOLUME.key])
        client.disconnect()
    }

    @Test
    fun `verifyFirst fails with BarSilentException and stays disconnected when TCP opens but bar stays silent`() = runTest {
        val connection = FakeConnection()
        connection.answer = { _, _ -> null }
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        var silent = false
        try {
            client.connect("192.0.2.10", verifyFirst = true, verifyTimeoutMillis = 2_500)
        } catch (_: BarSilentException) {
            silent = true
        }
        assertTrue(silent, "expected BarSilentException on a deaf bar")
        assertFalse(client.state.value.connected)
    }

    @Test
    fun `verifyFirst throws EOFException and never cancels caller when bar closes before answering`() = runTest {
        val connection = FakeConnection()
        connection.closeOnSend = true
        val client = TheatreClient(FakeConnector(connection), backgroundScope, clock = { testScheduler.currentTime })
        var eof = false
        try {
            client.connect("192.0.2.10", verifyFirst = true, verifyTimeoutMillis = 2_500)
        } catch (_: java.io.EOFException) {
            eof = true
        }
        assertTrue(eof, "expected EOFException when bar closes socket before answering")
        assertFalse(client.state.value.connected)
    }

    // endregion

    private class FakeConnector(private val connection: FakeConnection) : TcpConnector {
        override suspend fun connect(host: String, port: Int): Connection = connection
    }

    /** A bar that answers each get through [answer] (null: silence), after [answerAfterMillis]. */
    private inner class FakeConnection : Connection {
        private val inbound = Channel<ByteArray>(Channel.UNLIMITED)
        val sent = mutableListOf<String>()
        var answer: (Int, String) -> String? = { _, _ -> null }
        var delimiter = "\n"
        var answerAfterMillis = 0L
        var closeOnSend = false
        var waiting = 0
        var maxWaiting = 0

        override val incoming: Flow<ByteArray> = inbound.receiveAsFlow()

        override suspend fun send(bytes: ByteArray) {
            val line = bytes.decodeToString().trim()
            sent += line
            if (closeOnSend) {
                inbound.close()
                return
            }
            val obj = Json.parseToJsonElement(line).jsonObject
            if (obj["type"]!!.jsonPrimitive.content != "get") return
            val reply = answer(obj["id"]!!.jsonPrimitive.content.toInt(), obj["feature"]!!.jsonPrimitive.content) ?: run {
                waiting++
                maxWaiting = maxOf(maxWaiting, waiting)
                kotlinx.coroutines.delay(1_500)
                waiting--
                return
            }
            waiting++
            maxWaiting = maxOf(maxWaiting, waiting)
            if (answerAfterMillis > 0) kotlinx.coroutines.delay(answerAfterMillis)
            waiting--
            inbound.trySend((reply + delimiter).encodeToByteArray())
        }

        override fun close() {
            inbound.close()
        }

        fun pushRaw(text: String) {
            inbound.trySend(text.encodeToByteArray())
        }

        fun sentFeatures(): List<String> = sent.map { Json.parseToJsonElement(it).jsonObject["feature"]!!.jsonPrimitive.content }
    }
}
