package io.kud.tutti.ui.remote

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
import io.kud.tutti.R
import io.kud.tutti.controller.Link
import io.kud.tutti.controller.TuttiController
import io.kud.tutti.controller.TuttiUiState
import io.kud.tutti.platform.data.DockAction
import io.kud.tutti.protocol.bravia.BraviaService
import io.kud.tutti.protocol.sound.SoundOutput
import io.kud.tutti.ui.common.SEGMENTED_PILL_SHAPE
import io.kud.tutti.ui.common.SegmentedOption
import io.kud.tutti.ui.common.SegmentedTrack
import io.kud.tutti.ui.common.holdForMenu
import io.kud.tutti.ui.common.rememberFeedback
import io.kud.tutti.ui.common.rememberHaptics
import io.kud.tutti.ui.settings.outputNames
import kotlinx.coroutines.delay

/** What the Sound sheet can say of where the sound comes out. */
sealed interface SoundOutputView {
    /** No TV, or one that lists no way to choose: nothing to show. */
    data object Hidden : SoundOutputView

    /** IP control isn't set up, or its key no longer works: one line says what it takes. */
    data object SetUp : SoundOutputView

    /** The TV is off ([asleep]), or doesn't answer IP control right now. */
    data class Down(val asleep: Boolean) : SoundOutputView

    /**
     * Can be chosen. [chosen] is ticked: what the TV reports, or what was just asked ([asked]).
     * [other] is an output that is neither of the two, as the TV spells it. [unreported]: the TV
     * doesn't say, so nothing is ticked, and [last] is only what was last chosen here.
     */
    data class Ready(
        val chosen: SoundOutput?,
        val asked: Boolean = false,
        val other: String? = null,
        val unreported: Boolean = false,
        val last: SoundOutput? = null,
    ) : SoundOutputView
}

fun soundOutputView(state: TuttiUiState): SoundOutputView {
    val tv = state.tv
    if (state.devices.tv == null || state.devices.bar == null) return SoundOutputView.Hidden
    if (!state.ipControlSet || tv.pskRefused || state.links.rest == Link.UNAUTHORIZED) return SoundOutputView.SetUp
    if (tvPowered(state) == false) return SoundOutputView.Down(asleep = true)
    if (state.links.rest != Link.ONLINE) return SoundOutputView.Down(asleep = false)
    if (!tv.capabilities.supports(BraviaService.AUDIO, "setSoundSettings")) return SoundOutputView.Hidden
    tv.soundOutputAsked?.let { return SoundOutputView.Ready(SoundOutput.of(it), asked = true, other = it.takeIf { o -> SoundOutput.of(o) == null }) }
    val read = tv.soundOutput
    return if (read != null) {
        SoundOutputView.Ready(SoundOutput.of(read), other = read.takeIf { SoundOutput.of(it) == null })
    } else {
        SoundOutputView.Ready(
            chosen = null,
            unreported = !tv.capabilities.supports(BraviaService.AUDIO, "getSoundSettings"),
            last = SoundOutput.of(state.prefs.tvSoundOutput),
        )
    }
}

/**
 * "Soundbar or TV" at the top of the Son sheet (Erwann, 2027-01-01: « J'aimerais bien pouvoir
 * choisir l'output, est-ce que c'est l'output la soundbar ou l'output la télévision »): two
 * segments, the current one ticked only when the TV reports it. A tap ticks at once; a TV that
 * refuses moves the tick back, and the row says so for a moment beside the controller's message.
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
        if (view != SoundOutputView.SetUp) {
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
                                controller.setOutputTerminal(output.terminal)
                            }
                        },
                        modifier = Modifier.holdForMenu(pinLabel, SEGMENTED_PILL_SHAPE, enabled = ready != null && pinner != null, onRefused = feedback::bump) {
                            haptics.longPress()
                            pinner?.request(DockAction.TvSoundOutput(output.terminal), name)
                        },
                    )
                }
            }
        }
        val note = when {
            failed -> stringResource(R.string.sound_tile_failed)
            view is SoundOutputView.Down ->
                if (view.asleep) stringResource(R.string.card_standby) else stringResource(R.string.system_unreachable, state.devices.tv?.name.orEmpty())
            ready == null -> stringResource(R.string.sound_output_setup)
            ready.asked -> null
            ready.other != null -> stringResource(R.string.sound_output_other, outputNames()[ready.other] ?: ready.other)
            ready.chosen != null -> null
            ready.last != null && ready.unreported -> stringResource(R.string.sound_output_unreported, names.getValue(ready.last))
            ready.unreported -> stringResource(R.string.tv_output_write_only)
            else -> stringResource(R.string.sound_output_unread)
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
