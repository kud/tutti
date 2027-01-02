package app.beansontoast.tutti.ui.common

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.ui.motion.snappyOrFade

/**
 * A calm, recessed pill-in-track segmented bar shared across the Sound sheet, Settings and editors:
 * one quiet rounded track with no harsh vertical dividers, and a softly tinted floating inner pill
 * with a hairline accent border and check mark for the selected option. Inside a [SettingsGroup]
 * card it recesses subtly into `surfaceContainerLow` so surfaces stay flat instead of stacking slabs.
 */
@Composable
fun SegmentedTrack(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    scrollable: Boolean = false,
    shape: Shape = TRACK_SHAPE,
    content: @Composable RowScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val insideCard = LocalRowSurface.current != Color.Transparent
    val trackFill = if (insideCard) scheme.surfaceContainerLow else scheme.surfaceContainerHigh
    Row(
        modifier = modifier
            .fillMaxWidth()
            .alpha(if (enabled) 1f else 0.55f)
            .clip(shape)
            .background(trackFill)
            .border(TONAL_BORDER_WIDTH, scheme.outlineVariant.copy(alpha = 0.4f), shape)
            .then(if (scrollable) Modifier.horizontalScroll(rememberScrollState()) else Modifier)
            .padding(4.dp)
            .then(if (scrollable) Modifier.height(IntrinsicSize.Min) else Modifier)
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
        content = content,
    )
}

/**
 * One option inside [SegmentedTrack]. Keeps colour-independent cues (elevated pill shape, bold
 * text, and check mark when selected; warning icon when refused). Supports both single-line pills
 * (check beside the label) and multi-line wrapped labels measured by [SegmentFit] (check above).
 */
@Composable
fun RowScope.SegmentedOption(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    refused: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = 1,
    textStyle: TextStyle = MaterialTheme.typography.labelLarge,
) {
    val scheme = MaterialTheme.colorScheme
    val insideCard = LocalRowSurface.current != Color.Transparent
    val pillBase = if (insideCard) scheme.surfaceContainerHigh else scheme.surfaceContainerHighest
    val activeFill = lerp(pillBase, scheme.primary, 0.16f)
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
    val stacked = maxLines > 1

    val containerModifier = modifier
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
        .padding(horizontal = 6.dp, vertical = if (stacked) 8.dp else 10.dp)

    if (stacked) {
        Column(
            modifier = containerModifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
                when {
                    refused && !selected -> Icon(
                        painterResource(R.drawable.ic_warning),
                        contentDescription = null,
                        tint = scheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp),
                    )
                    selected -> Icon(
                        painterResource(R.drawable.ic_check),
                        contentDescription = null,
                        tint = scheme.primary,
                        modifier = Modifier.size(14.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = label,
                style = textStyle,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                textAlign = TextAlign.Center,
                minLines = minLines,
                maxLines = maxLines,
                overflow = TextOverflow.Ellipsis,
            )
        }
    } else {
        Row(
            modifier = containerModifier,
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
                Spacer(Modifier.width(3.dp))
            } else if (selected) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.width(3.dp))
            }
            Text(
                text = label,
                style = textStyle,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = textColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

internal val SEGMENTED_PILL_SHAPE = RoundedCornerShape(12.dp)
internal val SEGMENTED_TRACK_SHAPE = RoundedCornerShape(16.dp)
private val TRACK_SHAPE = SEGMENTED_TRACK_SHAPE
private val PILL_SHAPE = SEGMENTED_PILL_SHAPE
