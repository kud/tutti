package app.beansontoast.tutti.protocol.atv

import app.beansontoast.tutti.protocol.atv.proto.remote.RemoteMessage

data class TvVolume(val level: Int, val max: Int, val muted: Boolean)

/**
 * What survives a dropped link: nothing the TV reported live. Power and volume are the TV's
 * own word, so a reconnect must hear them again: a TV switched off with its own remote while
 * the link was down would otherwise still read as on, and Power would switch it "off".
 */
fun RemoteState.disconnected(): RemoteState =
    copy(
        ready = false, ime = null, imeEchoes = emptyList(), powered = null, volume = null, appHeard = false,
        imeCounterOwn = false, fieldCounterOwn = false,
        ownImeCounter = null, ownFieldCounter = null, echoImeCounter = null, echoFieldCounter = null,
    ).fieldGone()

/** Everything tied to one focused field, forgotten when it goes. [ImeStyle] and [RangeClearSupport] stay: they are the TV's. */
internal fun RemoteState.fieldGone(): RemoteState = copy(
    imeSession = false, imeFromInject = false, imeAnswered = false, imeEchoCounters = false, imeResentWith = null,
    imeProbing = false, echoImeCounter = null, echoFieldCounter = null, imeDeaf = false, imeTrial = null, imeSentAt = null,
    imeLastTypedAt = null, imeSentHistory = emptyList(),
    imeClearing = false, imeClearTryRange = false, imeClearAttempts = 0, imeClearExpectedLen = 0, imeClearDrainMs = 0L,
    imeSyncDrainMs = 0L, imeRepairAttempts = 0, imeBackCount = 0,
    tvText = "", tvSaid = "", tvCaretEnd = 0, caretOff = false, keyed = "", keyedAsked = "",
)

/**
 * How the TV applies a batch edit's value. Public sources disagree: androidtvremote2 and Home
 * Assistant send one whole value into an empty field (where both readings agree); sofa-remote
 * says it "inserts at the cursor, it never replaces"; Hubmote says typing replaces the field.
 * tutti learns it from the TV's first echo of an edit into a non-empty field.
 */
enum class ImeStyle { UNKNOWN, REPLACE, INSERT }

/**
 * Whether an inserting TV honours range deletion (`start = 0, end = len, value = ""`) in one frame.
 * Learnt on the first Clear: if the TV echoes empty it stays instant; otherwise we fall back to
 * `MOVE_END` + paced `DEL` with closed-loop reconciliation against [RemoteState.tvSaid].
 */
enum class RangeClearSupport { UNKNOWN, SUPPORTED, UNSUPPORTED }

/**
 * The edits that tell the styles apart: [sent], oldest first, went out as whole texts while the
 * TV held [before]. Nothing waits for the answer: a TV that replaces ends up holding the last
 * of them, one that inserts holds [before] followed by all of them, so either can be repaired.
 */
data class ImeTrial(val before: String, val sent: List<String>) {
    /** What an inserting TV reports after each edit lands, in order. */
    fun inserted(): List<String> = sent.runningFold(before) { held, text -> held + text }.drop(1)
}

/** The TV's focused text field, mirrored above the phone keyboard. */
data class ImeField(val text: String, val label: String, val selectionStart: Int, val selectionEnd: Int)

/**
 * What the last show request said about its field besides the text: `int5`, unknown, maybe the
 * field's input type (which would let us mask passwords), and its label. Kept for the developer
 * diagnostic only; never the field's value.
 */
data class ImeProbe(val int5: Int, val label: String)

data class RemoteState(
    val ready: Boolean = false,
    val powered: Boolean? = null,
    val volume: TvVolume? = null,
    /** Foreground app package, from `RemoteImeKeyInject.app_info.app_package`. */
    val currentApp: String? = null,
    /** The TV said [currentApp] on this connection; false while it is only remembered from an earlier one. */
    val appHeard: Boolean = false,
    /** Non-null while the TV reports a focused text field: the keyboard opens. */
    val ime: ImeField? = null,
    val imeCounter: Int = 0,
    val fieldCounter: Int = 0,
    /**
     * The counters came from the field itself (the key inject starting the TV's keyboard, the
     * show request): a batch edit's, maybe an echo of an older field's, no longer replace them.
     * androidtvremote2 does the same, taking a batch edit's only as a fallback.
     */
    val imeCounterOwn: Boolean = false,
    val fieldCounterOwn: Boolean = false,
    /** The counters the field gave, kept apart, and the latest batch edit's. */
    val ownImeCounter: Int? = null,
    val ownFieldCounter: Int? = null,
    val echoImeCounter: Int? = null,
    val echoFieldCounter: Int? = null,
    /**
     * This field takes its counters from the TV's latest batch edit (sofa-remote's reading):
     * learnt when the text, sent again with those after a stall, was answered.
     */
    val imeEchoCounters: Boolean = false,
    /** A stalled field's text went again with these counters; the next answer says they work. */
    val imeResentWith: Pair<Int, Int>? = null,
    /**
     * One per show request: a field the TV opened. Batch edits move [fieldCounter] too, so this
     * is what tells a new field from the same one being typed in.
     */
    val imeShows: Int = 0,
    /**
     * Bumped only when the TV itself originates a field text update (a new field opening, or a
     * TV-side change when the phone has nothing pending). Our own edits, flushes and echoes never
     * bump it, so the phone's text field never snaps back while typing.
     */
    val imeTvVersion: Int = 0,
    /** The open field came from a key inject; its show request, if one follows, is not a new field. */
    val imeFromInject: Boolean = false,
    /** The last field the TV opened, for the int5 probe; outlives the field. */
    val imeProbe: ImeProbe? = null,
    val error: String? = null,
    /** The TV's feature mask from its configure (`code1`): bit 3 is voice. Null until it arrives. */
    val tvFeatures: Int? = null,
    /**
     * The field's texts we typed, oldest first, that the TV has not echoed back yet. A batch
     * edit carrying one of them is our own echo (maybe a stale one): it never overwrites the
     * mirror, or a late "p" would wipe the "ph" typed since.
     */
    val imeEchoes: List<String> = emptyList(),
    /** The TV opened an input session (show request, its own batch edit, or a key inject with a field). */
    val imeSession: Boolean = false,
    val imeStyle: ImeStyle = ImeStyle.UNKNOWN,
    val imeRangeClear: RangeClearSupport = RangeClearSupport.UNKNOWN,
    /** True while an explicit Clear (`""`) is in flight and being verified against [tvSaid]. */
    val imeClearing: Boolean = false,
    /** True when the current Clear probed one-shot range deletion (`start = 0, end = len, value = ""`). */
    val imeClearTryRange: Boolean = false,
    /** Number of `MOVE_END` + `DEL` clear passes sent for the current Clear. */
    val imeClearAttempts: Int = 0,
    /** Length known when Clear began, used if a range-clear probe times out silently. */
    val imeClearExpectedLen: Int = 0,
    /** Estimated drain duration (ms) of the paced `DEL` burst before checking [tvSaid] for leftovers. */
    val imeClearDrainMs: Long = 0L,
    /** Estimated drain duration (ms) of the last typing `DEL` + edit burst before checking sync. */
    val imeSyncDrainMs: Long = 0L,
    /** Automatic reconciliation passes attempted after the TV settled with text differing from [ime]. */
    val imeRepairAttempts: Int = 0,
    /** Consecutive TV Back presses sent while [ime] is open with no typing or TV echo in between. */
    val imeBackCount: Int = 0,
    /** Edits out while [imeStyle] is learnt from the TV's answer; typing never waits for it. */
    val imeTrial: ImeTrial? = null,
    /** When the oldest edit the TV hasn't answered went out (ms, caller's clock). */
    val imeSentAt: Long? = null,
    /** When the phone last sent a typed edit on this field (ms, caller's clock). */
    val imeLastTypedAt: Long? = null,
    /**
     * Recent texts we sent on this field (kept even after their first echo pops [imeEchoes]), so a
     * late duplicate, backspace or autocorrect echo is recognised as ours rather than a TV edit.
     */
    val imeSentHistory: List<String> = emptyList(),
    /** The field has reported its text at least once: it is never switched to keys. */
    val imeAnswered: Boolean = false,
    /** This field never answered an edit: text goes as key presses. */
    val imeDeaf: Boolean = false,
    /**
     * Edits went out with the TV keyboard's input-session counter before the TV named a field
     * (it may never announce one): the first answer makes the field live, no answer in
     * [RemoteSession.ACK_UNKNOWN_MS] sends the text as key presses.
     */
    val imeProbing: Boolean = false,
    /** What the TV's field will hold once everything sent lands. */
    val tvText: String = "",
    /** The last text the TV itself reported for the field. */
    val tvSaid: String = "",
    /** The last caret end offset the TV reported for the field. */
    val tvCaretEnd: Int = 0,
    /** The TV's caret was not at the end of its text: an insert first sends MOVE_END. */
    val caretOff: Boolean = false,
    /** Key path: what the key presses put in the focused box, and the phone text they came from. */
    val keyed: String = "",
    val keyedAsked: String = "",
    /** How long the TV took to answer a field's first edit, last seen (ms): for the diagnostic. */
    val imeFirstEchoMs: Long? = null,
)

/** The phone field's text changed: what to send so the TV ends up holding the same. */
data class TypeStep(
    val state: RemoteState,
    val messages: List<RemoteMessage>,
    /** Characters typed as keys that have no key (accents, emoji): not sent, to be named. */
    val dropped: List<Char> = emptyList(),
)

data class RemoteStep(val state: RemoteState, val replies: List<RemoteMessage> = emptyList())

/**
 * Port 6466 session reducer: answers the TV's configure / set-active / ping handshake and
 * folds everything else into [RemoteState]. Pure; [AtvRemote] owns the socket.
 */
class RemoteSession(private val deviceInfo: ClientDeviceInfo = ClientDeviceInfo()) {
    /**
     * [now], the caller's monotonic clock in ms, times the TV's first answer to an edit.
     * [holding] is true while the phone's debounce buffer holds unsent text: incoming TV reports
     * are recorded without overwriting the phone field or bumping [RemoteState.imeTvVersion].
     */
    fun reduce(state: RemoteState, message: RemoteMessage, now: Long? = null, holding: Boolean = false): RemoteStep {
        message.remote_configure?.let {
            return RemoteStep(state.copy(ready = true, error = null, tvFeatures = it.code1), listOf(RemoteMessages.configure(deviceInfo, RemoteMessages.features(it.code1))))
        }
        message.remote_set_active?.let {
            return RemoteStep(state, listOf(RemoteMessages.setActive(RemoteMessages.features(state.tvFeatures))))
        }
        message.remote_ping_request?.let { ping ->
            return RemoteStep(state, listOf(RemoteMessages.pingResponse(ping.val1)))
        }
        message.remote_ime_key_inject?.let { inject ->
            val app = inject.app_info?.app_package?.takeIf { it.isNotEmpty() }
            // A new foreground app means any text field we mirrored is gone (heuristic, unverified).
            val moved = app != null && app != state.currentApp
            val ime = if (moved) null else state.ime
            // The TV starting its keyboard on a field also says which input session and field
            // it is: the counters a batch edit must carry to be taken. Without them our first
            // edits went with stale ones until the TV's own keyboard typed a letter and a batch
            // edit taught us (Erwann, 2026-10-25). Reading app_info.counter as the input
            // session counter is inferred from the message shape, unverified on the XR80.
            val injectIme = inject.app_info?.counter ?: 0
            val injectField = inject.text_field_status?.counter_field ?: 0
            val imeCounter = injectIme.takeIf { it != 0 } ?: state.imeCounter
            val fieldCounter = injectField.takeIf { it != 0 } ?: state.fieldCounter
            val base = if (moved) state.fieldGone() else state
            val counted = base.copy(
                currentApp = app ?: state.currentApp,
                appHeard = state.appHeard || app != null,
                ime = ime,
                imeEchoes = if (moved) emptyList() else state.imeEchoes,
                imeCounter = imeCounter,
                fieldCounter = fieldCounter,
                // As androidtvremote2: every key inject says afresh whether the field gave counters.
                imeCounterOwn = injectIme != 0,
                fieldCounterOwn = injectField != 0,
                ownImeCounter = injectIme.takeIf { it != 0 },
                ownFieldCounter = injectField.takeIf { it != 0 },
            )
            val status = inject.text_field_status
            if (status == null) {
                // An inject with no field status and no active IME session counter (0) while a field
                // was open reports returning to non-text UI inside the same app: close the field.
                return RemoteStep(if (counted.ime != null && injectIme == 0) counted.copy(ime = null).fieldGone() else counted)
            }
            // A field in the inject is the TV's keyboard starting on it: the field is focused
            // even if no show request follows, so it opens the keyboard view like one. A TV that
            // only sent this left the view shut and the first letter went out as a key press
            // (Erwann, 2026-12-18: « Tutti ne comprend pas que je suis sur une zone clavier »).
            // Another field counter is another field, unless the inject carries our own text (a
            // TV that re-announces the field after each edit): that is the same one being typed in.
            val sameText = status.value_.isNotEmpty() && (
                status.value_ == state.tvText ||
                    status.value_ == state.tvSaid ||
                    status.value_.trimEnd() == state.tvText.trimEnd() ||
                    isSentHistory(state, status.value_)
            )
            val known = counted.ime != null &&
                (injectField == 0 || injectField == state.fieldCounter || isOurs(state, status.value_) || sameText)
            if (known) {
                return RemoteStep(
                    counted.copy(
                        imeSession = true,
                        imeBackCount = 0,
                        tvText = if (!base.imeSession) status.value_ else base.tvText,
                        tvSaid = if (!base.imeSession) status.value_ else base.tvSaid,
                    ),
                )
            }
            val opened = counted.fieldGone().copy(
                ime = ImeField(status.value_, status.label, status.start, status.end),
                imeShows = state.imeShows + 1,
                imeTvVersion = state.imeTvVersion + 1,
                imeFromInject = true,
                imeEchoes = emptyList(),
                imeSession = true,
                tvText = status.value_,
                tvSaid = status.value_,
                tvCaretEnd = status.end,
                caretOff = status.end in 0 until status.value_.length,
            )
            return adopt(state, opened, now)
        }
        message.remote_ime_show_request?.let { show ->
            val field = show.remote_text_field_status
            if (field == null) {
                return RemoteStep(if (state.ime != null) state.copy(ime = null).fieldGone() else state)
            }
            val ime = state.ime
            val sameFieldCounter = ime != null && field.counter_field == state.fieldCounter
            val sameText = ime != null && field.value_.isNotEmpty() && (
                field.value_ == state.tvText ||
                    field.value_ == state.tvSaid ||
                    field.value_.trimEnd() == state.tvText.trimEnd()
            )
            val sameFieldPrefix = ime != null && field.value_.isNotEmpty() &&
                (state.tvText.startsWith(field.value_) || ime.text.startsWith(field.value_))
            val sameFieldHistory = ime != null && isSentHistory(state, field.value_)
            val labelChanged = ime != null && field.label.isNotEmpty() && ime.label.isNotEmpty() && field.label != ime.label
            val sameClearedField = ime != null && !labelChanged && field.value_.isEmpty() &&
                (state.tvText.isEmpty() || state.tvSaid.isEmpty() || state.imeClearing || ime.text.isEmpty())
            val normalizedEcho = ime != null && state.imeEchoes.isNotEmpty() &&
                state.imeEchoes.any { it.trimEnd() == field.value_.trimEnd() }
            // sofa-remote reports the TV re-sending a show request with the new text after each
            // edit. An in-flight echo (exact or normalized) settles through heard().
            if (ime != null && (isOurs(state, field.value_) || normalizedEcho)) {
                val updated = state.copy(
                    ime = ime.copy(label = field.label.ifEmpty { ime.label }),
                    fieldCounter = field.counter_field,
                    fieldCounterOwn = true,
                    ownFieldCounter = field.counter_field,
                    imeProbe = ImeProbe(field.int5, field.label),
                    imeFromInject = false,
                )
                return heard(updated, field.value_, field.start, field.end, now, holding)
            }
            // A show request carrying the same field counter (following a key inject, or re-sent
            // for the same focused field), re-announcing text we already sent/heard, echoing an
            // earlier prefix or history entry, or confirming an empty field right after a Clear
            // (even with a bumped counter) is the same field: update metadata in place without
            // calling fieldGone(), bumping imeShows, or wiping the phone's Undo state.
            if (sameFieldCounter || sameText || sameFieldPrefix || sameFieldHistory || sameClearedField) {
                val updated = state.copy(
                    ime = ime!!.copy(label = field.label.ifEmpty { ime.label }),
                    imeProbe = ImeProbe(field.int5, field.label),
                    imeFromInject = false,
                    fieldCounter = field.counter_field,
                    fieldCounterOwn = true,
                    ownFieldCounter = field.counter_field,
                    tvCaretEnd = field.end,
                    caretOff = field.end in 0 until field.value_.length,
                )
                if (field.value_ == state.tvSaid && field.value_ == state.tvText && !state.imeClearing) return RemoteStep(updated)
                return heard(updated, field.value_, field.start, field.end, now, holding)
            }
            return adopt(
                state,
                state.fieldGone().copy(
                    ime = ImeField(field.value_, field.label, field.start, field.end),
                    fieldCounter = field.counter_field,
                    fieldCounterOwn = true,
                    ownFieldCounter = field.counter_field,
                    imeProbe = ImeProbe(field.int5, field.label),
                    imeShows = state.imeShows + 1,
                    imeTvVersion = state.imeTvVersion + 1,
                    imeEchoes = emptyList(),
                    imeSession = true,
                    tvText = field.value_,
                    tvSaid = field.value_,
                    tvCaretEnd = field.end,
                    caretOff = field.end in 0 until field.value_.length,
                ),
                now,
            )
        }
        message.remote_ime_batch_edit?.let { edit ->
            val latest = edit.edit_info.lastOrNull()?.text_field_status
            // Only a fallback: an echo can carry an older field's counters, and an edit sent
            // with them is dropped by the TV. Unless the field has shown it wants the latest
            // ones: text sent again with the other set after a stall was answered, so that set
            // is the field's from here.
            val switched = state.imeResentWith != null
            val fromEcho = if (switched) !state.imeEchoCounters else state.imeEchoCounters
            val counted = state.copy(
                echoImeCounter = edit.ime_counter,
                echoFieldCounter = edit.field_counter,
                imeEchoCounters = fromEcho,
                imeCounter = when {
                    fromEcho -> edit.ime_counter
                    switched -> state.ownImeCounter ?: state.imeCounter
                    state.imeCounterOwn -> state.imeCounter
                    else -> edit.ime_counter
                },
                fieldCounter = when {
                    fromEcho -> edit.field_counter
                    switched -> state.ownFieldCounter ?: state.fieldCounter
                    state.fieldCounterOwn -> state.fieldCounter
                    else -> edit.field_counter
                },
            )
            if (latest == null) return RemoteStep(counted)
            return heard(counted, latest.value_, latest.start, latest.end, now, holding)
        }
        message.remote_start?.let {
            val next = state.copy(powered = it.started)
            return RemoteStep(if (!it.started && next.ime != null) next.copy(ime = null).fieldGone() else next)
        }
        message.remote_set_volume_level?.let {
            return RemoteStep(state.copy(volume = TvVolume(it.volume_level, it.volume_max, it.volume_muted)))
        }
        message.remote_error?.let { return RemoteStep(state.copy(error = "remote error")) }
        return RemoteStep(state)
    }

    /**
     * An input session just started on [opened]. Text typed as key presses before it (the view
     * opened from the Keyboard key, no session yet) may have gone only to wake the TV's
     * keyboard: what the phone shows goes again as one edit, unless the field already holds it.
     */
    private fun adopt(before: RemoteState, opened: RemoteState, now: Long?): RemoteStep {
        val pending = before.keyedAsked
        val holds = opened.tvText
        if (before.imeSession || pending.isEmpty() || pending == holds) return RemoteStep(opened)
        val mirrored = opened.copy(ime = opened.ime?.copy(text = pending, selectionStart = pending.length, selectionEnd = pending.length))
        val sent = send(mirrored, pending)
        return RemoteStep(sent.state.copy(imeSentAt = now ?: 0L), sent.messages)
    }

    private fun isOurs(state: RemoteState, text: String): Boolean {
        if (text in state.imeEchoes) return true
        val trial = state.imeTrial ?: return false
        return text in trial.sent || text in trial.inserted()
    }

    private fun isSentHistory(state: RemoteState, text: String): Boolean {
        if (text.isEmpty() || state.imeSentHistory.isEmpty()) return false
        val trimmed = text.trimEnd()
        return state.imeSentHistory.any { it == text || (trimmed.isNotEmpty() && it.trimEnd() == trimmed) }
    }

    /**
     * Tracks keys sent directly via [AtvRemote.sendKey] while a TV text field is remembered:
     * - Navigation keys mark [RemoteState.caretOff] so the next edit sends `MOVE_END` first.
     * - Definitive exit/media keys (`HOME`, `SETTINGS`, `TV_INPUT`, `MEDIA_*`, etc.) clear the
     *   stale [RemoteState.ime] because Android TV Remote v2 often sends no close event when
     *   leaving an input within the same app.
     * - Consecutive `BACK` presses (first dismisses the TV keyboard, second exits the search box)
     *   clear the stale [RemoteState.ime] when no typing or TV echo happened in between.
     */
    fun onKeySent(state: RemoteState, keyCode: Int): RemoteState {
        if (state.ime == null) return state
        return when (keyCode) {
            V2Key.DPAD_LEFT, V2Key.DPAD_RIGHT, V2Key.DPAD_UP, V2Key.DPAD_DOWN, V2Key.MOVE_HOME ->
                state.copy(caretOff = true, imeBackCount = 0)
            V2Key.HOME,
            V2Key.ALL_APPS,
            V2Key.APP_SWITCH,
            V2Key.SETTINGS,
            V2Key.GUIDE,
            V2Key.TV,
            V2Key.TV_INPUT,
            V2Key.TV_INPUT_HDMI_1,
            V2Key.TV_INPUT_HDMI_2,
            V2Key.TV_INPUT_HDMI_3,
            V2Key.TV_INPUT_HDMI_4,
            V2Key.MEDIA_PLAY_PAUSE,
            V2Key.MEDIA_PLAY,
            V2Key.MEDIA_STOP,
            V2Key.MEDIA_REWIND,
            V2Key.MEDIA_FAST_FORWARD,
            V2Key.MEDIA_NEXT,
            V2Key.MEDIA_PREVIOUS,
            -> state.copy(ime = null).fieldGone()
            V2Key.BACK ->
                if (state.imeBackCount >= 1) state.copy(ime = null).fieldGone() else state.copy(imeBackCount = state.imeBackCount + 1)
            else -> state
        }
    }

    /** The TV reported its field's text [text]: an echo of ours, the answer to a trial, or its own change. */
    private fun heard(state: RemoteState, text: String, start: Int, end: Int, now: Long?, holding: Boolean = false): RemoteStep {
        // Typing by keys, the field reporting each key as it lands (or a late echo of an edit
        // that did land after all, which the keys retyped from empty): ours, not the TV's change.
        // Following it would pull the phone field back mid-word.
        if (state.imeDeaf && state.keyed.startsWith(text)) return RemoteStep(state.copy(tvSaid = text))
        val sentAt = state.imeSentAt
        val firstEcho = if (now != null && sentAt != null && !state.imeAnswered) now - sentAt else state.imeFirstEchoMs
        val answered = state.copy(
            imeSession = true, imeAnswered = true, imeSentAt = null, imeDeaf = false, tvSaid = text, tvCaretEnd = end,
            imeResentWith = null, imeFirstEchoMs = firstEcho, imeProbing = false, imeBackCount = 0,
        )
        // Closed-loop Clear handling: keep the phone field empty, track what the TV actually still
        // holds in tvSaid, and immediately fall back from a failed range-clear probe to MOVE_END+DEL.
        if (state.imeClearing) {
            if (text.isEmpty()) {
                val cleared = answered.copy(
                    imeRangeClear = if (state.imeClearTryRange) RangeClearSupport.SUPPORTED else state.imeRangeClear,
                    imeClearing = false,
                    imeClearTryRange = false,
                    imeClearAttempts = 0,
                    imeClearExpectedLen = 0,
                    imeClearDrainMs = 0L,
                    imeSyncDrainMs = 0L,
                    imeRepairAttempts = 0,
                    imeEchoes = emptyList(),
                    tvText = "",
                    tvCaretEnd = 0,
                    caretOff = false,
                )
                return RemoteStep(cleared)
            }
            if (state.imeClearTryRange) {
                val fallback = buildClearKeyBurst(
                    answered.copy(
                        imeRangeClear = RangeClearSupport.UNSUPPORTED,
                        imeClearTryRange = false,
                        imeClearAttempts = 1,
                    ),
                    text.length,
                    now ?: 0L,
                )
                return RemoteStep(fallback.state, fallback.messages)
            }
            // Intermediate delete echo while DEL keys are still draining: keep imeSentAt alive so
            // reconcileClear() verifies after the burst drains, and keep tvSaid accurate.
            return RemoteStep(
                answered.copy(
                    imeSentAt = state.imeSentAt,
                    caretOff = end in 0 until text.length,
                ),
            )
        }
        val trial = state.imeTrial
        if (trial != null && text in trial.sent) {
            // The TV holds one of our texts exactly: it replaces.
            return RemoteStep(echo(answered.copy(imeStyle = ImeStyle.REPLACE, imeTrial = null), text))
        }
        val inserted = trial?.inserted().orEmpty()
        val landed = inserted.indexOf(text)
        if (trial != null && landed >= 0) {
            // The TV put our text after its own: it inserts. Every edit sent since is landing the
            // same way, so repair from what it will hold once they all have, with deletes and an
            // insert, and expect the reports still on their way.
            val learnt = answered.copy(
                imeStyle = ImeStyle.INSERT, imeTrial = null, imeEchoes = inserted.drop(landed + 1),
                // The trial's whole-text edits left the caret at their own length, mid-field.
                tvText = inserted.last(), caretOff = true,
            )
            val sent = send(learnt, trial.sent.last(), now ?: 0L)
            return RemoteStep(sent.state, sent.messages)
        }
        if (text in state.imeEchoes || (text.isNotEmpty() && state.imeEchoes.any { it.trimEnd() == text.trimEnd() })) {
            return RemoteStep(echo(answered, text))
        }
        if (state.imeEchoes.isNotEmpty()) {
            // A report that matches none of our texts while some of them are still on their way:
            // the field saying it in its own form, or an older state. Clear imeSentAt (the TV did
            // answer) so Enter never stalls for ACK_MS and stalled() never ghost-resends, and
            // never overwrite the phone field while our edits are pending.
            return RemoteStep(answered)
        }
        if (holding) {
            // The phone's debounce buffer holds unsent typing: record what the TV said without
            // overwriting the phone field or bumping imeTvVersion.
            return RemoteStep(answered.copy(caretOff = end in 0 until text.length))
        }
        if (trial != null) {
            val stalePreTrial = text == trial.before ||
                (trial.before.isNotEmpty() && text.trimEnd() == trial.before.trimEnd()) ||
                isSentHistory(state, text)
            if (stalePreTrial) return RemoteStep(answered.copy(caretOff = end in 0 until text.length))
            // Something else while we wait: the TV's own change. The trial is moot.
            val ime = (state.ime ?: ImeField("", "", 0, 0)).copy(text = text, selectionStart = start, selectionEnd = end)
            return RemoteStep(
                answered.copy(
                    ime = ime, imeEchoes = emptyList(), imeTrial = null, tvText = text,
                    caretOff = end in 0 until text.length, imeTvVersion = state.imeTvVersion + 1,
                ),
            )
        }
        // Duplicate or trimmed-equal echo of the text we already hold (for instance a follow-up
        // show request or second batch edit after the first already popped imeEchoes): keep quiet.
        if (state.ime != null && (text == state.ime.text || (text.isNotEmpty() && text.trimEnd() == state.ime.text.trimEnd()))) {
            return RemoteStep(answered.copy(caretOff = end in 0 until text.length))
        }
        // Late or duplicate echo of a shorter prefix OR any earlier text we ourselves sent on this
        // field (e.g. a delayed "loups" after backspacing to "loup", or "lpups" after Gboard
        // autocorrected to "loups"): keep the phone field and tvText untouched within the grace window.
        val recentTyping = now != null && state.imeLastTypedAt != null && now - state.imeLastTypedAt < ECHO_GRACE_MS
        if (state.ime != null && text.isNotEmpty() && recentTyping && (state.ime.text.startsWith(text) || isSentHistory(state, text))) {
            return RemoteStep(answered.copy(caretOff = end in 0 until text.length))
        }
        // The TV changed the field itself (its own keyboard, autocomplete, another remote):
        // follow it, and a batch edit is a field even when no show request came first.
        val ime = (state.ime ?: ImeField("", "", 0, 0)).copy(text = text, selectionStart = start, selectionEnd = end)
        return RemoteStep(
            answered.copy(
                ime = ime, imeEchoes = emptyList(), tvText = text,
                caretOff = end in 0 until text.length, imeTvVersion = state.imeTvVersion + 1,
            ),
        )
    }

    /**
     * Our own text coming back: the mirror already shows it, or something newer. Typed before
     * the TV said it had a field, it also tells us the field is there.
     */
    private fun echo(state: RemoteState, text: String): RemoteState {
        val exact = state.imeEchoes.indexOf(text)
        val ours = if (exact >= 0) exact else state.imeEchoes.indexOfFirst { text.isNotEmpty() && it.trimEnd() == text.trimEnd() }
        val newest = state.imeEchoes.lastOrNull() ?: text
        val ime = state.ime ?: ImeField(newest, "", newest.length, newest.length)
        return state.copy(ime = ime, imeEchoes = if (ours >= 0) state.imeEchoes.drop(ours + 1) else state.imeEchoes)
    }

    /**
     * The phone field now reads [text]. With an input session on the TV it goes at once as a
     * batch edit, shaped by [ImeStyle], never held for an answer; with none (a WebView or custom
     * text box, Nuvio's likely case), or once a field that never answered has ignored an edit
     * for [ACK_MS], it goes as key presses. The
     * mirror takes it at once (optimistic) and remembers it so its echo is recognised.
     * Unchanged text sends nothing, so a composing-only change (Gboard underlining a word) is quiet.
     * [now] is a monotonic clock in milliseconds.
     */
    fun type(state: RemoteState, text: String, now: Long = 0L): TypeStep {
        var s = state
        var lead = emptyList<RemoteMessage>()
        if (unanswered(s, now)) {
            val deaf = deafen(s)
            s = deaf.state
            lead = deaf.messages
        }
        // Any non-empty typing cancels an in-flight clear verification loop, restoring tvText to
        // what the TV still actually holds so un-cleared leftovers are deleted before inserting.
        if (text.isNotEmpty() && s.imeClearing) {
            s = s.copy(
                tvText = if (s.tvSaid.isNotEmpty()) s.tvSaid else s.tvText,
                caretOff = s.caretOff || s.tvSaid.isNotEmpty(),
                imeClearing = false,
                imeClearTryRange = false,
                imeClearAttempts = 0,
                imeClearExpectedLen = 0,
                imeClearDrainMs = 0L,
            )
        }
        // Fresh user input starts a new sync-repair budget and clears any earlier Back count.
        s = s.copy(imeRepairAttempts = 0, imeBackCount = 0)
        // No field named yet, but the TV's keyboard gave its input-session counter: an edit first
        // (androidtvremote2 types this way), keys only if it goes unanswered. Key presses first
        // did nothing on a focused field with the TV's keyboard up (Erwann, 2026-12-18).
        val probing = !s.imeSession && !s.imeDeaf && (s.imeCounterOwn || s.imeProbing)
        if ((!s.imeSession && !probing) || s.imeDeaf) return typeKeys(s, text).let { it.copy(messages = lead + it.messages) }
        if (probing) s = s.copy(imeProbing = true)
        val asked = s.ime?.text ?: s.imeEchoes.lastOrNull()
        val tvStillHasText = text.isEmpty() && s.tvSaid.isNotEmpty()
        if (asked == text && !tvStillHasText) return TypeStep(s, emptyList())
        val mirrored = s.copy(ime = s.ime?.copy(text = text, selectionStart = text.length, selectionEnd = text.length))
        val sent = send(mirrored, text, now)
        // Timed: a field that never answers gets keys, one that stalls gets the text again once.
        val sentAt = if (sent.state.imeClearing) now else (s.imeSentAt ?: now)
        return TypeStep(sent.state.copy(imeSentAt = sentAt, imeLastTypedAt = now), sent.messages)
    }

    /**
     * Nothing typed, but time passed: an edit the TV hasn't answered in [ACK_MS] went nowhere, so
     * what the phone shows goes as key presses now, not on the next keystroke. Also drives the
     * closed-loop Clear verification (falling back from a silent range-clear probe after
     * [CLEAR_RANGE_TIMEOUT_MS] and cleaning up any leftover [RemoteState.tvSaid] after a DEL burst)
     * and post-typing sync reconciliation when the TV settled with text differing from the phone.
     */
    fun settle(state: RemoteState, now: Long): TypeStep {
        val clearStep = reconcileClear(state, now)
        if (clearStep != null) return clearStep
        val syncStep = reconcileSync(state, now)
        if (syncStep != null) return syncStep
        if (stalled(state, now)) return resend(state, now)
        if (!unanswered(state, now)) return TypeStep(state, emptyList())
        // What the phone shows: the newest edit sent.
        val target = state.tvText
        val deaf = deafen(state)
        val keys = typeKeys(deaf.state, target)
        return keys.copy(messages = deaf.messages + keys.messages)
    }

    /**
     * Verifies an in-flight Clear against what the TV actually reported ([RemoteState.tvSaid]).
     * Returns null when no clear action is due yet.
     */
    private fun reconcileClear(state: RemoteState, now: Long): TypeStep? {
        if (!state.imeClearing) return null
        val sentAt = state.imeSentAt ?: return TypeStep(state.copy(imeClearing = false), emptyList())
        val waited = now - sentAt
        if (state.imeClearTryRange) {
            if (waited < CLEAR_RANGE_TIMEOUT_MS) return null
            // Range-clear probe got no empty echo in time: remember UNSUPPORTED and clear via keys.
            val len = maxOf(state.tvSaid.length, state.imeClearExpectedLen, 1)
            return buildClearKeyBurst(
                state.copy(imeRangeClear = RangeClearSupport.UNSUPPORTED, imeClearTryRange = false, imeClearAttempts = 1),
                len,
                now,
            )
        }
        val checkAt = state.imeClearDrainMs + CLEAR_VERIFY_MS
        if (waited < checkAt) return null
        if (state.tvSaid.isEmpty() || state.imeClearAttempts >= MAX_CLEAR_ATTEMPTS) {
            return TypeStep(
                state.copy(
                    imeClearing = false,
                    imeClearTryRange = false,
                    imeClearAttempts = 0,
                    imeClearExpectedLen = 0,
                    imeClearDrainMs = 0L,
                    imeSentAt = null,
                ),
                emptyList(),
            )
        }
        // The TV still reports leftover characters after the previous DEL burst: wipe both sides
        // of the caret (DEL + FORWARD_DEL) in case the app ignored MOVE_END.
        return buildClearKeyBurst(
            state.copy(imeClearAttempts = state.imeClearAttempts + 1),
            state.tvSaid.length,
            now,
            includeForwardDel = true,
        )
    }

    /**
     * Closed-loop reconciliation for regular typing on inserting TVs: once the TV has answered
     * and the pacing/settle window has elapsed, if [RemoteState.tvSaid] still differs from the
     * phone's [RemoteState.ime] text (e.g. a dropped DEL or a raced edit), repair from [tvSaid].
     */
    private fun reconcileSync(state: RemoteState, now: Long): TypeStep? {
        if (!needsSyncRepair(state)) return null
        val lastAt = state.imeLastTypedAt ?: return null
        if (now - lastAt < state.imeSyncDrainMs + SYNC_VERIFY_MS) return null
        val desired = state.ime?.text ?: return null
        val repaired = send(
            state.copy(
                tvText = state.tvSaid,
                caretOff = true,
                imeEchoes = emptyList(),
                imeRepairAttempts = state.imeRepairAttempts + 1,
            ),
            desired,
            now,
        )
        if (repaired.messages.isEmpty()) return null
        return TypeStep(repaired.state.copy(imeSentAt = now, imeLastTypedAt = now), repaired.messages)
    }

    private fun buildClearKeyBurst(
        state: RemoteState,
        knownLen: Int,
        now: Long,
        includeForwardDel: Boolean = false,
    ): TypeStep {
        val delCount = knownLen + CLEAR_EXTRA_DELS
        val rightCount = when {
            includeForwardDel -> knownLen + CLEAR_EXTRA_DELS
            state.tvCaretEnd in 0 until knownLen -> (knownLen - state.tvCaretEnd) + CLEAR_EXTRA_DELS
            else -> 0
        }
        val messages = buildList(1 + delCount + rightCount) {
            add(RemoteMessages.key(V2Key.MOVE_END)!!)
            repeat(delCount) { add(RemoteMessages.key(V2Key.DEL)!!) }
            repeat(rightCount) { add(RemoteMessages.key(V2Key.FORWARD_DEL)!!) }
        }
        val drainMs = (delCount + rightCount).toLong() * DEL_PACE_MS
        return TypeStep(
            state.copy(
                tvText = "",
                caretOff = false,
                imeClearing = true,
                imeClearTryRange = false,
                imeClearExpectedLen = knownLen,
                imeClearDrainMs = drainMs,
                imeSentAt = now,
                imeEchoes = (state.imeEchoes + "").takeLast(ECHOES),
            ),
            messages,
        )
    }

    private fun unanswered(state: RemoteState, now: Long): Boolean {
        val sentAt = state.imeSentAt ?: return false
        return (state.imeSession || state.imeProbing) && !state.imeAnswered && !state.imeDeaf && now - sentAt >= ackMs(state)
    }

    /**
     * An edit went unanswered: after [RESEND_MS] when the other counter set differs (the field's
     * own against its latest batch edit's), after [ACK_MS] on a field that has answered before.
     * Once per stall.
     */
    private fun stalled(state: RemoteState, now: Long): Boolean {
        val sentAt = state.imeSentAt ?: return false
        if (state.imeDeaf || state.imeResentWith != null || !state.imeSession || state.imeClearing) return false
        val waited = now - sentAt
        val differs = alternate(state) != (state.imeCounter to state.fieldCounter)
        return (differs && waited >= RESEND_MS) || (state.imeAnswered && waited >= ACK_MS)
    }

    /** The counter set the field is not using: the latest batch edit's, or back to its own. */
    private fun alternate(state: RemoteState): Pair<Int, Int> =
        if (state.imeEchoCounters) {
            (state.ownImeCounter ?: state.imeCounter) to (state.ownFieldCounter ?: state.fieldCounter)
        } else {
            (state.echoImeCounter ?: state.imeCounter) to (state.echoFieldCounter ?: state.fieldCounter)
        }

    /**
     * The field answered before, then went quiet: its edits may carry counters it no longer
     * takes. The phone's text goes once more, whole, with the other set (the latest echo's, or
     * back to the field's own), never wiped and never as keys. Whichever is answered stays.
     */
    private fun resend(state: RemoteState, now: Long): TypeStep {
        val (ime, field) = alternate(state)
        val target = state.ime?.text ?: state.tvText
        // Replacing: the whole text. Inserting: from what the TV last confirmed, caret to the end first.
        val inserts = state.imeStyle == ImeStyle.INSERT
        val from = if (inserts) state.tvSaid else ""
        val again = state.copy(imeCounter = ime, fieldCounter = field, tvText = from, imeTrial = null, caretOff = state.caretOff || inserts)
        val sent = send(again, target, now)
        return TypeStep(
            sent.state.copy(imeCounter = state.imeCounter, fieldCounter = state.fieldCounter, imeResentWith = ime to field, imeSentAt = now),
            sent.messages,
        )
    }

    /**
     * The field never answered an edit: from here text goes as keys. Whether the edits landed
     * silently or not at all can't be told, so the keys start from an empty field (caret to the
     * end, one Delete per character it could hold) and type the phone's whole text: a Delete on
     * an empty field does nothing, and nothing typed earlier can come back doubled.
     */
    private fun deafen(state: RemoteState): TypeStep {
        // With no field ever named, nothing of ours can be in the box: no delete, only the keys.
        val holds = if (state.imeSession) maxOf(state.tvText.length, state.tvSaid.length) else 0
        val clear = buildList {
            if (holds > 0) {
                add(RemoteMessages.key(V2Key.MOVE_END)!!)
                repeat(holds + CLEAR_EXTRA_DELS) { add(RemoteMessages.key(V2Key.DEL)!!) }
            }
        }
        val deaf = state.copy(imeDeaf = true, imeProbing = false, imeEchoes = emptyList(), imeTrial = null, imeSentAt = null, keyed = "", keyedAsked = "")
        return TypeStep(deaf, clear)
    }

    /** Edits that take the TV's field from [RemoteState.tvText] to [text], in the TV's style. */
    private fun send(state: RemoteState, text: String, now: Long = 0L): TypeStep {
        val settled = state.imeStyle == ImeStyle.INSERT && state.imeAnswered &&
            state.imeEchoes.isEmpty() && state.imeTrial == null && !state.imeClearing && state.imeSentAt == null
        val before = if (settled) state.tvSaid else state.tvText
        val fullClear = text.isEmpty() && (before.isNotEmpty() || state.tvSaid.isNotEmpty())
        if (before == text && !fullClear) return TypeStep(state, emptyList())
        if (fullClear) {
            val exactLen = state.tvSaid.length.takeIf { it > 0 } ?: before.length
            val history = (state.imeSentHistory + before).filter { it.isNotEmpty() }.takeLast(ECHOES)
            val useRangeProbe = state.imeStyle == ImeStyle.REPLACE || state.imeRangeClear != RangeClearSupport.UNSUPPORTED
            if (useRangeProbe && exactLen > 0) {
                val msg = RemoteMessages.replaceRange(0, exactLen, "", state.imeCounter, state.fieldCounter)
                return TypeStep(
                    state.copy(
                        tvText = "",
                        caretOff = false,
                        imeClearing = true,
                        imeClearTryRange = true,
                        imeClearAttempts = 0,
                        imeClearExpectedLen = exactLen,
                        imeClearDrainMs = 0L,
                        imeSyncDrainMs = 0L,
                        imeSentAt = now,
                        imeEchoes = (state.imeEchoes + "").takeLast(ECHOES),
                        imeSentHistory = history,
                    ),
                    listOf(msg),
                )
            }
            return buildClearKeyBurst(
                state.copy(
                    imeClearAttempts = 1,
                    imeSyncDrainMs = 0L,
                    imeSentHistory = history,
                ),
                exactLen,
                now,
            )
        }
        if (state.imeStyle == ImeStyle.INSERT) {
            val keep = TextKeys.commonPrefix(before, text)
            val messages = mutableListOf<RemoteMessage>()
            val needsMoveEnd = state.caretOff || (settled && before != state.tvText)
            if (needsMoveEnd) messages += RemoteMessages.key(V2Key.MOVE_END)!!
            // Each delete may come back as its own report: expect every step on the way.
            val steps = mutableListOf<String>()
            val delCount = before.length - keep
            for (i in 1..delCount) {
                messages += RemoteMessages.key(V2Key.DEL)!!
                steps += before.dropLast(i)
            }
            val tail = text.substring(keep)
            // The caret is a position in the whole field: after the insert, the field's end.
            if (tail.isNotEmpty()) {
                messages += RemoteMessages.text(tail, state.imeCounter, state.fieldCounter, caret = text.length)
                steps += text
            }
            val drainMs = delCount.toLong() * DEL_PACE_MS +
                if ((delCount > 0 || needsMoveEnd) && tail.isNotEmpty()) KEY_TO_EDIT_SETTLE_MS else 0L
            val history = (state.imeSentHistory + listOf(before) + steps).filter { it.isNotEmpty() }.takeLast(ECHOES)
            return TypeStep(
                state.copy(
                    tvText = text,
                    caretOff = false,
                    imeSyncDrainMs = drainMs,
                    imeEchoes = (state.imeEchoes + steps).takeLast(ECHOES),
                    imeSentHistory = history,
                ),
                messages,
            )
        }
        val message = RemoteMessages.text(text, state.imeCounter, state.fieldCounter)
        // A replace into a non-empty field is where the styles differ: its echo teaches us. Edits
        // typed before that echo join the trial instead of waiting for it.
        val trial = when {
            state.imeStyle != ImeStyle.UNKNOWN -> null
            state.imeTrial != null -> state.imeTrial.copy(sent = state.imeTrial.sent + text)
            before.isNotEmpty() -> ImeTrial(before, listOf(text))
            else -> null
        }
        val history = (state.imeSentHistory + listOf(before, text)).filter { it.isNotEmpty() }.takeLast(ECHOES)
        return TypeStep(
            state.copy(tvText = text, imeSyncDrainMs = 0L, imeTrial = trial, imeEchoes = (state.imeEchoes + text).takeLast(ECHOES), imeSentHistory = history),
            listOf(message),
        )
    }

    /** No input session: deletes and characters as key presses, from what the keys typed so far. */
    private fun typeKeys(state: RemoteState, text: String): TypeStep {
        val fullClear = text.isEmpty() && (state.keyed.isNotEmpty() || state.tvSaid.isNotEmpty())
        if (text == state.keyedAsked && !fullClear) return TypeStep(state, emptyList())
        val fresh = text.substring(TextKeys.commonPrefix(state.keyedAsked, text))
        val dropped = fresh.filterNot(TextKeys::typable).toList()
        val target = text.filter(TextKeys::typable)
        val keep = TextKeys.commonPrefix(state.keyed, target)
        val messages = mutableListOf<RemoteMessage>()
        if (fullClear) {
            val count = maxOf(state.keyed.length, state.tvSaid.length) + CLEAR_EXTRA_DELS
            messages += RemoteMessages.key(V2Key.MOVE_END)!!
            repeat(count) { messages += RemoteMessages.key(V2Key.DEL)!! }
        } else {
            if (state.caretOff) messages += RemoteMessages.key(V2Key.MOVE_END)!!
            repeat(state.keyed.length - keep) { messages += RemoteMessages.key(V2Key.DEL)!! }
        }
        target.substring(keep).forEach { messages += TextKeys.messages(TextKeys.stroke(it)!!) }
        val ime = state.ime?.copy(text = text, selectionStart = text.length, selectionEnd = text.length)
        val history = (state.imeSentHistory + listOf(state.keyed, target, text)).filter { it.isNotEmpty() }.takeLast(ECHOES)
        return TypeStep(state.copy(ime = ime, keyed = target, keyedAsked = text, caretOff = false, imeSentHistory = history), messages, dropped)
    }

    companion object {
        /** Our own texts awaiting their echo; past this many, the oldest are given up on. */
        const val ECHOES = 32

        /**
         * A field that has never answered an edit, for this long after the first, went nowhere:
         * it takes keys instead. Long enough for a BRAVIA's slow first echo (2-3 s under load)
         * with room to spare, so a field with an input session is never wiped and retyped; only
         * a text box that ignores edits altogether waits this long for its keys.
         */
        const val ACK_MS = 5_000L

        /**
         * A field opened with no input-session counter (none in the key inject, no batch edit
         * heard yet): its first edit carries 0 and is most likely dropped, so keys come sooner.
         */
        const val ACK_UNKNOWN_MS = 1_500L

        /** An edit unanswered this long, with another counter set at hand, goes again with that set. */
        const val RESEND_MS = 1_500L

        /** Grace window after local typing during which stale echoes of our edits/prefixes are ignored. */
        const val ECHO_GRACE_MS = 4_000L

        /** Wait before assuming a one-shot range-clear probe was ignored and falling back to DEL keys. */
        const val CLEAR_RANGE_TIMEOUT_MS = 450L

        /** Wait after a paced DEL burst finishes draining before checking [RemoteState.tvSaid] for leftovers. */
        const val CLEAR_VERIFY_MS = 450L

        /** Wait after the TV answers a typing burst before repairing any remaining [tvSaid] mismatch. */
        const val SYNC_VERIFY_MS = 600L

        /** Pacing (ms) between consecutive `DEL` / `FORWARD_DEL` / post-`MOVE_END` keys. */
        const val DEL_PACE_MS = 40L

        /**
         * Settle barrier (ms) between key injects (`MOVE_END` / `DEL`) and a following
         * `RemoteImeBatchEdit`, so Android TV's InputDispatcher finishes applying deletes before
         * the IME InputConnection commits new text.
         */
        const val KEY_TO_EDIT_SETTLE_MS = 120L

        /** Harmless extra `DEL` keys appended to a full Clear so one dropped key never leaves a tail. */
        const val CLEAR_EXTRA_DELS = 2

        /** Maximum `MOVE_END` + `DEL` passes per Clear (guards against read-only or non-deletable fields). */
        const val MAX_CLEAR_ATTEMPTS = 3

        /** Maximum automatic post-typing repair passes per user edit burst. */
        const val MAX_REPAIR_ATTEMPTS = 2

        /** How long an edit into a field that has never answered may go unanswered. */
        fun ackMs(state: RemoteState): Long =
            when {
                state.imeProbing && !state.imeSession -> ACK_UNKNOWN_MS
                state.imeAnswered || state.imeCounterOwn || state.echoImeCounter != null -> ACK_MS
                else -> ACK_UNKNOWN_MS
            }

        /** True when an inserting TV has answered and settled with text differing from the phone's. */
        fun needsSyncRepair(state: RemoteState): Boolean {
            if (state.imeStyle != ImeStyle.INSERT || !state.imeAnswered || state.imeDeaf) return false
            if (state.imeClearing || state.imeTrial != null || state.imeSentAt != null) return false
            if (state.imeRepairAttempts >= MAX_REPAIR_ATTEMPTS) return false
            val desired = state.ime?.text ?: return false
            if (state.imeLastTypedAt == null) return false
            if (state.tvSaid == desired) return false
            if (desired.endsWith(" ") && state.tvSaid == desired.trimEnd()) return false
            return true
        }

        /**
         * When [settle] next needs to run for [state] (ms from [RemoteState.imeSentAt]), or null
         * when nothing is waiting on [RemoteState.imeSentAt]. Covers clear verification, the
         * earlier [RESEND_MS] counter switch, and [ACK_MS].
         */
        fun settleDelayMs(state: RemoteState): Long? {
            if (state.imeSentAt == null || state.imeDeaf) return null
            if (state.imeClearing) {
                return if (state.imeClearTryRange) CLEAR_RANGE_TIMEOUT_MS else state.imeClearDrainMs + CLEAR_VERIFY_MS
            }
            val alternate = if (state.imeEchoCounters) {
                (state.ownImeCounter ?: state.imeCounter) to (state.ownFieldCounter ?: state.fieldCounter)
            } else {
                (state.echoImeCounter ?: state.imeCounter) to (state.echoFieldCounter ?: state.fieldCounter)
            }
            val differs = state.imeSession && state.imeResentWith == null && alternate != (state.imeCounter to state.fieldCounter)
            val resendAt = when {
                !state.imeSession || state.imeResentWith != null -> null
                differs -> RESEND_MS
                state.imeAnswered -> ACK_MS
                else -> null
            }
            val deafenAt = if ((state.imeSession || state.imeProbing) && !state.imeAnswered) ackMs(state) else null
            return listOfNotNull(resendAt, deafenAt).minOrNull()
        }

        /**
         * Absolute timestamp (caller's monotonic clock, ms) when [settle] next needs to run for
         * [state], covering both [settleDelayMs] (clear/resend/deafen) and [needsSyncRepair].
         */
        fun settleAtMs(state: RemoteState): Long? {
            if (state.imeDeaf) return null
            val sentAt = state.imeSentAt
            val sentDeadline = if (sentAt != null) settleDelayMs(state)?.let { sentAt + it } else null
            val syncDeadline = if (needsSyncRepair(state)) {
                state.imeLastTypedAt!! + state.imeSyncDrainMs + SYNC_VERIFY_MS
            } else {
                null
            }
            return listOfNotNull(sentDeadline, syncDeadline).minOrNull()
        }
    }
}
