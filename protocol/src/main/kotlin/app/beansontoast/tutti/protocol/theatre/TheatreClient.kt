package app.beansontoast.tutti.protocol.theatre

import app.beansontoast.tutti.protocol.net.Connection
import app.beansontoast.tutti.protocol.net.TcpConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import java.io.EOFException
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/**
 * One persistent socket to the bar. No authentication exists on this port, and the bar
 * only answers when "External control" is enabled in BRAVIA Connect.
 *
 * Reconnection policy belongs to the caller (`:app`), which knows about network changes.
 */
class TheatreClient(
    private val connector: TcpConnector,
    private val scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
    private val timeoutMillis: Long = 3_000,
    /** How refreshes pace their `get`s: at most [inFlight] unanswered at once, each given [answerMillis]. */
    private val pacing: RefreshPacing = RefreshPacing(),
    /** Raw exchanges on the socket, for the diagnostic report. */
    val wire: TheatreWireLog = TheatreWireLog(clock = clock),
) {
    private val mutableState = MutableStateFlow(TheatreState())
    val state: StateFlow<TheatreState> = mutableState.asStateFlow()

    private val ids = AtomicInteger(0)
    private val probes = ConcurrentHashMap<Int, CompletableDeferred<TheatreInbound.Result>>()

    @Volatile private var connection: Connection? = null
    private var readJob: Job? = null
    private var tickJob: Job? = null
    private var refreshJob: Job? = null
    private val refreshing = Mutex()

    suspend fun connect(
        host: String,
        verifyFirst: Boolean = false,
        verifyTimeoutMillis: Long = VERIFY_TIMEOUT_MS,
    ) {
        disconnect()
        val conn = connector.connect(host, TheatreFeature.PORT)
        connection = conn
        wire.note("connected")
        readJob = scope.launch {
            val splitter = JsonStreamSplitter()
            try {
                conn.incoming.collect { chunk ->
                    wire.received(chunk)
                    splitter.feed(chunk).forEach(::onLine)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Socket error: handled as a disconnect below.
                wire.note("read failed: ${e.javaClass.simpleName}")
            } finally {
                // EOF or a read timeout leaves our end open: close it, or the bar keeps a dead client.
                conn.close()
                if (connection === conn) {
                    connection = null
                    probes.values.forEach { it.cancel() }
                    probes.clear()
                    dispatch(TheatreEvent.Connected(false))
                }
            }
        }
        tickJob = scope.launch {
            while (isActive) {
                delay(TICK_MILLIS)
                val before = state.value.overdue.keys
                dispatch(TheatreEvent.Tick(clock()))
                // A set the bar left unanswered: say so in the wire log, then ask the bar what it
                // holds now, so the tile shows the truth rather than our rollback.
                val gaveUp = state.value.overdue.filterKeys { it !in before }
                for ((id, request) in gaveUp) {
                    if (sets.containsKey(id)) wire.pin(request.feature, "#$id no answer within ${timeoutMillis}ms, asked again")
                }
                val now = clock()
                sets.entries.removeIf { now - it.value.at > timeoutMillis + TheatreReducer.LATE_SET_MILLIS }
                for (key in gaveUp.values.map { it.feature }.distinct()) {
                    TheatreFeature.fromKey(key)?.let { launch { get(it) } }
                }
            }
        }
        if (verifyFirst) {
            val beforeHeard = heard
            val answer = ask(TheatreFeature.VOLUME, verifyTimeoutMillis, waitForConnectedFlag = false)
            if (connection !== conn) {
                wire.note("closed before answering")
                disconnect()
                throw EOFException("bar closed port ${TheatreFeature.PORT} before answering")
            }
            if (answer == null && heard == beforeHeard) {
                wire.note("silent after ${verifyTimeoutMillis}ms, closing")
                disconnect()
                throw BarSilentException()
            }
            if (answer == null) {
                ask(TheatreFeature.VOLUME, verifyTimeoutMillis, waitForConnectedFlag = false)
            }
        }
        dispatch(TheatreEvent.Connected(true))
        // Paced, so it takes seconds: the caller learns it is connected before it ends.
        refreshJob = scope.launch { refreshAll() }
    }

    fun disconnect() {
        val conn = connection
        connection = null
        readJob?.cancel()
        tickJob?.cancel()
        refreshJob?.cancel()
        conn?.close()
        probes.values.forEach { it.cancel() }
        probes.clear()
        if (conn != null) dispatch(TheatreEvent.Connected(false))
    }

    /** Optimistic: the state changes before the request is written. */
    suspend fun set(feature: TheatreFeature, value: String) {
        if (feature.kind is FeatureKind.ReadOnly) return
        val request = TheatreOutbound.SetRequest(nextId(), feature.key, value, numeric = feature.kind is FeatureKind.Level)
        send(request)
    }

    suspend fun setToggle(feature: TheatreFeature, on: Boolean) {
        val value = feature.toggleValue(on) ?: return
        set(feature, value)
    }

    suspend fun setLevel(feature: TheatreFeature, level: Int) {
        val kind = feature.kind as? FeatureKind.Level ?: return
        set(feature, level.coerceIn(kind.min, kind.max).toString())
    }

    suspend fun get(feature: TheatreFeature) {
        send(TheatreOutbound.GetRequest(nextId(), feature.key))
    }

    /**
     * Puts the bar in Bluetooth pairing mode: [BluetoothPairing.steps], each sent optimistically.
     * Unverified on the Bar 9; the caller offers it only once the bar has reported `bluetooth.mode`.
     */
    suspend fun startBluetoothPairing() {
        for (step in BluetoothPairing.steps(state.value.value(TheatreFeature.INPUT))) {
            send(TheatreOutbound.SetRequest(nextId(), step.feature.key, step.value, numeric = false))
            if (step.pauseAfterMillis > 0) delay(step.pauseAfterMillis)
        }
    }

    /**
     * Asks for every known feature, paced; answers fill [TheatreState.confirmed]. Features
     * still silent after the pass are asked once more, one at a time, after a pause.
     */
    suspend fun refreshAll() = refresh(TheatreFeature.everyday)

    /** Asks again for what the bar has neither reported nor refused. */
    suspend fun refreshMissing() = refresh(state.value.missing())

    /**
     * The Technical details readouts ([TheatreFeature.details]) bar those the bar refused: at
     * most nine paced `get`s each time that screen opens, so the temperature is fresh. Never on
     * connect or in the periodic re-ask (see [TheatreFeature.detail]). Queues behind a refresh
     * already running, like every refresh.
     */
    suspend fun refreshDetails() = refresh(TheatreFeature.details.filter { it.key !in state.value.refused })

    /**
     * Never a burst: the reference client for this port sends one request and waits for its
     * answer before the next. At most [RefreshPacing.inFlight] wait at once, with a small gap
     * between writes. Overlapping refreshes queue rather than double the traffic.
     * Returns the features that never answered.
     */
    suspend fun refresh(features: List<TheatreFeature>): List<TheatreFeature> = refreshing.withLock {
        val silent = pass(features)
        if (silent.isEmpty() || connection == null) return@withLock silent
        delay(pacing.retryAfterMillis)
        val gate = Semaphore(1)
        pass(silent, gate)
    }

    private suspend fun pass(features: List<TheatreFeature>, gate: Semaphore = Semaphore(pacing.inFlight)): List<TheatreFeature> {
        val unanswered = Collections.synchronizedList(mutableListOf<TheatreFeature>())
        coroutineScope {
            for (feature in features) {
                if (connection == null) break
                gate.acquire()
                launch {
                    try {
                        if (ask(feature, pacing.answerMillis) == null) unanswered += feature
                    } finally {
                        gate.release()
                    }
                }
                delay(pacing.gapMillis)
            }
        }
        return features.filter { it in unanswered }
    }

    /** One `get`, awaited: the result, or null on silence or a peer-side close. */
    private suspend fun ask(
        feature: TheatreFeature,
        timeoutMillis: Long,
        waitForConnectedFlag: Boolean = true,
    ): TheatreInbound.Result? {
        val request = TheatreOutbound.GetRequest(nextId(), feature.key)
        val answer = CompletableDeferred<TheatreInbound.Result>()
        probes[request.id] = answer
        return try {
            send(request, waitForConnectedFlag = waitForConnectedFlag, waitMillis = if (waitForConnectedFlag) pacing.answerMillis else timeoutMillis)
            when {
                answer.isCancelled -> null
                answer.isCompleted -> answer.await()
                !waitForConnectedFlag -> null
                else -> withTimeoutOrNull(timeoutMillis) { answer.await() }
            }
        } catch (e: CancellationException) {
            // Only swallow a peer-side cancel of [answer]; always propagate caller cancellation.
            if (currentCoroutineContext().isActive) null else throw e
        } finally {
            probes.remove(request.id)
        }
    }

    /** Capability probe: true if the bar answers a `get` for [feature] with a value. */
    suspend fun probe(feature: TheatreFeature, timeoutMillis: Long = 1_500): Boolean {
        val result = ask(feature, timeoutMillis)
        return result != null && result.value != null && !result.isAck && !result.isRefusal
    }

    /**
     * One request on the wire at a time: the Bar 9 drops a request sent before it has answered
     * the last (Erwann's wire log, 2026-10-24: of three `get`s in a row only the first answered,
     * and a 360 Spatial `set` "didn't take"). The reference client holds a lock the same way.
     */
    private val oneAtATime = Mutex()

    private suspend fun send(
        request: TheatreOutbound,
        waitForConnectedFlag: Boolean = true,
        waitMillis: Long = pacing.answerMillis,
    ) = oneAtATime.withLock {
        val conn = connection ?: return@withLock
        dispatch(TheatreEvent.Sent(request, clock(), timeoutMillis))
        if (request is TheatreOutbound.SetRequest) {
            val sent = SetSent(request.feature, request.value, clock())
            sets[request.id] = sent
            lastSet[request.feature] = sent
            wire.pin(request.feature, "#${request.id} set \"${request.value}\"", fresh = true)
        }
        val text = TheatreCodec.encode(request)
        wire.sent(text)
        try {
            conn.send(text.encodeToByteArray())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            wire.note("write failed: ${e.javaClass.simpleName}")
            dispatch(TheatreEvent.SendFailed(request.id, e.message ?: "send failed"))
            return@withLock
        }
        // Hold the line until this one is answered (or given up on), then let the next go.
        withTimeoutOrNull(waitMillis) {
            state.first { request.id !in it.outstanding || (waitForConnectedFlag && !it.connected) || connection !== conn }
        }
    }

    /** `set`s awaiting their story in the wire log's pinned lines: id → what was asked, and when. */
    private data class SetSent(val feature: String, val value: String, val at: Long)

    private val sets = ConcurrentHashMap<Int, SetSent>()

    /** The last `set` per feature and when it went, so a notify that follows can join its story. */
    private val lastSet = ConcurrentHashMap<String, SetSent>()

    /**
     * Pins what the bar answered to a `set` in [wire] ([TheatreWireLog.pin]), per feature, so the
     * diagnostic report keeps it after the 50-line ring has rolled past (Erwann's 360 Spatial
     * "didn't take", 2026-10-25: the reply that decides it is otherwise gone within minutes).
     */
    private fun pinSetStory(message: TheatreInbound) {
        val now = clock()
        when (message) {
            is TheatreInbound.Result -> {
                val sent = message.id?.let { sets.remove(it) } ?: return
                val what = message.value?.let { "\"$it\"" } ?: "no value"
                val about = message.feature?.let { " for $it" }.orEmpty()
                wire.pin(sent.feature, "#${message.id} result $what$about after ${now - sent.at}ms")
            }
            is TheatreInbound.Notify -> {
                val sent = lastSet[message.feature] ?: return
                if (now - sent.at > TheatreReducer.LATE_SET_MILLIS) return
                wire.pin(message.feature, "notify \"${message.value}\" after ${now - sent.at}ms")
            }
            is TheatreInbound.Malformed -> Unit
        }
    }

    private val linesHeard = AtomicInteger(0)

    /** Lines received since this client was made: a poll that moves it was answered. */
    val heard: Int get() = linesHeard.get()

    private fun onLine(line: String) {
        linesHeard.incrementAndGet()
        val message = TheatreCodec.decode(line)
        if (message is TheatreInbound.Result) {
            val waiting = message.id?.let { probes[it] }
            if (waiting != null) {
                waiting.complete(message)
            } else if (message.id == null && message.feature != null) {
                // No id, but it names its feature: it answers the oldest get still waiting on it.
                state.value.outstanding.entries
                    .filter { !it.value.isSet && it.value.feature == message.feature }
                    .minByOrNull { it.key }
                    ?.let { probes[it.key]?.complete(message) }
            }
        }
        if (message is TheatreInbound.Malformed) wire.note("undecoded (${message.reason})")
        pinSetStory(message)
        dispatch(TheatreEvent.Received(message))
    }

    private fun dispatch(event: TheatreEvent) {
        mutableState.update { TheatreReducer.reduce(it, event) }
    }

    private fun nextId(): Int = ids.updateAndGet { if (it >= MAX_ID) 1 else it + 1 }

    companion object {
        private const val TICK_MILLIS = 250L
        private const val MAX_ID = 9_999
        private const val VERIFY_TIMEOUT_MS = 2_500L
    }
}

/** TCP 33336 accepted the connection, but the soundbar sent no reply within the handshake timeout. */
class BarSilentException(
    message: String = "connected to port ${TheatreFeature.PORT}, but the bar sent no answer",
) : java.io.IOException(message)

/**
 * Refresh pacing. Defaults: one `get` in flight (the bar drops overlapping requests), 60 ms between writes, 1.5 s for an answer,
 * and one slower second pass for the silent ones after 1.5 s.
 */
data class RefreshPacing(
    val inFlight: Int = 1,
    val gapMillis: Long = 60,
    val answerMillis: Long = 1_500,
    val retryAfterMillis: Long = 1_500,
)
