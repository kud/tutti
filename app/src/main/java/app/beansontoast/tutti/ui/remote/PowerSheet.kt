package app.beansontoast.tutti.ui.remote

import androidx.annotation.DrawableRes
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.PowerTarget
import app.beansontoast.tutti.protocol.sleep.SleepFade
import app.beansontoast.tutti.protocol.sleep.SwitchOffAt
import app.beansontoast.tutti.sleep.GentleOffRow
import app.beansontoast.tutti.ui.common.PinnedHeader
import app.beansontoast.tutti.ui.common.TuttiSheet
import app.beansontoast.tutti.ui.common.downFill
import app.beansontoast.tutti.ui.common.downInk
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime
import java.util.Date

/** One row of the Power sheet: who it is for, and whether a tap turns that on ([on]) or off. */
data class PowerChoice(val target: PowerTarget, val on: Boolean)

/**
 * The long press on Power (Erwann, 2026-10-24): TV only, soundbar only, both, each stating what a
 * tap does from that device's own power. A device whose power is unknown (asleep and silent) is
 * offered "on", as the short press treats it. Both switches the TV and the bar together, from
 * the combined [powered]; the short press switches the TV alone ([shortPress]). Only devices that are set up are offered; Both only with the two.
 */
fun powerChoices(hasTv: Boolean, tvPowered: Boolean?, hasBar: Boolean, barPowered: Boolean?, powered: Boolean?): List<PowerChoice> = buildList {
    if (hasTv) add(PowerChoice(PowerTarget.TV, on = tvPowered != true))
    if (hasBar) add(PowerChoice(PowerTarget.BAR, on = barPowered != true))
    if (hasTv && hasBar) add(PowerChoice(PowerTarget.BOTH, on = powered != true))
}

/**
 * The TV's sleep timer row in the Power sheet: shown only when the TV lists an IRCC sleep key
 * (`Ircc.sleepTimerCode`, name unverified on the XR80), and [reason] says why a tap can't reach it
 * now (IP control down, the TV on standby). No state: Sony documents no getter for the timer, so
 * the TV's own screen shows the step each tap chose, never tutti.
 */
data class SleepTimerRow(val reason: String?)

/**
 * The sleep timer row, or null to hide it (no sleep key known). TV controls go down with their link
 * (design.md, State): this one rides IP control, so it is down unless REST answers, and a TV on
 * standby has no timer to set.
 */
fun sleepTimerRow(sleepCode: String?, restOnline: Boolean, tvPowered: Boolean?, downReason: String, standbyReason: String): SleepTimerRow? = when {
    sleepCode == null -> null
    !restOnline -> SleepTimerRow(downReason)
    tvPowered == false -> SleepTimerRow(standbyReason)
    else -> SleepTimerRow(null)
}

/**
 * "Screen off, sound on" in the Power sheet. [off] is true only when the TV
 * reports its power saving as `pictureOff`; unknown reads as lit, so the row offers to darken it,
 * and the way back is always one tap here or on a pin. Rides IP control like the sleep timer.
 */
data class ScreenOffRow(val off: Boolean, val reason: String?)

/** The screen-off row, or null when the TV doesn't list power saving (or IP control isn't set up). */
fun screenOffRow(ipControl: Boolean, supported: Boolean, loaded: Boolean, powerSaving: String?, restOnline: Boolean, tvPowered: Boolean?, downReason: String, standbyReason: String): ScreenOffRow? = when {
    !ipControl -> null
    loaded && !supported -> null
    !restOnline -> ScreenOffRow(off = false, reason = downReason)
    tvPowered == false -> ScreenOffRow(off = false, reason = standbyReason)
    else -> ScreenOffRow(off = powerSaving == "pictureOff", reason = null)
}

/**
 * Which device a Power is for, as a modal sheet (Erwann, 2026-10-24: « proposer une modale qui
 * propose quel device »): a sheet rather than a dialog because it is a choice among actions, like
 * every other picker here, and it lands under the thumb rather than mid-screen. Organised into
 * three light tiers (Erwann, 2026-12-27): compact device tiles at the top, a single grouped card
 * for screen-off and sleep timer, and a quiet gentle switch-off card below.
 */
@Composable
fun PowerSheet(
    choices: List<PowerChoice>,
    onChoose: (PowerChoice) -> Unit,
    onDismiss: () -> Unit,
    sleep: SleepTimerRow? = null,
    onSleep: () -> Unit = {},
    screen: ScreenOffRow? = null,
    onScreen: (off: Boolean) -> Unit = {},
    onPinScreen: ((off: Boolean) -> Unit)? = null,
    gentle: GentleOffRow? = null,
    now: Long = 0L,
    exactAllowed: Boolean = true,
    fadeVolume: Boolean = true,
    onFadeVolume: (Boolean) -> Unit = {},
    onGentle: (minutes: Int) -> Unit = {},
    onGentleAt: (endsAt: Long) -> Unit = {},
    onGentleCancel: () -> Unit = {},
    onAllowExact: (() -> Unit)? = null,
    /** Whether "End of episode" is offered ([app.beansontoast.tutti.protocol.sleep.EpisodeEnd.offered]). */
    episodeOffered: Boolean = false,
    onGentleEpisode: () -> Unit = {},
) {
    val solo = choices.none { it.target == PowerTarget.BAR }
    val scheme = MaterialTheme.colorScheme
    TuttiSheet(onDismissRequest = onDismiss) {
        val scroll = rememberScrollState()
        PinnedHeader(
            scrolled = scroll.canScrollBackward,
            modifier = Modifier.fillMaxWidth(),
            header = {
                Text(
                    stringResource(R.string.power_sheet_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() }.padding(start = 20.dp, end = 20.dp, bottom = 14.dp),
                )
            },
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .verticalScroll(scroll)
                    .padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Tier 1: immediate power controls, side by side when multiple devices exist so the
                // sheet stays light and scannable instead of stacking heavy full-width cards.
                if (choices.size > 1) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        for (choice in choices) {
                            val icon = when (choice.target) {
                                PowerTarget.TV -> R.drawable.ic_tv
                                PowerTarget.BAR -> R.drawable.ic_speaker
                                PowerTarget.BOTH -> R.drawable.ic_power
                            }
                            val tileName = when (choice.target) {
                                PowerTarget.TV -> stringResource(R.string.power_tile_tv)
                                PowerTarget.BAR -> stringResource(R.string.power_tile_bar)
                                PowerTarget.BOTH -> stringResource(R.string.power_sheet_both)
                            }
                            val fullName = when (choice.target) {
                                PowerTarget.TV -> stringResource(R.string.power_sheet_tv)
                                PowerTarget.BAR -> stringResource(R.string.power_sheet_bar)
                                PowerTarget.BOTH -> stringResource(R.string.power_sheet_both)
                            }
                            val shortAction = stringResource(
                                if (choice.on) R.string.power_sheet_turn_on else R.string.power_sheet_turn_off,
                            )
                            val fullAction = stringResource(
                                when {
                                    choice.target == PowerTarget.BOTH && choice.on -> R.string.power_sheet_turn_on_both
                                    choice.target == PowerTarget.BOTH -> R.string.power_sheet_turn_off_both
                                    choice.on -> R.string.power_sheet_turn_on
                                    else -> R.string.power_sheet_turn_off
                                },
                            )
                            PowerTile(
                                icon = icon,
                                title = tileName,
                                action = shortAction,
                                talkBackLabel = "$fullName, $fullAction",
                                clickLabel = fullAction,
                                currentlyOn = !choice.on,
                                modifier = Modifier.weight(1f),
                                onClick = { onChoose(choice) },
                            )
                        }
                    }
                } else if (choices.size == 1) {
                    val choice = choices.first()
                    val (icon, name) = when (choice.target) {
                        PowerTarget.TV -> R.drawable.ic_tv to stringResource(if (solo) R.string.power_sheet_tv_solo else R.string.power_sheet_tv)
                        PowerTarget.BAR -> R.drawable.ic_speaker to stringResource(R.string.power_sheet_bar)
                        PowerTarget.BOTH -> R.drawable.ic_power to stringResource(R.string.power_sheet_both)
                    }
                    val action = stringResource(if (choice.on) R.string.power_sheet_turn_on else R.string.power_sheet_turn_off)
                    GroupedSheetCard {
                        SheetGroupRow(
                            icon = icon,
                            title = name,
                            detail = action,
                            accentedIcon = !choice.on,
                            onClick = { onChoose(choice) },
                        )
                    }
                }

                // Tier 2: Display & TV timer in one quiet grouped card with a hairline divider.
                // Screen off stays open so the next tap brings the picture back; long press pins it.
                // Sleep timer stays open so each tap advances the TV's own step.
                if (screen != null || sleep != null) {
                    GroupedSheetCard {
                        if (screen != null) {
                            val wantOff = !screen.off
                            val title = stringResource(if (wantOff) R.string.screen_off_title else R.string.screen_off_back)
                            val detail = screen.reason ?: stringResource(if (wantOff) R.string.screen_off_detail else R.string.screen_off_back_detail)
                            SheetGroupRow(
                                icon = if (wantOff) R.drawable.ic_visibility_off else R.drawable.ic_tv,
                                title = title,
                                detail = detail,
                                enabled = screen.reason == null,
                                down = screen.reason != null,
                                accentedIcon = screen.off && screen.reason == null,
                                onLongClickLabel = stringResource(R.string.screen_off_pin),
                                onLongClick = onPinScreen?.let { pin -> { pin(wantOff) } },
                                onClick = { onScreen(wantOff) },
                            )
                        }
                        if (screen != null && sleep != null) {
                            HorizontalDivider(
                                modifier = Modifier.padding(start = 52.dp, end = 16.dp),
                                thickness = 0.5.dp,
                                color = scheme.outlineVariant.copy(alpha = 0.45f),
                            )
                        }
                        if (sleep != null) {
                            val detail = sleep.reason ?: stringResource(R.string.power_sleep_detail)
                            SheetGroupRow(
                                icon = R.drawable.ic_bedtime,
                                title = stringResource(R.string.power_sleep),
                                detail = detail,
                                enabled = sleep.reason == null,
                                down = sleep.reason != null,
                                onClick = onSleep,
                            )
                        }
                    }
                }

                // Tier 3: Gentle switch-off timer in a calm surface card with light duration chips.
                if (gentle != null) {
                    GentleOff(
                        row = gentle,
                        now = now,
                        exactAllowed = exactAllowed,
                        fadeVolume = fadeVolume,
                        onFadeVolume = onFadeVolume,
                        onStart = onGentle,
                        onStartAt = onGentleAt,
                        onCancel = onGentleCancel,
                        onAllowExact = onAllowExact,
                        episodeOffered = episodeOffered,
                        onStartEpisode = onGentleEpisode,
                    )
                }
            }
        }
    }
}

/** One light vertical power tile for the top row (TV / Soundbar / Both). */
@Composable
private fun PowerTile(
    @DrawableRes icon: Int,
    title: String,
    action: String,
    talkBackLabel: String,
    clickLabel: String,
    currentlyOn: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(18.dp)
    val iconTint = if (currentlyOn) scheme.primary else scheme.onSurfaceVariant
    Column(
        modifier
            .clip(shape)
            .background(scheme.surfaceContainerHigh)
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.35f), shape)
            .clickable(
                role = Role.Button,
                onClickLabel = clickLabel,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) { contentDescription = talkBackLabel }
            .padding(horizontal = 10.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            color = scheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        Text(
            action,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
    }
}

/** One quiet grouped surface card for related sheet rows. */
@Composable
private fun GroupedSheetCard(
    modifier: Modifier = Modifier,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    app.beansontoast.tutti.ui.common.TonalCard(modifier = modifier, content = content)
}

/** A slim, clean row inside [GroupedSheetCard] without a heavy square icon badge. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SheetGroupRow(
    @DrawableRes icon: Int,
    title: String,
    detail: String,
    enabled: Boolean = true,
    down: Boolean = false,
    accentedIcon: Boolean = false,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val iconTint = (if (accentedIcon) scheme.primary else scheme.onSurfaceVariant).let { if (down) downInk(it) else it }
    val titleColor = scheme.onSurface.let { if (down) downInk(it) else it }
    val detailColor = scheme.onSurfaceVariant.let { if (down) downInk(it) else it }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(
                if (enabled || down) {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = detail,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painterResource(icon),
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = titleColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = detailColor, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Time left for the running line and the card: "12 min", or "9 h 50" once an hour or more. */
@Composable
internal fun gentleOffSpan(now: Long, endsAt: Long): String {
    val (hours, minutes) = SwitchOffAt.hoursAndMinutesLeft(now, endsAt)
    return if (hours == 0) stringResource(R.string.gentle_off_minutes, minutes) else stringResource(R.string.gentle_off_span_hours, hours, minutes)
}

/** Whether the end is on a later day than [now] on the phone's clock: the line then says "tomorrow". */
internal fun gentleOffTomorrow(now: Long, endsAt: Long): Boolean =
    SwitchOffAt.isTomorrow(Instant.ofEpochMilli(now), Instant.ofEpochMilli(endsAt), ZoneId.systemDefault())

/**
 * The gentle switch-off timer: durations and "At an exact time…", or, while one runs, its end time
 * and time left, a tap cancelling it. "At an exact time…" opens a themed Material 3 time picker
 * (24-hour when the phone is) with a live preview of when the fade begins; a time closer than the
 * fade is refused inline. Without exact alarms it says, in words, that it may switch off a few
 * minutes late, and offers the system page that allows exact timing.
 */
@Composable
private fun GentleOff(
    row: GentleOffRow,
    now: Long,
    exactAllowed: Boolean,
    fadeVolume: Boolean,
    onFadeVolume: (Boolean) -> Unit,
    onStart: (Int) -> Unit,
    onStartAt: (Long) -> Unit,
    onCancel: () -> Unit,
    onAllowExact: (() -> Unit)?,
    episodeOffered: Boolean,
    onStartEpisode: () -> Unit,
) {
    val context = LocalContext.current
    val scheme = MaterialTheme.colorScheme
    val running = row.running
    if (running?.episode == true) {
        // The end moves with the episode, so its time is "about"; the row says what it follows.
        val at = android.text.format.DateFormat.getTimeFormat(context).format(Date(running.endsAt))
        val left = stringResource(R.string.gentle_off_episode_left, at, gentleOffSpan(now, running.endsAt))
        GroupedSheetCard {
            SheetGroupRow(
                icon = R.drawable.ic_bedtime,
                title = stringResource(R.string.gentle_off_episode_running),
                detail = if (running.exact) left else left + "\n" + stringResource(R.string.gentle_off_late),
                accentedIcon = true,
                onClick = onCancel,
            )
        }
        return
    }
    if (running != null) {
        val at = android.text.format.DateFormat.getTimeFormat(context).format(Date(running.endsAt))
        val left = stringResource(R.string.gentle_off_left, gentleOffSpan(now, running.endsAt))
        GroupedSheetCard {
            SheetGroupRow(
                icon = R.drawable.ic_bedtime,
                title = stringResource(if (gentleOffTomorrow(now, running.endsAt)) R.string.gentle_off_at_tomorrow else R.string.gentle_off_at, at),
                detail = if (running.exact) left else left + "\n" + stringResource(R.string.gentle_off_late),
                accentedIcon = true,
                onClick = onCancel,
            )
        }
        return
    }
    if (row.reason != null) {
        GroupedSheetCard {
            SheetGroupRow(
                icon = R.drawable.ic_bedtime,
                title = stringResource(R.string.gentle_off_title),
                detail = row.reason,
                enabled = false,
                down = true,
                onClick = {},
            )
        }
        return
    }
    var pickingTime by remember { mutableStateOf(false) }
    val cardShape = RoundedCornerShape(20.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(cardShape)
            .background(scheme.surfaceContainerHigh.copy(alpha = 0.72f))
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.35f), cardShape)
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 6.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(
            Modifier.semantics(mergeDescendants = true) { heading() },
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    painterResource(R.drawable.ic_bedtime),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(stringResource(R.string.gentle_off_title), style = MaterialTheme.typography.titleSmall, color = scheme.onSurface)
            }
            Text(
                stringResource(if (fadeVolume) R.string.gentle_off_detail else R.string.gentle_off_detail_no_fade),
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        // Offered only while Cast reports an item with a known duration (Erwann, 2026-11-12:
        // « Éteindre à la fin de l'épisode »), first since it is the one that knows the end.
        if (episodeOffered) {
            GentleChip(
                text = stringResource(R.string.gentle_off_episode),
                label = stringResource(if (fadeVolume) R.string.gentle_off_episode_label else R.string.gentle_off_episode_label_no_fade),
                accented = true,
                modifier = Modifier.fillMaxWidth(),
                onClick = onStartEpisode,
            )
        }
        // Two balanced rows of three durations in quiet neutral pills so labels breathe without loud fills.
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            for (durations in SleepFade.DURATIONS_MIN.chunked(GENTLE_PER_ROW)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (minutes in durations) {
                        val label = stringResource(R.string.gentle_off_minutes_label, minutes)
                        GentleChip(
                            text = stringResource(R.string.gentle_off_minutes, minutes),
                            label = label,
                            modifier = Modifier.weight(1f),
                        ) { onStart(minutes) }
                    }
                }
            }
        }
        HorizontalDivider(
            modifier = Modifier.padding(top = 2.dp),
            thickness = 0.5.dp,
            color = scheme.outlineVariant.copy(alpha = 0.45f),
        )
        val timeLabel = stringResource(R.string.gentle_off_at_time_label)
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .clickable(
                    role = Role.Button,
                    onClickLabel = timeLabel,
                    onClick = { pickingTime = true },
                )
                .semantics(mergeDescendants = true) { contentDescription = timeLabel }
                .heightIn(min = 44.dp)
                .padding(horizontal = 4.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painterResource(R.drawable.ic_timer),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(10.dp))
            Text(
                stringResource(R.string.gentle_off_at_time),
                style = MaterialTheme.typography.labelLarge,
                color = scheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Icon(
                painterResource(R.drawable.ic_chevron_right),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(18.dp),
            )
        }
        HorizontalDivider(
            thickness = 0.5.dp,
            color = scheme.outlineVariant.copy(alpha = 0.45f),
        )
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .toggleable(
                    value = fadeVolume,
                    role = Role.Switch,
                    onValueChange = onFadeVolume,
                )
                .heightIn(min = 44.dp)
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                stringResource(R.string.gentle_off_fade_toggle),
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            Spacer(Modifier.width(12.dp))
            Switch(
                checked = fadeVolume,
                onCheckedChange = null,
                thumbContent = if (fadeVolume) {
                    { Icon(painterResource(R.drawable.ic_check), contentDescription = null, modifier = Modifier.size(SwitchDefaults.IconSize)) }
                } else {
                    null
                },
            )
        }
        if (!exactAllowed) {
            Row(
                Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    stringResource(R.string.gentle_off_late),
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f).padding(start = 4.dp),
                )
                if (onAllowExact != null) TextButton(onClick = onAllowExact) { Text(stringResource(R.string.gentle_off_allow)) }
            }
        }
    }
    if (pickingTime) {
        ExactTimeDialog(
            nowMs = if (now > 0L) now else System.currentTimeMillis(),
            fadeVolume = fadeVolume,
            onConfirm = { endsAt ->
                pickingTime = false
                onStartAt(endsAt)
            },
            onDismiss = { pickingTime = false },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ExactTimeDialog(
    nowMs: Long,
    fadeVolume: Boolean,
    onConfirm: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val zone = ZoneId.systemDefault()
    val defaultTime = remember {
        val soon = ZonedDateTime.now(zone).plusMinutes(30)
        soon.plusMinutes(((5 - soon.minute % 5) % 5).toLong())
    }
    val pickerState = rememberTimePickerState(
        initialHour = defaultTime.hour,
        initialMinute = defaultTime.minute,
        is24Hour = android.text.format.DateFormat.is24HourFormat(context),
    )
    val evalNow = maxOf(nowMs, System.currentTimeMillis())
    val plan = SwitchOffAt.plan(Instant.ofEpochMilli(evalNow), LocalTime.of(pickerState.hour, pickerState.minute), zone)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.gentle_off_picker_title)) },
        text = {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                TimePicker(state = pickerState)
                when (plan) {
                    is SwitchOffAt.Plan.Start -> {
                        val span = gentleOffSpan(evalNow, plan.endsAt)
                        val preview = if (fadeVolume) {
                            val fadeAt = android.text.format.DateFormat.getTimeFormat(context).format(Date(SleepFade.fadeStartsAt(plan.endsAt)))
                            stringResource(if (plan.tomorrow) R.string.gentle_off_picker_preview_tomorrow else R.string.gentle_off_picker_preview, span, fadeAt)
                        } else {
                            stringResource(if (plan.tomorrow) R.string.gentle_off_picker_preview_tomorrow_no_fade else R.string.gentle_off_picker_preview_no_fade, span)
                        }
                        Text(
                            preview,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    is SwitchOffAt.Plan.Refused -> {
                        Text(
                            stringResource(R.string.gentle_off_too_soon),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = plan is SwitchOffAt.Plan.Start,
                onClick = {
                    val fresh = SwitchOffAt.plan(Instant.now(), LocalTime.of(pickerState.hour, pickerState.minute), zone)
                    if (fresh is SwitchOffAt.Plan.Start) onConfirm(fresh.endsAt)
                },
            ) {
                Text(stringResource(R.string.gentle_off_picker_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.gentle_off_cancel))
            }
        },
    )
}

private const val GENTLE_PER_ROW = 3

@Composable
private fun GentleChip(
    text: String,
    label: String,
    modifier: Modifier = Modifier,
    accented: Boolean = false,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(14.dp)
    val bg = if (accented) scheme.secondaryContainer else scheme.surfaceContainerHighest
    val fg = if (accented) scheme.onSecondaryContainer else scheme.onSurface
    Box(
        modifier
            .heightIn(min = 44.dp)
            .clip(shape)
            .background(bg)
            .then(
                if (accented) Modifier else Modifier.border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.45f), shape),
            )
            .clickable(
                role = Role.Button,
                onClickLabel = label,
                onClick = onClick,
            )
            .semantics(mergeDescendants = true) { contentDescription = label }
            .padding(horizontal = 8.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun PowerRow(
    @DrawableRes icon: Int,
    name: String,
    action: String,
    enabled: Boolean = true,
    down: Boolean = false,
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
) {
    val rowBg = MaterialTheme.colorScheme.surfaceContainerHigh.let { if (down) downFill(it) else it }
    val iconBg = MaterialTheme.colorScheme.secondaryContainer.let { if (down) downFill(it) else it }
    val iconTint = MaterialTheme.colorScheme.onSecondaryContainer.let { if (down) downInk(it) else it }
    val titleColor = MaterialTheme.colorScheme.onSurface.let { if (down) downInk(it) else it }
    val detailColor = MaterialTheme.colorScheme.onSurfaceVariant.let { if (down) downInk(it) else it }
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            // Down wears the remote's solid quieter dress (design.md › Visual › Down).
            .background(rowBg, RoundedCornerShape(16.dp))
            .then(
                if (enabled || down) {
                    Modifier.combinedClickable(
                        enabled = enabled,
                        role = Role.Button,
                        onClickLabel = action,
                        onLongClickLabel = onLongClickLabel,
                        onLongClick = onLongClick,
                        onClick = onClick,
                    )
                } else {
                    Modifier.semantics(mergeDescendants = true) {}
                },
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(40.dp).background(iconBg, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(icon),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(22.dp),
            )
        }
        Spacer(Modifier.width(16.dp))
        Column(Modifier.weight(1f)) {
            Text(name, style = MaterialTheme.typography.titleMedium, color = titleColor, maxLines = 1)
            Text(action, style = MaterialTheme.typography.bodyMedium, color = detailColor, maxLines = 2)
        }
    }
}
