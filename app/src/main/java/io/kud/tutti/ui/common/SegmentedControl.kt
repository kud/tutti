package io.kud.tutti.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.kud.tutti.R
import io.kud.tutti.ui.motion.snappyOrFade

/**
 * A calm, recessed pill-in-track segmented bar shared across the Sound sheet and Settings:
 * one quiet rounded track with no harsh vertical dividers, and a softly tinted floating inner pill
 * with a hairline accent border and check mark for the selected option.
 */
@Composable
fun SegmentedTrack(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .clip(TRACK_SHAPE)
            .background(scheme.surfaceContainerHigh)
            .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f), TRACK_SHAPE)
            .padding(4.dp)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * One option inside [SegmentedTrack]. Keeps colour-independent cues (elevated pill shape, bold
 * text, and leading check mark when selected; warning icon when refused).
 */
@Composable
fun RowScope.SegmentedOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    refused: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val activeFill = lerp(scheme.surfaceContainerHighest, scheme.primary, 0.16f)
    val fill by animateColorAsState(if (selected) activeFill else Color.Transparent, snappyOrFade(), label = "segFill")
    val border by animateColorAsState(
        if (selected) scheme.primary.copy(alpha = 0.52f) else Color.Transparent,
        snappyOrFade(),
        label = "segBorder",
    )
    val textColor by animateColorAsState(
        if (selected) scheme.onSurface else scheme.onSurfaceVariant,
        snappyOrFade(),
        label = "segText",
    )
    val interaction = remember { MutableInteractionSource() }
    val press = rememberPress(interaction, PressStyle.TILE)

    Row(
        modifier = modifier
            .weight(1f)
            .heightIn(min = 44.dp)
            .graphicsLayer {
                scaleX = press.scale
                scaleY = press.scale
            }
            .clip(PILL_SHAPE)
            .background(fill)
            .border(1.dp, border, PILL_SHAPE)
            .selectable(
                selected = selected,
                enabled = enabled,
                interactionSource = interaction,
                indication = rememberTuttiIndication(PILL_SHAPE, layerColor = textColor),
                role = Role.RadioButton,
                onClick = onClick,
            )
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (refused && !selected) {
            Icon(
                painterResource(R.drawable.ic_warning),
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        } else if (selected) {
            Icon(
                painterResource(R.drawable.ic_check),
                contentDescription = null,
                tint = scheme.primary,
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.width(4.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            color = textColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

internal val SEGMENTED_PILL_SHAPE = RoundedCornerShape(12.dp)
private val TRACK_SHAPE = RoundedCornerShape(16.dp)
private val PILL_SHAPE = SEGMENTED_PILL_SHAPE
