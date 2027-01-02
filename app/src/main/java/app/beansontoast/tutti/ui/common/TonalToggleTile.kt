package app.beansontoast.tutti.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.ui.motion.Motion
import app.beansontoast.tutti.ui.motion.RefusalShake
import app.beansontoast.tutti.ui.motion.refusalShake
import app.beansontoast.tutti.ui.motion.snappyOrFade

/**
 * A calm dark-room toggle tile shared by the Sound sheet and any screen showing compact on/off
 * controls: soft accent wash + hairline accent border + filled check mark when on, instead of
 * full-saturation slabs. State is always told by shape and words, never colour alone.
 */
@Composable
fun TonalToggleTile(
    @DrawableRes icon: Int,
    title: String,
    stateLine: String,
    on: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    failed: Boolean = false,
    pending: Boolean = false,
    shake: RefusalShake? = null,
    contentDescription: String = "$title, $stateLine",
    onLongClickLabel: String? = null,
    onLongClick: (() -> Unit)? = null,
    onDisabledClick: (() -> Unit)? = null,
) {
    val active = on && enabled
    val scheme = MaterialTheme.colorScheme
    val activeSurface = lerp(scheme.surfaceContainerHigh, scheme.primary, 0.14f)
    val container by animateColorAsState(if (active) activeSurface else scheme.surfaceContainerHigh, snappyOrFade(), label = "tile")
    val borderColor by animateColorAsState(
        if (active) scheme.primary.copy(alpha = 0.55f) else scheme.outlineVariant.copy(alpha = TONAL_BORDER_ALPHA),
        snappyOrFade(),
        label = "tileBorder",
    )
    val iconColor by animateColorAsState(if (active) scheme.primary else scheme.onSurfaceVariant, snappyOrFade(), label = "tileIcon")
    val labelColor = scheme.onSurface
    val stateColor = when {
        !enabled -> scheme.onSurfaceVariant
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

    Column(
        modifier
            .heightIn(min = 76.dp)
            .then(if (shake != null) Modifier.refusalShake(shake) else Modifier)
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(tileShape)
            .background(container)
            .border(if (active) 1.dp else TONAL_BORDER_WIDTH, borderColor, tileShape)
            .then(
                if (onLongClick != null && onLongClickLabel != null) {
                    Modifier.holdForMenu(onLongClickLabel, tileShape, enabled = enabled, onRefused = feedback::bump, onLongPress = onLongClick)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interaction,
                indication = rememberTuttiIndication(tileShape, layerColor = labelColor),
                role = Role.Switch,
                onClick = { if (enabled) onClick() else (onDisabledClick ?: feedback::bump)() },
            )
            .semantics { this.contentDescription = contentDescription }
            .alpha(if (enabled) 1f else DISABLED_ALPHA)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
    ) {
        // The glyph (recognition, never state) and the mark (state) share the top line, at opposite
        // corners, so the name below has the tile's whole width and never wraps at 390 dp.
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(icon), contentDescription = null, tint = iconColor, modifier = Modifier.size(20.dp))
            Spacer(Modifier.weight(1f))
            TileMark(
                on = on,
                locked = !enabled,
                pending = pending,
                color = if (active) scheme.primary else scheme.outline,
                onColor = scheme.onPrimary,
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Medium,
            color = labelColor,
        )
        if (failed && enabled) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = stateColor, modifier = Modifier.size(14.dp))
                Spacer(Modifier.width(4.dp))
                Text(stateLine, style = MaterialTheme.typography.bodySmall, color = stateColor, maxLines = 2)
            }
        } else {
            Text(
                text = stateLine,
                style = MaterialTheme.typography.bodySmall,
                color = stateColor,
                maxLines = 2,
            )
        }
    }
}

/**
 * Top right of a toggle tile: an empty ring (off), a filled check (on), a lock in a dashed ring
 * (unavailable). While a device is slow to confirm, a thin arc turns round it (static under
 * reduced motion: a status, not decoration).
 */
@Composable
fun TileMark(on: Boolean, locked: Boolean, pending: Boolean, color: Color, onColor: Color) {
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
