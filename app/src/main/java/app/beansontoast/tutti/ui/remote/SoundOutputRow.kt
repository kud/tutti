package app.beansontoast.tutti.ui.remote

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.protocol.bravia.BraviaService
import app.beansontoast.tutti.protocol.sound.SoundOutput
import app.beansontoast.tutti.ui.common.SEGMENTED_PILL_SHAPE
import app.beansontoast.tutti.ui.common.SegmentedOption
import app.beansontoast.tutti.ui.common.SegmentedTrack
import app.beansontoast.tutti.ui.common.holdForMenu
import app.beansontoast.tutti.ui.common.rememberFeedback
import app.beansontoast.tutti.ui.common.rememberHaptics
import app.beansontoast.tutti.ui.settings.outputNames
import kotlinx.coroutines.delay

/** What the Sound sheet can say of where the sound comes out. */
sealed interface SoundOutputView {
    /** No TV, or one that lists no way to choose: nothing to show. */
    data object Hidden : SoundOutputView

    /** The TV is off: nothing plays there, and nothing can be chosen. */
    data object Asleep : SoundOutputView

    /**
     * Can be chosen. [chosen] is ticked: what the TV reports, or what was just asked ([asked]).
     * [other] is an output that is neither of the two, as the TV spells it. [unreported]: the TV
     * doesn't say, so nothing is ticked, and [last] is only what was last chosen here. [local]: the
     * TV can't be told either (no IP control, or no answer), so a tap only says what the volume drives.
     */
    data class Ready(
        val chosen: SoundOutput?,
        val asked: Boolean = false,
        val other: String? = null,
        val unreported: Boolean = false,
        val last: SoundOutput? = null,
        val local: Boolean = false,
    ) : SoundOutputView
}

fun soundOutputView(state: TuttiUiState): SoundOutputView {
    val tv = state.tv
    if (state.devices.tv == null || state.devices.bar == null) return SoundOutputView.Hidden
    if (tvPowered(state) == false) return SoundOutputView.Asleep
    val sound = state.sound
    val settable = state.links.rest == Link.ONLINE && !tv.pskRefused && tv.capabilities.supports(BraviaService.AUDIO, "setSoundSettings")
    if (settable) {
        tv.soundOutputAsked?.let { return SoundOutputView.Ready(SoundOutput.of(it), asked = true, other = it.takeIf { o -> SoundOutput.of(o) == null }) }
    }
    return if (sound.sure) {
        SoundOutputView.Ready(sound.output, other = sound.other, local = !settable)
    } else {
        // Told here, the choice is what the volume follows, and is shown as that; asked of a TV that
        // can't confirm it, it stays words.
        SoundOutputView.Ready(
            chosen = sound.output.takeIf { !settable },
            unreported = true,
            last = sound.output,
            local = !settable,
        )
    }
}

/**
 * "Soundbar or TV" at the top of the Son sheet (Erwann, 2027-01-01: « J'aimerais bien pouvoir
 * choisir l'output, est-ce que c'est l'output la soundbar ou l'output la télévision »): two
 * segments, the current one ticked only when it is known. A tap ticks at once; a TV that refuses
 * moves the tick back, and the row says so for a moment beside the controller's message. Where the
 * TV can't be told, the tap still says which of the two the volume drives.
 */
@Composable
internal fun SoundOutputRow(state: TuttiUiState, controller: TuttiController, onHelp: () -> Unit, pinner: DockPinner? = null) {
    val view = soundOutputView(state)
    if (view == SoundOutputView.Hidden) return
    val haptics = rememberHaptics()
    val feedback = rememberFeedback()
    val title = stringResource(R.string.sound_output_title)
    val names = mapOf(
        SoundOutput.BAR to stringResource(R.string.sound_output_bar),
        SoundOutput.TV to stringResource(R.string.sound_output_tv),
    )
    // Refused: what was asked is over, and is neither what the TV reports nor what it took.
    val asked = state.tv.soundOutputAsked
    val now = state.tv.soundOutput ?: state.prefs.tvSoundOutput
    var waitedFor by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(asked, now) {
        if (asked != null) {
            waitedFor = asked
            failed = false
            return@LaunchedEffect
        }
        val wanted = waitedFor ?: return@LaunchedEffect
        // The store's word can land a moment after the answer.
        delay(SETTLE_MS)
        waitedFor = null
        if (now != wanted) {
            failed = true
            feedback.reject()
            delay(FAILED_MS)
            failed = false
        }
    }
    val ready = view as? SoundOutputView.Ready
    val described = withHint(title, stringResource(R.string.explain_sound_output))
    val pinLabel = stringResource(R.string.pin_to_dock)
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        SectionLabel(title, onHelp = onHelp, modifier = Modifier.padding(bottom = 4.dp))
        SegmentedTrack(enabled = ready != null, modifier = Modifier.semantics { contentDescription = described }) {
            for ((output, name) in names) {
                SegmentedOption(
                    label = name,
                    selected = ready?.chosen == output,
                    enabled = ready != null,
                    refused = false,
                    onClick = {
                        if (ready != null && !ready.asked && ready.chosen != output) {
                            haptics.select()
                            if (ready.local) controller.tellSoundOutput(output) else controller.setOutputTerminal(output.terminal)
                        }
                    },
                    modifier = Modifier.holdForMenu(pinLabel, SEGMENTED_PILL_SHAPE, enabled = ready != null && !ready.local && pinner != null, onRefused = feedback::bump) {
                        haptics.longPress()
                        pinner?.request(DockAction.TvSoundOutput(output.terminal), name)
                    },
                )
            }
        }
        val note = when {
            failed -> stringResource(R.string.sound_tile_failed)
            ready == null -> stringResource(R.string.card_standby)
            ready.asked -> null
            ready.other != null -> stringResource(R.string.sound_output_other, outputNames()[ready.other] ?: ready.other)
            ready.local && ready.unreported -> stringResource(if (state.ipControlSet) R.string.sound_output_local else R.string.sound_output_local_setup)
            ready.local || ready.chosen != null -> null
            ready.last != null -> stringResource(R.string.sound_output_unreported, names.getValue(ready.last))
            else -> stringResource(R.string.tv_output_write_only)
        }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp).semantics { if (failed) liveRegion = LiveRegionMode.Polite },
            )
        }
    }
}

private const val SETTLE_MS = 300L
private const val FAILED_MS = 3_000L
