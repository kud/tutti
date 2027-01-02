package app.beansontoast.tutti.ui.remote

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.protocol.update.AppVersion
import app.beansontoast.tutti.ui.common.TuttiMenu

/**
 * The remote's top bar, one layout at every width (Erwann, 2026-10-25: « les étoiles aussi dans le
 * menu », « le menu à côté du connecteur BRAVIA pour laisser de la place entre le bouton power »,
 * « les dots verticaux »): the system chip, the "⋮" right against it holding Scenes, Edit dock, Settings and
 * Gestures, then [POWER_GAP_DP] of nothing, then Power at the far edge. With one icon left between
 * chip and Power there is nothing to fold any more, so wide screens wear the same bar: a
 * second layout would only bring back an icon beside Power, which is what the gap is there to stop.
 *
 * Measured, not a device type: the bar's fixed parts are its padding (16 + 12 dp), the 4 dp gap
 * after the chip, the 48 dp menu button, the gap and the 52 dp power button.
 */
const val CHIP_MIN_DP = 192

/** Empty room between the menu's 48 dp target and Power's, so a thumb aimed at one can't land on the other. */
const val POWER_GAP_DP = 24
private const val BAR_FIXED_DP = 16 + 12 + 4 + 48 + POWER_GAP_DP + 52

/** The chip's width in dp on a bar [barWidthDp] wide. */
fun chipWidthDp(barWidthDp: Int): Int = barWidthDp - BAR_FIXED_DP

/**
 * The bar's "⋮": one icon button, heard as "More options", opening text rows, Scenes, Edit dock,
 * Settings then Gestures (led by Apps and Keys for whichever no dock pin opens: [onApps], [onKeys]), each with its icon and at least 48 dp tall. A tap runs the row and closes
 * the menu. Edit dock opens the layout editor, the dock's one way in now its "+ Add" slots are gone
 * (Erwann, 2026-10-25).
 */
/**
 * A newer build (docs/design.md, "Updates"; 2026-10-28): [update] puts "Update to version x"
 * first in the menu, which installs in one tap ([onUpdate]); with [notice] the ⋮ also wears a dot,
 * and TalkBack hears "More options, update available". The dot is a shape in a fixed place and its
 * words are one tap away, so it never rests on colour; "Later" in the sheet takes it off.
 */
@Composable
fun TopBarOverflow(
    onScenes: () -> Unit,
    onEditDock: () -> Unit,
    onSettings: () -> Unit,
    onGestures: () -> Unit,
    update: AppVersion? = null,
    notice: Boolean = false,
    onUpdate: () -> Unit = {},
    onApps: (() -> Unit)? = null,
    onKeys: (() -> Unit)? = null,
    /** The remote's keys that open something of tutti's, while no pin holds them (the row until 2026-10-29). */
    onMic: (() -> Unit)? = null,
    onKeyboard: (() -> Unit)? = null,
    onInput: (() -> Unit)? = null,
) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Box {
                Icon(
                    painterResource(R.drawable.ic_more_vert),
                    contentDescription = stringResource(if (notice && update != null) R.string.action_more_update else R.string.action_more),
                )
                if (notice && update != null) UpdateDot(Modifier.align(Alignment.TopEnd).offset(x = 3.dp, y = (-1).dp))
            }
        }
        TuttiMenu(expanded = open, onDismissRequest = { open = false }) {
            if (update != null) {
                DropdownMenuItem(
                    text = { Text(stringResource(R.string.update_menu_row, update.toString())) },
                    leadingIcon = { Icon(painterResource(R.drawable.ic_download), contentDescription = null) },
                    trailingIcon = if (notice) {
                        { UpdateDot() }
                    } else {
                        null
                    },
                    onClick = {
                        open = false
                        onUpdate()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            // Apps, Keys, the mic, the keyboard and the input chooser, while no pin opens them: what
            // only a door or the old row reached is never out of reach.
            listOfNotNull(
                onApps?.let { Triple(R.string.dock_apps, R.drawable.ic_apps, it) },
                onKeys?.let { Triple(R.string.dock_keys, R.drawable.ic_dialpad, it) },
                onMic?.let { Triple(R.string.row_voice, R.drawable.ic_mic, it) },
                onKeyboard?.let { Triple(R.string.action_keyboard, R.drawable.ic_keyboard, it) },
                onInput?.let { Triple(R.string.row_input, R.drawable.ic_input, it) },
            ).forEach { (label, icon, run) ->
                DropdownMenuItem(
                    text = { Text(stringResource(label)) },
                    leadingIcon = { Icon(painterResource(icon), contentDescription = null) },
                    onClick = {
                        open = false
                        run()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                )
            }
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_scenes)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_scene), contentDescription = null) },
                onClick = {
                    open = false
                    onScenes()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_edit_dock)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_edit), contentDescription = null) },
                onClick = {
                    open = false
                    onEditDock()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            DropdownMenuItem(
                text = { Text(stringResource(R.string.gestures_open)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_help), contentDescription = null) },
                onClick = {
                    open = false
                    onGestures()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
            androidx.compose.material3.HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            DropdownMenuItem(
                text = { Text(stringResource(R.string.action_settings)) },
                leadingIcon = { Icon(painterResource(R.drawable.ic_settings), contentDescription = null) },
                onClick = {
                    open = false
                    onSettings()
                },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

/** The update's dot: an 8 dp disc in onSurface, never the accent, cut out of what is under it by a ring of the surface. */
@Composable
private fun UpdateDot(modifier: Modifier = Modifier) {
    val dot = MaterialTheme.colorScheme.onSurface
    val cutout = MaterialTheme.colorScheme.background
    Box(
        modifier.size(12.dp).drawBehind {
            drawCircle(cutout, 6.dp.toPx())
            drawCircle(dot, 4.dp.toPx())
        },
    )
}

/**
 * Whether Power wears the switch-off clock badge: shown whenever a gentle switch-off countdown is
 * running, stepping aside only while the waking progress ring wraps the key.
 */
fun powerTimerBadgeShown(timerRunning: Boolean, waking: Boolean): Boolean = timerRunning && !waking

/**
 * TalkBack's state description for Power: joins its on/off state and any running switch-off timer
 * ("On, Off at 23:40"), keeping neither word when both are absent.
 */
fun powerStateDescription(poweredLabel: String?, timerLabel: String?): String? =
    listOfNotNull(poweredLabel, timerLabel).joinToString(", ").ifEmpty { null }

/**
 * A crisp clock perched on Power's bottom-end corner whenever a switch-off countdown is running
 * (Erwann, 2026-12-27): a solid clock face in `onSurface` cut out from the key by a ring of
 * [cutout], never colour alone, silent to TalkBack because Power states the timer in words.
 */
@Composable
fun PowerTimerBadge(
    modifier: Modifier = Modifier,
    cutout: Color = MaterialTheme.colorScheme.background,
    size: Dp = 22.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clearAndSetSemantics {}
            .clip(CircleShape)
            .background(cutout),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            painterResource(R.drawable.ic_clock),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.size(size - 2.dp),
        )
    }
}

