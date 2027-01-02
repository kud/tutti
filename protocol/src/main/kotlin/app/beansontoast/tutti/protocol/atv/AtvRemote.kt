package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage
import app.beansontoast.tutti.protocol.net.CertificatePin
import app.beansontoast.tutti.protocol.net.ClientIdentity
import app.beansontoast.tutti.protocol.net.TlsConnection
import app.beansontoast.tutti.protocol.net.TlsConnector
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import okio.ByteString.Companion.toByteString
import java.io.IOException

/**
 * The remote channel, TLS on port 6466, pinned to the certificate recorded at pairing.
 * The TV pings about every 5 s; the app should treat ~10 s of silence as a dead link
 * (socket read timeout in its [TlsConnector]) and reconnect.
 *
 * A read timeout cannot see a phone that slept: it runs on the clock that stops in deep sleep,
 * so a socket the TV closed meanwhile still reads as ready on waking, and a key written into it
 * reported success and went nowhere (Erwann, 2026-11-06: « la connexion se fait pas pendant
 * quelques secondes »). [clock] counts sleep (the app passes `SystemClock.elapsedRealtime`):
 * a session that has heard nothing for [STALE_MS] is dropped before a key goes into it
 * ([send]), and when the app comes back ([dropIfStale]).
 *
 * A TLS failure right after connecting usually means the TV forgot the pairing:
 * surface "Associer à nouveau" rather than retrying forever.
 */
class AtvRemote(
    private val connector: TlsConnector,
    private val scope: CoroutineScope,
    deviceInfo: ClientDeviceInfo = ClientDeviceInfo(),
    /** Milliseconds on a clock that keeps counting while the phone sleeps. */
    private val clock: () -> Long = { System.nanoTime() / 1_000_000 },
    /** Called once whenever the TV's [ImeStyle] is learnt from a live edit echo. */
    private val onImeStyleLearnt: (ImeStyle) -> Unit = {},
) {
    private val session = RemoteSession(deviceInfo)
    private val mutableState = MutableStateFlow(RemoteState())
    val state: StateFlow<RemoteState> = mutableState.asStateFlow()

    /** Seeds the persisted [ImeStyle] for the configured TV so we never repeat an insert/replace trial on every launch. */
    fun seedImeStyle(style: ImeStyle) {
        mutableState.update { it.copy(imeStyle = style) }
    }

    private val writeLock = Mutex()

    private val voiceLock = Mutex()
    private val mutableVoice = MutableStateFlow<VoiceState>(VoiceState.Idle)

    /** The TV voice session (hold-to-talk). Audio never appears in it beyond byte counts. */
    val voice: StateFlow<VoiceState> = mutableVoice.asStateFlow()

    private val mutableVoiceEvents = MutableSharedFlow<VoiceEvent>(extraBufferCapacity = 8)
    val voiceEvents: SharedFlow<VoiceEvent> = mutableVoiceEvents.asSharedFlow()

    private var voiceTimer: Job? = null

    private val mutableConnected = MutableStateFlow(false)

    /** True while a TLS transport is open and its read loop is running. */
    val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()

    @Volatile private var connection: TlsConnection? = null

    /** The certificate the TV presented on the open session, for diagnostics; null when closed. */
    val peerCertificate: java.security.cert.X509Certificate? get() = connection?.peerCertificate
    private var readJob: Job? = null

    /**
     * Why the current session's read ended, when it ended in an error; null while it is open,
     * after a clean EOF, and from the next [connect] or [disconnect]. TLS 1.3 sends a refused
     * client certificate after the handshake, so it surfaces here, on the first read, and never
     * from [connect]: the caller reads it to tell a forgotten pairing from a quiet TV.
     */
    @Volatile var failure: Throwable? = null
        private set

    /** When the current session last heard from the TV, on [clock]. */
    @Volatile private var heardAt = 0L

    suspend fun connect(host: String, identity: ClientIdentity, serverPin: CertificatePin) {
        disconnect()
        val conn = connector.connect(host, PORT, identity, serverPin)
        heardAt = clock()
        connection = conn
        mutableConnected.value = true
        readJob = scope.launch {
            val decoder = FrameDecoder()
            try {
                conn.incoming.collect { chunk ->
                    heardAt = clock()
                    for (frame in decoder.feed(chunk)) {
                        val message = try {
                            RemoteMessage.ADAPTER.decode(frame)
                        } catch (e: IOException) {
                            continue
                        }
                        // The TV changing field (or app): what was being held goes first, to the field it
                        // was typed for. The reducer is pure, so a dry run tells; the same field announced
                        // again (a show request after the keyboard's start or an edit) changes nothing and
                        // flushes nothing.
                        val holding = synchronized(typing) { debounce.holding }
                        if (holding && (message.remote_ime_show_request != null || message.remote_ime_key_inject != null)) {
                            val before = mutableState.value
                            val after = session.reduce(before, message, now(), holding = true).state
                            if (after.imeShows != before.imeShows || after.currentApp != before.currentApp || (before.ime != null && after.ime == null)) flushTyping()
                        }
                        val stillHolding = synchronized(typing) { debounce.holding }
                        var replies: List<RemoteMessage> = emptyList()
                        var learntStyle: ImeStyle? = null
                        mutableState.update { current ->
                            val step = session.reduce(current, message, now(), holding = stillHolding)
                            replies = step.replies
                            learntStyle = if (current.imeStyle == ImeStyle.UNKNOWN && step.state.imeStyle != ImeStyle.UNKNOWN) step.state.imeStyle else null
                            step.state
                        }
                        learntStyle?.let(onImeStyleLearnt)
                        imeWire.received(message, mutableState.value, now())
                        val (keyReplies, immediateReplies) = replies.partition { it.remote_key_inject != null }
                        immediateReplies.forEach { write(conn, it) }
                        if (keyReplies.isNotEmpty()) {
                            synchronized(typing) { typing.addAll(keyReplies) }
                            scope.launch { drainTyping() }
                        }
                        if (keyReplies.isNotEmpty() || RemoteSession.settleAtMs(mutableState.value) != null) {
                            watchAnswer()
                        }
                        message.remote_voice_begin?.let { begin ->
                            voiceStep { VoiceSession.begin(it, begin.session_id, now()) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (connection === conn) failure = e
                mutableState.update { it.copy(error = e.message ?: "connection lost") }
            } finally {
                // EOF or a read timeout leaves our end open: close it, or the TV keeps a dead session.
                conn.close()
                if (connection === conn) {
                    connection = null
                    mutableConnected.value = false
                    mutableState.update { it.copy(ready = false) }
                    mutableVoice.update { VoiceSession.disconnected(it, now()) }
                }
            }
        }
    }

    /**
     * True when a session is open but the TV, which pings every few seconds, has said nothing for
     * [STALE_MS]: after a sleep it has almost certainly closed its end.
     */
    fun isStale(): Boolean = connection != null && clock() - heardAt >= STALE_MS

    /** Drops a stale session ([isStale]) so the caller's loop reconnects now. True when it did. */
    fun dropIfStale(): Boolean {
        if (!isStale()) return false
        disconnect()
        return true
    }

    fun disconnect() {
        val conn = connection
        connection = null
        mutableConnected.value = false
        failure = null
        readJob?.cancel()
        debounceJob?.cancel()
        debounceJob = null
        answerWatch?.cancel()
        answerWatch = null
        answerWatchDeadline = Long.MAX_VALUE
        synchronized(typing) {
            named.clear()
            debounce.flush()
            typing.clear()
        }
        conn?.close()
        mutableState.update { it.disconnected() }
        mutableVoice.update { VoiceSession.disconnected(it, now()) }
    }

    /**
     * Hold-to-talk pressed: sends the search key; the TV answers with a session. Start the mic
     * at once and feed [voiceAudio]: audio captured before the TV answers is held, not lost.
     */
    suspend fun startVoice() {
        val ready = connection != null && mutableState.value.ready
        voiceStep { VoiceSession.start(it, now(), ready, mutableState.value.tvFeatures) }
        voiceTimer?.cancel()
        voiceTimer = scope.launch {
            while (true) {
                delay(VOICE_TICK_MS)
                val state = voiceStep { VoiceSession.tick(it, now()) }
                if (state !is VoiceState.Opening && state !is VoiceState.Listening) break
            }
        }
    }

    /** 16-bit LE PCM, 8 kHz mono. */
    suspend fun voiceAudio(pcm: ByteArray) {
        voiceStep { VoiceSession.audio(it, pcm.toByteString(), now()) }
    }

    suspend fun finishVoice() {
        voiceStep { VoiceSession.finish(it) }
    }

    suspend fun cancelVoice() {
        voiceStep { VoiceSession.cancel(it) }
    }

    /** Clears a failure once it has been shown. */
    fun clearVoiceFailure() {
        mutableVoice.update { if (it is VoiceState.Failed) VoiceState.Idle else it }
    }

    private suspend fun voiceStep(transition: (VoiceState) -> VoiceStep): VoiceState = voiceLock.withLock {
        val step = transition(mutableVoice.value)
        mutableVoice.value = step.state
        val conn = connection
        if (conn != null) {
            for (message in step.out) {
                try {
                    write(conn, message)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    mutableVoice.value = VoiceSession.disconnected(step.state, now())
                    break
                }
            }
        }
        step.event?.let { mutableVoiceEvents.tryEmit(it) }
        mutableVoice.value
    }

    private fun now(): Long = System.nanoTime() / 1_000_000

    /** Returns false when not connected or [keyCode] is not a v2 key. */
    suspend fun sendKey(keyCode: Int, direction: KeyDirection = KeyDirection.SHORT): Boolean {
        val message = RemoteMessages.key(keyCode, direction) ?: return false
        if (keyCode == V2Key.ENTER || keyCode == V2Key.NUMPAD_ENTER) beforeEnter()
        val ok = send(message)
        if (ok) mutableState.update { session.onKeySent(it, keyCode) }
        return ok
    }

    /**
     * A fixed long press, for the TV's own long-press menus: the key goes down, stays down for
     * [KeyHold.MIN_HOLD_MS] so the TV sees it held, then comes up. A held finger uses [holdKey]
     * and [releaseKey] instead, so the key stays down as long as the finger does.
     */
    suspend fun longPress(keyCode: Int): Boolean {
        if (!holdKey(keyCode)) return false
        delay(KeyHold.MIN_HOLD_MS)
        return releaseKey(keyCode)
    }

    /** The key goes down on the TV (START_LONG) and stays down until [releaseKey]. */
    suspend fun holdKey(keyCode: Int): Boolean = sendKey(keyCode, KeyDirection.START_LONG)

    /** The key held by [holdKey] comes up (END_LONG). */
    suspend fun releaseKey(keyCode: Int): Boolean = sendKey(keyCode, KeyDirection.END_LONG)

    /** The last typing frames both ways, for the diagnostic report. */
    val imeWire = ImeWireLog()

    private val typing = ArrayDeque<RemoteMessage>()
    private val typingLock = Mutex()

    private val debounce = TypeDebounce(TYPE_QUIET_MS)
    private var debounceJob: Job? = null

    /** Characters already named as untypable in the burst being held, so each is said once. */
    private val named = mutableSetOf<Char>()

    /**
     * The phone field's whole text, on every change. Held while typing goes on and sent as one
     * change [TYPE_QUIET_MS] after the last keystroke ([TypeDebounce]); an explicit Clear (`""`),
     * Enter, leaving the keyboard ([flushTyping]) and the TV changing field send it at once.
     * Returns the characters the TV can't be sent by key presses, named as they are typed (a dry
     * run on the current state).
     */
    fun type(text: String): List<Char> {
        val now = now()
        if (text.isEmpty()) {
            debounceJob?.cancel()
            debounceJob = null
            synchronized(typing) {
                named.clear()
                debounce.flush()
                // Drop any older queued typing frames so stale characters never land after Clear.
                typing.clear()
            }
            return typeNow("")
        }
        val dropped = synchronized(typing) {
            val immediate = debounce.typed(text, now)
            if (immediate != null) return typeNow(immediate)
            session.type(mutableState.value, text, now).dropped.filter { named.add(it) }
        }
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(TYPE_QUIET_MS)
            flushTyping()
        }
        return dropped
    }

    /** What the phone shows goes now, if typing was being held. */
    fun flushTyping() {
        val text = synchronized(typing) {
            named.clear()
            debounce.flush()
        } ?: return
        typeNow(text)
    }

    /**
     * Sends [text] now. Not suspending on purpose: the mirror and the queue take each change in
     * the order it was typed, on the caller's thread, and one drainer sends them in that order. A
     * coroutine per keystroke on a pool once let "ph" reach the mirror before "p" did.
     */
    private fun typeNow(text: String): List<Char> {
        var dropped = emptyList<Char>()
        synchronized(typing) {
            var messages = emptyList<RemoteMessage>()
            val now = now()
            mutableState.update { state -> session.type(state, text, now).also { messages = it.messages; dropped = it.dropped }.state }
            if (messages.isEmpty()) return dropped
            typing.addAll(messages)
        }
        scope.launch { drainTyping() }
        watchAnswer()
        return dropped
    }

    private suspend fun drainTyping() {
        typingLock.withLock {
            var lastKeyCode: Int? = null
            while (true) {
                val next = synchronized(typing) { typing.removeFirstOrNull() } ?: break
                val code = next.remote_key_inject?.key_code?.value
                val isDelete = code == V2Key.DEL || code == V2Key.FORWARD_DEL
                val prevWasNavOrDelete = lastKeyCode == V2Key.DEL || lastKeyCode == V2Key.FORWARD_DEL || lastKeyCode == V2Key.MOVE_END
                // Pace consecutive deletes so Android TV's InputDispatcher never drops them during
                // Clear or rapid editing; insert a settle barrier before a batch edit so key
                // events injected via InputDispatcher land before IME InputConnection commits text.
                if (isDelete && prevWasNavOrDelete) {
                    delay(RemoteSession.DEL_PACE_MS)
                } else if (next.remote_ime_batch_edit != null && lastKeyCode != null) {
                    delay(RemoteSession.KEY_TO_EDIT_SETTLE_MS)
                }
                send(next)
                lastKeyCode = code
            }
        }
    }

    /** Queues what [RemoteSession.settle] says an unanswered edit needs (its text as keys). */
    private fun settleTyping() {
        synchronized(typing) {
            var messages = emptyList<RemoteMessage>()
            val now = now()
            mutableState.update { state -> session.settle(state, now).also { messages = it.messages }.state }
            typing.addAll(messages)
        }
    }

    private var answerWatch: Job? = null
    @Volatile private var answerWatchDeadline: Long = Long.MAX_VALUE

    /**
     * Schedules [settleTyping] at the earliest deadline [RemoteSession.settleAtMs] requires
     * (clear verification, post-typing sync repair, counter switch, or key fallback). Cancels
     * and restarts if a shorter deadline arrives so Clear never waits behind a 5 s ACK sleep.
     */
    private fun watchAnswer() {
        val nextDeadline = RemoteSession.settleAtMs(mutableState.value) ?: return
        if (answerWatch?.isActive == true && nextDeadline >= answerWatchDeadline) return
        answerWatch?.cancel()
        answerWatchDeadline = nextDeadline
        answerWatch = scope.launch {
            try {
                while (true) {
                    val state = mutableState.value
                    val deadline = RemoteSession.settleAtMs(state) ?: break
                    answerWatchDeadline = deadline
                    val wait = deadline - now()
                    if (wait > 0) {
                        delay(wait)
                        continue
                    }
                    settleTyping()
                    drainTyping()
                    val after = mutableState.value
                    val nextAfter = RemoteSession.settleAtMs(after)
                    if (nextAfter == null || nextAfter <= deadline) break
                }
            } finally {
                answerWatchDeadline = Long.MAX_VALUE
            }
        }
    }

    /**
     * Before Enter: what was typed reaches the field first. An edit still unanswered gets the
     * rest of its wait ([RemoteSession.settleDelayMs]) to be, then settles; and Enter never
     * overtakes the typing queue, or it submitted the field before its last letters.
     */
    private suspend fun beforeEnter() {
        flushTyping()
        val state = mutableState.value
        val sentAt = state.imeSentAt
        val delayMs = RemoteSession.settleDelayMs(state)
        if (sentAt != null && delayMs != null) {
            val wait = sentAt + delayMs - now()
            if (wait > 0) withTimeoutOrNull(wait) { mutableState.first { it.imeSentAt == null } }
            settleTyping()
        }
        drainTyping()
    }

    suspend fun launch(link: String): Boolean {
        val ok = send(RemoteMessages.appLink(link))
        if (ok) dismissField()
        return ok
    }

    /** Clears a remembered TV text field when the user has navigated away from it on the remote. */
    fun dismissField() {
        mutableState.update { if (it.ime != null) it.copy(ime = null).fieldGone() else it }
    }


    private suspend fun send(message: RemoteMessage): Boolean {
        val conn = connection ?: return false
        if (!mutableState.value.ready) return false
        // A write into a socket the TV closed while the phone slept "succeeds": refuse it, so the
        // caller's blip handling shows it, and drop the session so it comes back at once.
        if (dropIfStale()) return false
        return try {
            write(conn, message)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // A broken pipe / reset proves the link is dead now: drop immediately so tvRemoteLoop
            // reconnects right away instead of sitting ONLINE until read timeout.
            if (connection === conn) disconnect()
            false
        }
    }

    private suspend fun write(conn: TlsConnection, message: RemoteMessage) {
        val bytes = Framing.frame(message.encode())
        writeLock.withLock { conn.send(bytes) }
        imeWire.sent(message, now())
    }

    companion object {
        const val PORT = 6466

        /**
         * Quiet after the last keystroke before the text goes to the TV (Erwann, 2026-12-18:
         * a real debounce, 500 ms). 0 sends every keystroke live.
         */
        const val TYPE_QUIET_MS = 500L

        /**
         * Silence that marks a session dead: sits just past the socket read timeout (25 s) so an
         * awake TV pausing pings under load is never self-killed on a key press, while a phone
         * waking from deep sleep drops its dead socket at once.
         */
        const val STALE_MS = 26_000L
        private const val VOICE_TICK_MS = 250L
    }
}
