package app.beansontoast.tutti.ui.remote

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.protocol.theatre.FeatureKind
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.ui.common.GestureHintBubble
import app.beansontoast.tutti.ui.common.PinnedHeader
import app.beansontoast.tutti.ui.common.SEGMENTED_PILL_SHAPE
import app.beansontoast.tutti.ui.common.SegmentedOption
import app.beansontoast.tutti.ui.common.SegmentedTrack
import app.beansontoast.tutti.ui.common.barIcon
import app.beansontoast.tutti.ui.common.barValueLabel
import app.beansontoast.tutti.ui.common.belowStatusBar
import app.beansontoast.tutti.ui.common.featureLabel
import app.beansontoast.tutti.ui.common.holdForMenu
import app.beansontoast.tutti.ui.common.openBraviaConnect
import app.beansontoast.tutti.ui.common.rememberFeedback
import app.beansontoast.tutti.ui.common.rememberGestureHint
import app.beansontoast.tutti.ui.common.rememberHaptics
import app.beansontoast.tutti.ui.motion.Motion
import app.beansontoast.tutti.ui.motion.RefusalShake
import app.beansontoast.tutti.ui.motion.rememberRefusalShake
import app.beansontoast.tutti.ui.motion.rememberWaiting
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** Why a bar setting is greyed, or null when it is usable. A greyed setting always says why. */
@Composable
fun barReason(state: TuttiUiState, feature: TheatreFeature): String? = when {
    state.devices.bar == null -> stringResource(R.string.sound_reason_no_bar)
    !state.bar.connected -> stringResource(R.string.system_unreachable, state.devices.bar?.name.orEmpty())
    state.bar.value(feature) == null -> stringResource(R.string.sound_reason_unreported)
    else -> null
}

/** One line for the peek: what is on right now. */
@Composable
fun soundSummary(state: TuttiUiState): String {
    // Where the sound comes out leads the line, by the device's name, only when it is known. On the
    // TV's speakers the bar's settings change nothing he hears, so they are left out.
    val tvName = state.devices.tv?.name
    if (state.soundOnTv) {
        return if (state.soundSure && tvName != null) stringResource(R.string.sound_summary_on, tvName) else stringResource(R.string.sound_summary_unknown)
    }
    if (state.devices.tv != null && !state.soundSure && state.bar.connected && barAlone(state) == null) return stringResource(R.string.sound_summary_unknown)
    if (!state.bar.connected) return barReason(state, TheatreFeature.SOUND_FIELD).orEmpty()
    val on = listOf(TheatreFeature.SOUND_FIELD, TheatreFeature.VOICE, TheatreFeature.NIGHT, TheatreFeature.SPATIAL_360, TheatreFeature.AUTO_VOLUME)
        .filter { state.bar.isOn(it) == true }
        .map { stringResource(featureLabel(it)) }
    // The bar on its own names its source first ("Bluetooth · Night"): it is what's playing.
    val source = barAlone(state)?.let { barValueLabel(TheatreFeature.INPUT, it.input) }
    if (source != null) return (listOf(source) + on).joinToString(" · ")
    if (state.soundSure && tvPowered(state) == true) return (listOfNotNull(state.devices.bar?.name?.let { stringResource(R.string.sound_summary_on, it) }) + on).joinToString(" · ")
    return if (on.isEmpty()) stringResource(R.string.sound_summary_plain) else on.joinToString(" · ")
}

/**
 * The "Son" sheet: where the sound comes out (soundbar or TV), then the bar's own: large toggles (sound field, voice, night, DRC, auto volume, IMAX,
 * 360 Spatial), bass and rear sliders, Voice Zoom 3 only if the bar answered the probe,
 * and the BRAVIA Connect deep link for calibration. Shown only with a bar ([soundSheetShown]).
 */
@Composable
fun SoundSheet(
    state: TuttiUiState,
    controller: TuttiController,
    modifier: Modifier = Modifier,
    peeking: Boolean = false,
) {
    val haptics = rememberHaptics()
    // Folded, the sheet shows its title line and nothing else: the peek also covers the gesture bar's
    // inset, which used to reveal the top of "Bar input" under the summary. The rest fades in as the
    // sheet opens (opacity only, so it is also the reduced-motion form) and stays out of TalkBack's
    // reach until then; the drag handle's own action opens it.
    val rest by animateFloatAsState(if (peeking) 0f else 1f, tween(Motion.MEDIUM), label = "sheet-rest")
    val context = LocalContext.current
    // The sheet may rise to the window's top; its handle stops below the status bar and the rest scrolls.
    val statusTop = WindowInsets.statusBars.getTop(LocalDensity.current)
    val scroll = rememberScrollState()
    // The section whose "?" was tapped: its explanation sheet is open (design.md, "Son" sheet).
    var explaining by remember { mutableStateOf<SoundSection?>(null) }
    // Long press on a tile or a DRC/IMAX choice pins it (gesture audit item 9).
    val pinner = rememberDockPinner(state, controller)
    // One-time hints (discoverability rule 3): the tile's long press after a third toggle, the input's
    // after the first change, each beside the control it names.
    val hint = rememberGestureHint(controller)
    var toggles by remember { mutableIntStateOf(0) }
    // His own remote can have moved the sound since the last poll.
    LaunchedEffect(peeking) { if (!peeking) controller.refreshSoundOutput() }
    val layout = soundSheetLayout(state.voiceZoomAvailable)
    explaining?.let { ExplainSheet(it, layout, onDismiss = { explaining = null }) }
    // The title line is the sheet's pinned header: folded, it is the whole peek; open, it stays put
    // while the settings scroll under it (design.md, Sheets).
    PinnedHeader(
        scrolled = scroll.canScrollBackward,
        modifier = modifier.fillMaxWidth().belowStatusBar(statusTop),
        header = {
            // Title and summary differ in size, so they share a baseline, centred as a pair in the row.
            Row(Modifier.fillMaxWidth().heightIn(min = 40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.sound_title),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.alignByBaseline(),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    soundSummary(state),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline().weight(1f, fill = false),
                )
            }
        },
    ) {
        Column(
            Modifier
                .verticalScroll(scroll)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
                .padding(bottom = 16.dp)
                .graphicsLayer { alpha = rest }
                .then(if (peeking) Modifier.clearAndSetSemantics {} else Modifier),
        ) {
            Spacer(Modifier.height(4.dp))
            SoundOutputRow(state, controller, onHelp = { explaining = SoundSection.Output }, pinner = pinner)
            BarInputRow(
                state,
                controller,
                onHelp = { explaining = SoundSection.Input },
                pinner = pinner,
                onChanged = { hint.offer("bar_input_long") },
            )
            GestureHintBubble(hint, Modifier.padding(top = 8.dp), only = "bar_input_long")
            Spacer(Modifier.height(4.dp))

            val tiles = layout.tiles
            SectionLabel(stringResource(R.string.sound_section_effects), onHelp = { explaining = SoundSection.Effects })
            for (row in tiles.chunked(2)) {
                Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (feature in row) {
                        SoundTile(
                            state = state,
                            feature = feature,
                            onTap = {
                                haptics.select()
                                if (feature.kind is FeatureKind.Toggle) {
                                    controller.toggleBar(feature)
                                    if (++toggles == 3) hint.offer("effect_long")
                                }
                            },
                            onPin = { name ->
                                haptics.longPress()
                                pinner.request(DockAction.ToggleBar(feature.key), name)
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            GestureHintBubble(hint, Modifier.padding(vertical = 4.dp), only = "effect_long")

            for (feature in layout.choices) {
                ChoiceSegments(state, feature, onSelect = {
                    haptics.select()
                    controller.setBarChoice(feature, it)
                }, onHelp = { explaining = SoundSection.Choice(feature) }, onPin = { option, name ->
                    haptics.longPress()
                    pinner.request(DockAction.SetBar(feature.key, option), name)
                })
            }

            if (layout.levels.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                SectionLabel(stringResource(R.string.sound_section_levels), onHelp = { explaining = SoundSection.Levels })
                app.beansontoast.tutti.ui.common.TonalCard(Modifier.padding(top = 4.dp)) {
                    layout.levels.forEachIndexed { index, feature ->
                        if (index > 0) app.beansontoast.tutti.ui.common.TonalDivider(Modifier.padding(horizontal = 16.dp))
                        LevelSlider(
                            state = state,
                            feature = feature,
                            onLevel = { controller.setBarLevel(feature, it) },
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            FilledTonalButton(onClick = { openBraviaConnect(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.sound_recalibrate))
            }
        }
    }
}

/** The Sound sheet's settings, in order; [soundSheetLayout] sorts them by kind. */
val SOUND_SHEET_FEATURES = listOf(
    TheatreFeature.SOUND_FIELD,
    TheatreFeature.VOICE,
    TheatreFeature.NIGHT,
    TheatreFeature.DRC,
    TheatreFeature.AUTO_VOLUME,
    TheatreFeature.IMAX,
    TheatreFeature.SPATIAL_360,
    TheatreFeature.VOICE_ZOOM,
    TheatreFeature.BASS,
    TheatreFeature.REAR_LEVEL,
    TheatreFeature.VOICE_ZOOM_LEVEL,
)

data class SoundSheetLayout(val tiles: List<TheatreFeature>, val choices: List<TheatreFeature>, val levels: List<TheatreFeature>)

/**
 * Whether the remote carries the Sound sheet at all (Erwann, 2026-11-06): only with a bar set up.
 * With none, the sheet and its peek are gone and the remote takes the space back; adding a bar
 * lives in Settings › Devices and on Settings' soundbar tile. With a bar nothing changes.
 */
fun soundSheetShown(devices: Devices): Boolean = devices.bar != null

/**
 * The rule (Erwann, 2026-10-24: "on a pas mal d'options qui ont plus que on/off"): only an on/off
 * setting ([FeatureKind.Toggle]) is a tile; every [FeatureKind.Choice], today DRC and IMAX, gets a
 * row showing all its options; levels are sliders. Voice Zoom 3 shows only if the bar answered the
 * probe. Tested in `SoundSheetLayoutTest`, so a new feature can't land as a misleading tile.
 */
fun soundSheetLayout(voiceZoom: Boolean, features: List<TheatreFeature> = SOUND_SHEET_FEATURES): SoundSheetLayout {
    val shown = features.filter {
        voiceZoom || (it != TheatreFeature.VOICE_ZOOM && it != TheatreFeature.VOICE_ZOOM_LEVEL)
    }
    return SoundSheetLayout(
        tiles = shown.filter { it.kind is FeatureKind.Toggle },
        choices = shown.filter { it.kind is FeatureKind.Choice },
        levels = shown.filter { it.kind is FeatureKind.Level },
    )
}

/**
 * A three-way bar setting (DRC, IMAX: auto, on, off) as one labelled row of segments, every option
 * in view and the current one ticked as well as filled, so it never rests on colour. TalkBack reads
 * the setting's name, then each option as a radio button with its selected state. Unavailable,
 * the segments are disabled and the reason shows under them, never hidden.
 */
@Composable
private fun ChoiceSegments(state: TuttiUiState, feature: TheatreFeature, onSelect: (String) -> Unit, onHelp: () -> Unit, onPin: (String, String) -> Unit) {
    val kind = feature.kind as? FeatureKind.Choice ?: return
    val reason = barReason(state, feature)
    val value = state.bar.value(feature)
    val label = stringResource(featureLabel(feature))
    val refused = state.bar.refusedValues(feature)
    val refusedWord = stringResource(R.string.choice_refused)
    val described = withHint(label, explanation(feature)?.let { stringResource(it) })
    val pinLabel = stringResource(R.string.pin_to_dock)
    val bumpFeedback = rememberFeedback()
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        SectionLabel(label, onHelp = onHelp, modifier = Modifier.padding(bottom = 4.dp))
        SegmentedTrack(
            enabled = reason == null,
            modifier = Modifier.semantics { contentDescription = described },
        ) {
            kind.options.forEach { option ->
                val isRefused = option in refused
                val optionName = "$label · ${choiceLabel(option)}"
                SegmentedOption(
                    label = choiceLabel(option),
                    selected = option == value,
                    enabled = reason == null,
                    refused = isRefused,
                    onClick = { if (option != value) onSelect(option) },
                    modifier = Modifier
                        .holdForMenu(pinLabel, SEGMENTED_PILL_SHAPE, enabled = reason == null, onRefused = bumpFeedback::bump) { onPin(option, optionName) }
                        .then(if (isRefused) Modifier.semantics { stateDescription = refusedWord } else Modifier),
                )
            }
        }
        val labels = (kind.options + refused).associateWith { choiceLabel(it) }
        val note = reason ?: refused.filter { it != value }.joinToString { labels[it] ?: it }.ifEmpty { null }
            ?.let { stringResource(R.string.choice_refused_note, it) }
        if (note != null) {
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/**
 * What a bar toggle shows, shared by the Son sheet's tile and the playback sheet's chip: why it is
 * greyed, whether it is on, and the outcome of a press. The control has already flipped
 * (optimistic); a spinner may show only if the bar takes more than 150 ms; a refusal springs it
 * back (the rollback), plays the shared refusal shake with its reject and says so for 3 s.
 */
internal class BarToggleStatus(
    val reason: String?,
    val on: Boolean,
    val failed: Boolean,
    val spinner: Boolean,
    val shake: RefusalShake,
    val stateLine: String,
)

@Composable
internal fun rememberBarToggleStatus(state: TuttiUiState, feature: TheatreFeature): BarToggleStatus {
    val reason = barReason(state, feature)
    val value = state.bar.value(feature)
    val on = state.bar.isOn(feature) == true
    val pending = state.bar.pending[feature.key]?.value
    val waiting = rememberWaiting(pending != null)
    val outcome = remember { TileOutcome() }
    var refusals by remember { mutableIntStateOf(0) }
    var failed by remember { mutableStateOf(false) }
    val shake = rememberRefusalShake()
    // A late answer (the bar took it after all) clears the warning at once: never "On" beside
    // "Didn't take" (Erwann's 360 Spatial screenshot, 2026-10-25).
    var late by remember { mutableIntStateOf(0) }
    LaunchedEffect(pending, value, state.bar.connected) {
        when (outcome.observe(pending, value, state.bar.connected)) {
            TileSettle.REFUSED -> refusals++
            TileSettle.LATE -> late++
            else -> Unit
        }
    }
    LaunchedEffect(late) { if (late > 0) failed = false }
    LaunchedEffect(refusals) {
        if (refusals == 0) return@LaunchedEffect
        failed = true
        shake.refuse()
        delay(FAILED_MS)
        failed = false
    }
    val stateLine = if (failed && reason == null) {
        stringResource(R.string.sound_tile_failed)
    } else {
        reason ?: stringResource(if (on) R.string.toggle_state_on else R.string.toggle_state_off)
    }
    return BarToggleStatus(reason, on, failed, waiting.spinner && !failed, shake, stateLine)
}

@Composable
internal fun SoundTile(state: TuttiUiState, feature: TheatreFeature, onTap: () -> Unit, onPin: (String) -> Unit, modifier: Modifier = Modifier) {
    val status = rememberBarToggleStatus(state, feature)
    val name = stringResource(featureLabel(feature))
    val hint = explanation(feature)?.let { stringResource(it) }
    app.beansontoast.tutti.ui.common.TonalToggleTile(
        icon = barIcon(feature.key),
        title = name,
        stateLine = status.stateLine,
        on = status.on,
        onClick = onTap,
        modifier = modifier,
        enabled = status.reason == null,
        failed = status.failed,
        pending = status.spinner,
        shake = status.shake,
        contentDescription = withHint("$name, ${status.stateLine}", hint),
        onLongClickLabel = stringResource(R.string.pin_to_dock),
        onLongClick = { onPin(name) },
    )
}

/** How long a refused tile says so. */
private const val FAILED_MS = 3_000L

@Composable
fun choiceLabel(value: String?): String = when (value) {
    "auto" -> stringResource(R.string.state_auto)
    "on" -> stringResource(R.string.toggle_state_on)
    "off" -> stringResource(R.string.toggle_state_off)
    null -> "—"
    // A value outside the documented vocabulary: readable rather than raw ("main_sub" → "Main sub").
    else -> app.beansontoast.tutti.protocol.bravia.TvSettingCatalog.readable(value)
}

/** A level slider that moves locally while dragging and sends once on release. */
@Composable
fun LevelSlider(state: TuttiUiState, feature: TheatreFeature, onLevel: (Int) -> Unit, modifier: Modifier = Modifier) {
    val kind = feature.kind as? FeatureKind.Level ?: return
    val haptics = rememberHaptics()
    val reason = barReason(state, feature)
    val current = state.bar.level(feature) ?: 0
    var dragging by remember(feature.key) { mutableStateOf<Float?>(null) }
    val shown = dragging ?: current.toFloat()
    val described = withHint(stringResource(featureLabel(feature)), explanation(feature)?.let { stringResource(it) })
    app.beansontoast.tutti.ui.common.LabeledSlider(
        label = stringResource(featureLabel(feature)),
        value = shown,
        valueRange = kind.min.toFloat()..kind.max.toFloat(),
        valueText = signed(shown.roundToInt()),
        onValueChange = {
            if (it.roundToInt() != shown.roundToInt()) haptics.tick()
            dragging = it
        },
        onValueChangeFinished = {
            dragging?.let { onLevel(it.roundToInt()) }
            dragging = null
        },
        steps = (kind.max - kind.min - 1).coerceAtLeast(0),
        reason = reason,
        contentDescription = described,
        modifier = modifier,
    )
}

/** "−2", "0", "+3" with a real minus sign. */
fun signed(value: Int): String = app.beansontoast.tutti.ui.common.signedLevel(value)
