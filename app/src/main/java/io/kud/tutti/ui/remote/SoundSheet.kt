package io.kud.tutti.ui.remote

import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableIntStateOf
import io.kud.tutti.ui.motion.rememberWaiting
import kotlinx.coroutines.delay
import androidx.compose.animation.core.snap
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import io.kud.tutti.ui.motion.refusalShake
import io.kud.tutti.ui.motion.rememberRefusalShake
import io.kud.tutti.ui.motion.RefusalShake
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.res.painterResource
import io.kud.tutti.ui.common.LocalReducedMotion
import io.kud.tutti.ui.common.PressStyle
import io.kud.tutti.ui.common.barValueLabel
import io.kud.tutti.ui.common.rememberFeedback
import io.kud.tutti.ui.common.rememberPress
import io.kud.tutti.ui.common.rememberTuttiIndication
import io.kud.tutti.ui.motion.Motion
import io.kud.tutti.ui.motion.snappyOrFade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.kud.tutti.R
import io.kud.tutti.platform.data.Devices
import io.kud.tutti.ui.common.rememberGestureHint
import io.kud.tutti.ui.common.GestureHintBubble
import io.kud.tutti.ui.common.SEGMENTED_PILL_SHAPE
import io.kud.tutti.ui.common.SegmentedOption
import io.kud.tutti.ui.common.SegmentedTrack
import io.kud.tutti.ui.common.holdForMenu
import io.kud.tutti.platform.data.DockAction
import io.kud.tutti.controller.TuttiController
import io.kud.tutti.controller.TuttiUiState
import io.kud.tutti.protocol.theatre.FeatureKind
import io.kud.tutti.protocol.theatre.TheatreFeature
import io.kud.tutti.ui.common.PinnedHeader
import io.kud.tutti.ui.common.barIcon
import io.kud.tutti.ui.common.belowStatusBar
import io.kud.tutti.ui.common.featureLabel
import io.kud.tutti.ui.common.openBraviaConnect
import io.kud.tutti.ui.common.rememberHaptics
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
    if (!state.bar.connected) return barReason(state, TheatreFeature.SOUND_FIELD).orEmpty()
    val on = listOf(TheatreFeature.SOUND_FIELD, TheatreFeature.VOICE, TheatreFeature.NIGHT, TheatreFeature.SPATIAL_360, TheatreFeature.AUTO_VOLUME)
        .filter { state.bar.isOn(it) == true }
        .map { stringResource(featureLabel(it)) }
    // The bar on its own names its source first ("Bluetooth · Night"): it is what's playing.
    val source = barAlone(state)?.let { barValueLabel(TheatreFeature.INPUT, it.input) }
    if (source != null) return (listOf(source) + on).joinToString(" · ")
    return if (on.isEmpty()) stringResource(R.string.sound_summary_plain) else on.joinToString(" · ")
}

/**
 * The "Son" sheet: large toggles (sound field, voice, night, DRC, auto volume, IMAX,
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
                val scheme = MaterialTheme.colorScheme
                val levelsShape = RoundedCornerShape(20.dp)
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .clip(levelsShape)
                        .background(scheme.surfaceContainerHigh)
                        .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.35f), levelsShape)
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                ) {
                    for (feature in layout.levels) {
                        LevelSlider(state, feature, onLevel = { controller.setBarLevel(feature, it) })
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
    val reason = status.reason
    val on = status.on
    val failed = status.failed
    val shake = status.shake
    val stateLine = status.stateLine
    val active = on && reason == null
    val scheme = MaterialTheme.colorScheme
    // Calm dark-room tonal cards echoing PowerSheet: soft accent tint + hairline accent border +
    // bright icon & filled check mark when on, instead of blinding full-saturation slabs.
    val activeSurface = lerp(scheme.surfaceContainerHigh, scheme.primary, 0.14f)
    val container by animateColorAsState(if (active) activeSurface else scheme.surfaceContainerHigh, snappyOrFade(), label = "tile")
    val borderColor by animateColorAsState(
        if (active) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant.copy(alpha = 0.35f),
        snappyOrFade(),
        label = "tileBorder",
    )
    val iconColor by animateColorAsState(if (active) scheme.primary else scheme.onSurfaceVariant, snappyOrFade(), label = "tileIcon")
    val labelColor = scheme.onSurface
    val stateColor = when {
        reason != null -> scheme.onSurfaceVariant
        failed -> scheme.error
        active -> scheme.primary
        else -> scheme.onSurfaceVariant
    }
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPress(interaction, PressStyle.TILE)
    val feedback = rememberFeedback()
    val reduced = LocalReducedMotion.current
    val corner by animateDpAsState(if (active) 16.dp else 20.dp, if (reduced) snap() else Motion.snappy(), label = "corner")
    val tileShape = RoundedCornerShape(corner)
    val name = stringResource(featureLabel(feature))
    val hint = explanation(feature)?.let { stringResource(it) }
    Column(
        modifier
            .heightIn(min = 76.dp)
            .refusalShake(shake)
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(tileShape)
            .background(container)
            .border(if (active) 1.dp else 0.5.dp, borderColor, tileShape)
            // Long press pins it; refused like the tap while the bar is out of reach.
            .holdForMenu(stringResource(R.string.pin_to_dock), TILE_SHAPE, enabled = reason == null, onRefused = feedback::bump) { onPin(name) }
            // A disabled tile still answers: a bump, and its reason stays in view (design.md: never hidden).
            .clickable(
                interactionSource = interaction,
                indication = rememberTuttiIndication(tileShape, layerColor = labelColor),
                role = Role.Switch,
                onClick = { if (reason == null) onTap() else feedback.bump() },
            )
            // TalkBack: the name, its state (or why it's greyed), then what it does, as its section's "?" says it.
            .semantics { contentDescription = withHint("$name, $stateLine", hint) }
            .alpha(if (reason == null) 1f else 0.6f)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // The glyph (recognition, never state) and the mark (state) share the top line, at opposite
        // corners, so the name below has the tile's whole width and never wraps at 390 dp.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(barIcon(feature.key)), contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            TileMark(
                on = on,
                locked = reason != null,
                pending = status.spinner,
                color = if (active) scheme.primary else scheme.outline,
                onColor = scheme.onPrimary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
        )
        if (failed && reason == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = stateColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stringResource(R.string.sound_tile_failed), style = MaterialTheme.typography.bodySmall, color = stateColor, maxLines = 2)
            }
        } else {
            Text(
                text = reason ?: stringResource(if (on) R.string.toggle_state_on else R.string.toggle_state_off),
                style = MaterialTheme.typography.bodySmall,
                color = stateColor,
                maxLines = 2,
            )
        }
    }
}

/**
 * Top right of a tile: an empty ring (off), a filled check (on), a lock in a dashed ring
 * (unavailable). While the bar is slow to confirm, a thin arc turns round it (static under
 * reduced motion: a status, not decoration).
 */
@Composable
private fun TileMark(on: Boolean, locked: Boolean, pending: Boolean, color: Color, onColor: Color) {
    val dashed = MaterialTheme.colorScheme.outline
    Box(
        Modifier
            .size(20.dp)
            .drawBehind {
                val width = 1.5.dp.toPx()
                val radius = size.minDimension / 2f - width / 2f
                when {
                    locked -> drawCircle(dashed, radius, style = Stroke(width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
                    on -> drawCircle(color)
                    else -> drawCircle(color, radius, style = Stroke(width))
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        when {
            locked -> Icon(painterResource(R.drawable.ic_lock), contentDescription = null, tint = dashed, modifier = Modifier.size(12.dp))
            on -> Icon(painterResource(R.drawable.ic_check), contentDescription = null, tint = onColor, modifier = Modifier.size(14.dp))
        }
        if (pending) {
            val arc = Modifier.requiredSize(28.dp)
            if (LocalReducedMotion.current) {
                CircularProgressIndicator(progress = { 0.75f }, modifier = arc, color = color, strokeWidth = 1.5.dp, trackColor = Color.Transparent)
            } else {
                CircularProgressIndicator(modifier = arc, color = color, strokeWidth = 1.5.dp, trackColor = Color.Transparent)
            }
        }
    }
}

private val TILE_SHAPE = RoundedCornerShape(24.dp)

/** How long a refused tile says so. */
private const val FAILED_MS = 3_000L

@Composable
fun choiceLabel(value: String?): String = when (value) {
    "auto" -> stringResource(R.string.state_auto)
    "on" -> stringResource(R.string.toggle_state_on)
    "off" -> stringResource(R.string.toggle_state_off)
    null -> "—"
    // A value outside the documented vocabulary: readable rather than raw ("main_sub" → "Main sub").
    else -> io.kud.tutti.protocol.bravia.TvSettingCatalog.readable(value)
}

/** A level slider that moves locally while dragging and sends once on release. */
@Composable
fun LevelSlider(state: TuttiUiState, feature: TheatreFeature, onLevel: (Int) -> Unit, modifier: Modifier = Modifier) {
    val kind = feature.kind as? FeatureKind.Level ?: return
    val haptics = rememberHaptics()
    val reason = barReason(state, feature)
    val current = state.bar.level(feature) ?: 0
    var dragging by remember { mutableStateOf<Float?>(null) }
    val shown = dragging ?: current.toFloat()
    val described = withHint(stringResource(featureLabel(feature)), explanation(feature)?.let { stringResource(it) })
    Column(modifier.fillMaxWidth().padding(top = 12.dp).alpha(if (reason == null) 1f else 0.6f)) {
        // Label and value differ in size: one baseline, and a long reason ellipsises instead of wrapping.
        Row(Modifier.fillMaxWidth()) {
            Text(
                stringResource(featureLabel(feature)),
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.alignByBaseline().weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Text(
                reason ?: signed(shown.roundToInt()),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.alignByBaseline(),
            )
        }
        Slider(
            value = shown,
            onValueChange = {
                if (it.roundToInt() != shown.roundToInt()) haptics.tick()
                dragging = it
            },
            onValueChangeFinished = {
                dragging?.let { onLevel(it.roundToInt()) }
                dragging = null
            },
            valueRange = kind.min.toFloat()..kind.max.toFloat(),
            steps = (kind.max - kind.min - 1).coerceAtLeast(0),
            enabled = reason == null,
            modifier = Modifier.semantics { contentDescription = described },
        )
    }
}

/** "−2", "0", "+3" with a real minus sign. */
fun signed(value: Int): String = when {
    value > 0 -> "+$value"
    value < 0 -> "−${-value}"
    else -> "0"
}
