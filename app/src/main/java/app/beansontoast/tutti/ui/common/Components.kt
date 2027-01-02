package app.beansontoast.tutti.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.beansontoast.tutti.ui.motion.Motion
import app.beansontoast.tutti.ui.motion.linkFade
import app.beansontoast.tutti.ui.motion.snappyOrFade
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filter

/**
 * A big round tonal key (the interaction spec, round keys). On press-down, in the frame: it
 * tightens to 0.92 with its corners squarer (50 → 30 %), a 12 % layer lands, and [feedback]
 * plays; nothing waits for [onClick], which runs on release so a long press can still be told
 * apart. No ripple: the shape is the response.
 *
 * - [active] ("on") is carried by shape first: the key rests as a squircle (30 %), and the
 *   caller passes a solid or struck icon where one exists. The fill only doubles it.
 * - [unreachable]: the device this key drives can't be reached. The key stays tappable and wears
 *   the down dress ([downFill], [DOWN_INK]): its own fill, solid and quieter, its glyph faded; a
 *   tap bumps and nudges the system chip instead of sending.
 * - With [onLongClick], a ring sweeps the edge from 150 ms to the long-press timeout and the key
 *   pops to 1.04 when it lands.
 * - Reduced motion: no scale, no corner travel, no sweep; the layer fades and the ring appears
 *   whole at the timeout. Haptics stay.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TonalRoundButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    onLongClick: (() -> Unit)? = null,
    onLongClickLabel: String? = null,
    /** Show the floating tag above the key when a long press lands; false when the long press opens a sheet. */
    showLongClickTag: Boolean = true,
    active: Boolean = false,
    enabled: Boolean = true,
    unreachable: Boolean = false,
    feedback: FeedbackEvent = FeedbackEvent.KEY,
    size: Dp = 56.dp,
    stateDescription: String? = null,
    /**
     * Drawn as a dock pin rather than a round key (2026-10-29: the row joined the dock): the pins'
     * one tone and rounded tile, at the width the caller gives, this name under the glyph.
     */
    pinLabel: String? = null,
    /** Optional custom glyph renderer (e.g. morphing vector strokes) that inherits the button's animated [Color]. */
    iconContent: (@Composable (tint: Color) -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    val haptics = rememberFeedback()
    val nudge = LocalChipNudge.current
    val reduced = LocalReducedMotion.current
    val press = rememberPress(interaction, PressStyle.KEY) { haptics.perform(if (unreachable) FeedbackEvent.BUMP else feedback) }
    val longPress = onLongClick != null && !unreachable && enabled
    val ring = rememberLongPressProgress(interaction, longPress)
    val restCorner = animateFloatAsState(if (active) ON_CORNER else REST_CORNER, if (reduced) snap() else Motion.snappy(), label = "corner")
    val pop by animateFloatAsState(if (ring.value >= 1f && !reduced) POP else 1f, Motion.snappy(), label = "pop")
    // When the long press lands, a tag above the key names what it ran, for TAG_MS. A release
    // never cuts it short: only a fresh landing restarts it.
    var tag by remember { mutableStateOf(false) }
    val tagLabel = onLongClickLabel.takeIf { longPress && showLongClickTag }
    LaunchedEffect(ring, tagLabel) {
        if (tagLabel == null) return@LaunchedEffect
        snapshotFlow { ring.value >= 1f }.filter { it }.collectLatest {
            tag = true
            delay(TAG_MS)
            tag = false
        }
    }
    val tagAlpha by animateFloatAsState(if (tag) 1f else 0f, tween(Motion.FADE_OUT), label = "tag")
    val morph = remember(press, restCorner) {
        MorphCornerShape { restCorner.value + (ON_CORNER - restCorner.value).coerceAtMost(0f) * press.fraction }
    }
    // As a pin: the pins' corners, squarer when on (the remote's one "on" dress).
    val shape: Shape = if (pinLabel != null) RoundedCornerShape(if (active) PIN_ON_CORNER else PIN_CORNER) else morph
    val scheme = MaterialTheme.colorScheme
    val rest = if (pinLabel != null) scheme.surfaceContainerHigh else scheme.secondaryContainer
    val container by animateColorAsState(
        when {
            unreachable -> downFill(rest)
            active -> scheme.primary
            else -> rest
        },
        if (unreachable) linkFade(true) else snappyOrFade(),
        label = "container",
    )
    // The down dress fades in and out with the link (linkFade): a blip reads as a fade, never a flash.
    val content by animateColorAsState(
        when {
            unreachable -> downInk(if (pinLabel != null) scheme.onSurfaceVariant else scheme.onSecondaryContainer)
            active -> scheme.onPrimary
            pinLabel != null -> scheme.onSurfaceVariant
            else -> scheme.onSecondaryContainer
        },
        linkFade(unreachable),
        label = "content",
    )
    Box(
        modifier = modifier
            .then(if (pinLabel != null) Modifier.heightIn(min = PIN_MIN_HEIGHT) else Modifier.size(size))
            .graphicsLayer {
                val scale = press.scale * pop
                scaleX = scale
                scaleY = scale
                alpha = if (enabled) 1f else 0.38f
            }
            .drawBehind { drawOutline(shape.createOutline(this.size, layoutDirection, this), container) }
            .longPressRing({ ring.value }, shape, scheme.onSurface)
            .combinedClickable(
                interactionSource = interaction,
                indication = rememberTuttiIndication(shape, layerColor = content),
                enabled = enabled,
                role = Role.Button,
                onLongClickLabel = onLongClickLabel,
                onLongClick = if (longPress) onLongClick else null,
                onClick = if (unreachable) nudge::poke else onClick,
            )
            .then(
                if (stateDescription != null || (pinLabel == null && iconContent != null)) {
                    Modifier.semantics {
                        if (stateDescription != null) this.stateDescription = stateDescription
                        if (pinLabel == null && iconContent != null) this.contentDescription = contentDescription
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.Center,
    ) {
        if (pinLabel != null) {
            PinKeyFace(icon, contentDescription, pinLabel, content)
        } else if (iconContent != null) {
            iconContent(content)
        } else {
            Icon(painterResource(icon), contentDescription = contentDescription, tint = content)
        }
        if (tagAlpha > 0f && tagLabel != null) {
            val gap = with(LocalDensity.current) { TAG_GAP.roundToPx() }
            Popup(popupPositionProvider = remember(gap) { AboveAnchor(gap) }, properties = PopupProperties(focusable = false)) {
                ValueTag(tagLabel, Modifier.graphicsLayer { alpha = tagAlpha })
            }
        }
    }
}

/**
 * A remote key's face as a dock pin, in the dock's dress ([LocalDockLabels], [pinDress]): its
 * glyph, its name under it, or either alone. TalkBack hears [contentDescription] in every dress,
 * never the drawn name (a caller that passes null, the mic, names the key on its own node).
 */
@Composable
fun PinKeyFace(@DrawableRes icon: Int, contentDescription: String?, label: String, tint: Color) {
    val dress = pinDress(LocalDockLabels.current, label)
    Column(
        Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!dress.name) {
            Icon(painterResource(icon), contentDescription = contentDescription, tint = tint, modifier = Modifier.size(dress.glyphSize))
            return@Column
        }
        if (!dress.glyph) {
            PinNameOnly(label, dress.nameLines, tint, contentDescription)
            return@Column
        }
        Icon(painterResource(icon), contentDescription = contentDescription, tint = tint, modifier = Modifier.size(dress.glyphSize))
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clearAndSetSemantics {},
        )
    }
}

/** The dock pin's measures, shared by the pins and the remote's keys drawn as pins. */
val PIN_MIN_HEIGHT = 64.dp
val PIN_CORNER = 20.dp
val PIN_ON_CORNER = 14.dp
val PIN_ICON = 20.dp

/**
 * The down dress (2026-10-25; solid since 2026-11-07, from Erwann on dev.5: « Quand c'est
 * déconnecté on dirait plus que c'est éditable que disabled »): a control whose device's link isn't
 * up, connecting or out of reach alike, keeps its own shape and its own resting fill, solid, at
 * [DOWN_FILL], and its glyph and words at [DOWN_INK]. The control reads as waiting, by lightness
 * and contrast rather than hue; the words (the system chip, the card, TalkBack) say why. Never a
 * dashed edge: dashes are the layout editor's (an empty place, a drop target), and a dashed key read
 * as a slot to fill. Every TV and bar control uses it (round keys, mic, Dock pins, the pad).
 */
fun downFill(rest: Color): Color = rest.copy(alpha = rest.alpha * DOWN_FILL)

/** A down control's glyph and words: its own ink, faded ([downFill]). */
fun downInk(ink: Color): Color = ink.copy(alpha = ink.alpha * DOWN_INK)

/** How much of its resting fill a down control keeps: enough to stay a solid shape on the page. */
const val DOWN_FILL = 0.5f

/** How much of its ink a down control keeps: Material's disabled content emphasis. */
const val DOWN_INK = 0.38f

/** Centred above the anchor, kept inside the window. */
private class AboveAnchor(private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = (anchorBounds.top - popupContentSize.height - gap).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

/** How long the long-press tag stays, and its gap above the key. */
private const val TAG_MS = 1200L
private val TAG_GAP = 8.dp

/** A small label over a control: the value a gesture sets ("Vol 24"), or the action a long press ran. */
@Composable
fun ValueTag(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        // "Vol 24": tabular, so the tag holds its width while two fingers step through levels.
        style = MaterialTheme.typography.labelLarge.tabular(),
        color = MaterialTheme.colorScheme.inverseOnSurface,
        maxLines = 1,
        modifier = modifier
            .background(MaterialTheme.colorScheme.inverseSurface, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 8.dp),
    )
}

private const val REST_CORNER = 50f
private const val ON_CORNER = 30f
private const val POP = 1.04f
