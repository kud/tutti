package app.beansontoast.tutti.ui.remote

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.data.RowButton
import app.beansontoast.tutti.platform.data.SecondaryButton
import app.beansontoast.tutti.protocol.atv.V2Key
import app.beansontoast.tutti.ui.common.Haptics
import app.beansontoast.tutti.ui.common.LocalMessages
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.common.TonalRoundButton
import app.beansontoast.tutti.ui.common.actionLabel

/** The icon a row button wears, in the row and in the edit mode's "add" chips. */
@DrawableRes
fun rowButtonIcon(button: RowButton, muted: Boolean = false): Int = when (button) {
    RowButton.BACK -> R.drawable.ic_tv_back
    RowButton.HOME -> R.drawable.ic_home
    RowButton.PLAY -> R.drawable.ic_play_pause
    RowButton.VOICE -> R.drawable.ic_mic
    RowButton.KEYBOARD -> R.drawable.ic_keyboard
    RowButton.MUTE -> if (muted) R.drawable.ic_volume_off else R.drawable.ic_volume_up
    RowButton.INFO -> R.drawable.ic_info
    RowButton.CAPTIONS -> R.drawable.ic_subtitles
    RowButton.INPUT -> R.drawable.ic_input
    RowButton.GUIDE -> R.drawable.ic_guide
    RowButton.TV_SETTINGS -> R.drawable.ic_tune
}

/** Its name, for TalkBack and the chips. */
@Composable
fun rowButtonLabel(button: RowButton): String = stringResource(
    when (button) {
        RowButton.BACK -> R.string.action_back
        RowButton.HOME -> R.string.action_home
        RowButton.PLAY -> R.string.action_play_pause
        RowButton.VOICE -> R.string.row_voice
        RowButton.KEYBOARD -> R.string.action_keyboard
        RowButton.MUTE -> R.string.action_mute
        RowButton.INFO -> R.string.row_info
        RowButton.CAPTIONS -> R.string.row_captions
        RowButton.INPUT -> R.string.row_input
        RowButton.GUIDE -> R.string.row_guide
        RowButton.TV_SETTINGS -> R.string.row_tv_settings
    },
)

/** The four that take a long-press action of his own. */
private fun RowButton.secondary(): SecondaryButton? = when (this) {
    RowButton.BACK -> SecondaryButton.BACK
    RowButton.HOME -> SecondaryButton.HOME
    RowButton.PLAY -> SecondaryButton.PLAY
    RowButton.INPUT -> SecondaryButton.INPUT
    else -> null
}

/** A plain key each extra button sends. */
private fun RowButton.key(): Int? = when (this) {
    RowButton.BACK -> V2Key.BACK
    RowButton.HOME -> V2Key.HOME
    RowButton.PLAY -> V2Key.MEDIA_PLAY_PAUSE
    RowButton.INFO -> V2Key.INFO
    RowButton.CAPTIONS -> V2Key.CAPTIONS
    RowButton.INPUT -> V2Key.TV_INPUT
    RowButton.GUIDE -> V2Key.GUIDE
    RowButton.TV_SETTINGS -> V2Key.SETTINGS
    RowButton.VOICE, RowButton.KEYBOARD, RowButton.MUTE -> null
}

/**
 * Six fill the row edge to edge exactly as it shipped; fewer spread evenly, so three buttons
 * don't hug the margins with a hole in the middle.
 */
fun rowArrangement(count: Int): Arrangement.Horizontal =
    if (count >= 6) Arrangement.SpaceBetween else Arrangement.SpaceEvenly

/** One live button of the row: its tap, its long press, its state. */
@Composable
fun LiveRowButton(
    button: RowButton,
    state: TuttiUiState,
    controller: TuttiController,
    haptics: Haptics,
    /** A TV field is open behind the input view he left: the Keyboard key wears its "on" look. */
    fieldWaiting: Boolean,
    onKeyboard: () -> Unit,
    onSecondary: (SecondaryButton) -> Unit,
    size: Dp,
    /** Where a key goes: the remote's target router ([RemoteScreen]); the TV by default. */
    onKey: (Int) -> Unit = controller::key,
    /** The key is down for the target (a TV-only key while the computer is targeted): bumps, says [keyDownReason]. */
    keyDown: (Int) -> Boolean = { false },
    keyDownReason: String? = null,
    /** What the key means on the target, for TalkBack ("Escape on the computer"); null keeps the TV's. */
    keyMeaning: (Int) -> String? = { null },
    /** Input's tap: tutti's own input chooser ([TvInputSheet]). */
    onInputs: () -> Unit = {},
    modifier: Modifier = Modifier,
    /** Drawn as a dock pin (the row joined the dock on 2026-10-29), its name under the glyph. */
    pin: Boolean = false,
) {
    val pinLabel = if (pin) rowButtonLabel(button) else null
    // One rule for every control (controlLink): a TV key goes down with the TV's link, Mute with
    // the bar's, connecting and out of reach alike, and a down key bumps and sends nothing.
    val tv = state.controlLink(Owner.TV)
    val tvReason = controlLinkReason(tv, Owner.TV, state)
    val clipboard = LocalClipboardManager.current
    val messages = LocalMessages.current
    val pasteEmpty = stringResource(R.string.keyboard_long_paste_empty)
    val pasteNoField = stringResource(R.string.keyboard_long_paste_no_field)
    val pasteDone = stringResource(R.string.keyboard_long_paste_done)
    when (button) {
        RowButton.VOICE -> VoiceButton(controller = controller, down = tv.down, downReason = tvReason, size = size, modifier = modifier, pinLabel = pinLabel)
        RowButton.KEYBOARD -> TonalRoundButton(
            icon = R.drawable.ic_keyboard,
            contentDescription = rowButtonLabel(button),
            onClick = onKeyboard,
            // Long press pastes the phone's clipboard into the TV's open field, without the view.
            onLongClick = {
                when (val outcome = paste(clipboard.getText()?.text, state.keyboardField?.text)) {
                    Paste.Empty -> {
                        haptics.reject()
                        messages?.show(pasteEmpty)
                    }
                    Paste.NoField -> {
                        haptics.reject()
                        messages?.show(pasteNoField)
                    }
                    is Paste.Send -> {
                        haptics.longPress()
                        controller.text(outcome.text)
                        messages?.show(pasteDone)
                    }
                }
            },
            onLongClickLabel = stringResource(R.string.keyboard_long_paste),
            // A field remembered from before a drop is not a field now: never "on" while the TV is down.
            active = fieldWaiting && !tv.down,
            unreachable = tv.down,
            size = size,
            stateDescription = tvReason,
            modifier = modifier,
            pinLabel = pinLabel,
        )
        RowButton.MUTE -> {
            // Mute is the device's that plays: the TV while its own speakers do.
            val owner = if (state.soundOnTv) Owner.TV_EITHER else Owner.BAR
            val bar = state.controlLink(owner)
            // A remembered mute is not shown once the bar has gone: the reducer keeps the last value.
            val muted = state.muted && !bar.down
            TonalRoundButton(
                icon = rowButtonIcon(button, muted),
                // Like the rail's speaker: the label says what a tap does, the state what is true now.
                contentDescription = stringResource(if (muted) R.string.volume_unmute else R.string.volume_mute),
                onClick = { controller.toggleMute() },
                active = muted,
                unreachable = bar.down,
                size = size,
                modifier = modifier,
                pinLabel = pinLabel,
                stateDescription = controlLinkReason(bar, owner, state) ?: if (muted) stringResource(R.string.volume_muted) else null,
                iconContent = { tint -> MuteMorphIcon(muted = muted, tint = tint, size = 24.dp) },
            )
        }
        // Input opens tutti's input chooser (Erwann, 2026-10-26), whose every row is a TV input: with
        // the TV's link down none of them can switch, so the key goes down with the TV like every TV
        // key, its tap a bump and the chip nudged (Erwann on dev.15, 2026-11-13: « Pourquoi certains
        // boutons ne sont pas désactivés vu la situation ? »). It was a door that always opened; that
        // opened onto a list of dead rows. Its long press is a key's, refused with the rest.
        RowButton.INPUT -> {
            val secondary = SecondaryButton.INPUT
            val inputs = state.controlLink(Owner.TV_EITHER)
            TonalRoundButton(
                icon = rowButtonIcon(button),
                contentDescription = rowButtonLabel(button),
                onClick = onInputs,
                onLongClick = {
                    if (tv.down) {
                        haptics.bump()
                        tvReason?.let { messages?.show(it) }
                    } else {
                        onSecondary(secondary)
                    }
                },
                onLongClickLabel = state.dock.longPress[secondary]?.let { actionLabel(it, state) }
                    ?: rowDefault(secondary)?.let { stringResource(it.label) },
                // Its rows switch over IP control: down only when neither of the TV's planes answers.
                unreachable = inputs.down,
                stateDescription = controlLinkReason(inputs, Owner.TV_EITHER, state),
                size = size,
                modifier = modifier,
                pinLabel = pinLabel,
            )
        }
        else -> {
            val key = button.key() ?: return
            val secondary = button.secondary()
            var tapPulse by remember(button) { mutableIntStateOf(0) }
            val nudgeKind = when (button) {
                RowButton.BACK -> TapNudgeKind.LEFT
                RowButton.HOME -> TapNudgeKind.UP
                RowButton.PLAY -> TapNudgeKind.POP
                else -> null
            }
            TonalRoundButton(
                icon = rowButtonIcon(button),
                contentDescription = listOfNotNull(rowButtonLabel(button), keyMeaning(key), keyDownReason.takeIf { keyDown(key) }).joinToString(", "),
                onClick = {
                    if (nudgeKind != null) tapPulse++
                    onKey(key)
                },
                unreachable = tv.down || keyDown(key),
                onLongClick = secondary?.let { { onSecondary(it) } },
                // Names the second action: read aloud by TalkBack, and tagged over the key when it lands.
                // His own action when he chose one, else the key's default (RowGestures).
                onLongClickLabel = secondary?.let { which ->
                    state.dock.longPress[which]?.let { actionLabel(it, state) }
                        ?: rowDefault(which)?.let { stringResource(it.label) }
                },
                size = size,
                stateDescription = tvReason,
                modifier = modifier,
                pinLabel = pinLabel,
                iconContent = nudgeKind?.let { kind ->
                    { tint ->
                        TapNudgeIcon(
                            icon = rowButtonIcon(button),
                            tint = tint,
                            pulse = tapPulse,
                            kind = kind,
                        )
                    }
                },
            )
        }
    }
}

private enum class TapNudgeKind { LEFT, UP, POP }

/**
 * Subtle tactile icon micro-motion on tap: Back nudges briefly left, Home lifts gently upward,
 * Play/Pause gives a crisp pulse. Respects [LocalReducedMotion].
 */
@Composable
private fun TapNudgeIcon(
    @DrawableRes icon: Int,
    tint: Color,
    pulse: Int,
    kind: TapNudgeKind,
) {
    val reduced = LocalReducedMotion.current
    val anim = remember { Animatable(0f) }
    LaunchedEffect(pulse, reduced) {
        if (pulse == 0 || reduced) {
            anim.snapTo(0f)
            return@LaunchedEffect
        }
        anim.snapTo(0f)
        anim.animateTo(1f, tween(95))
        anim.animateTo(
            0f,
            spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
            ),
        )
    }
    val v = anim.value
    Icon(
        painter = painterResource(icon),
        contentDescription = null,
        tint = tint,
        modifier = Modifier
            .size(24.dp)
            .graphicsLayer {
                when (kind) {
                    TapNudgeKind.LEFT -> translationX = -3.dp.toPx() * v
                    TapNudgeKind.UP -> translationY = -2.5.dp.toPx() * v
                    TapNudgeKind.POP -> {
                        val s = 1f + 0.14f * v
                        scaleX = s
                        scaleY = s
                    }
                }
            },
    )
}

/** Six round buttons (with the mic) must fit a 360dp phone: 6 × 52 + gaps inside 328dp. */
val ROW_BUTTON = 52.dp
