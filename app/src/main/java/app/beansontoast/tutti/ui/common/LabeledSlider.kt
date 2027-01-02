package app.beansontoast.tutti.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

/**
 * A labelled level/range slider shared by the Sound sheet, Soundbar settings and TV settings.
 * Title and value readout share a baseline; when [reason] is non-null the slider fades and says
 * why rather than hiding. Optional [rangeEnds] draws the range's min and max under the track.
 */
@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    valueText: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(0.dp),
    steps: Int = 0,
    reason: String? = null,
    rangeEnds: Pair<String, String>? = null,
    inlineReason: Boolean = true,
    contentDescription: String = label,
    stateDescription: String? = null,
    titleStyle: TextStyle = MaterialTheme.typography.titleSmall,
) {
    val enabled = reason == null
    Column(
        modifier
            .fillMaxWidth()
            .background(LocalRowSurface.current)
            .padding(contentPadding)
            .alpha(if (enabled) 1f else DISABLED_ALPHA),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Text(
                label,
                style = titleStyle,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.alignByBaseline().weight(1f),
            )
            if (inlineReason || enabled) {
                Spacer(Modifier.width(12.dp))
                Text(
                    text = reason ?: valueText,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = if (enabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.alignByBaseline(),
                )
            }
        }
        if (reason != null && !inlineReason) {
            Text(
                reason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = valueRange,
            steps = steps,
            enabled = enabled,
            modifier = Modifier.semantics {
                this.contentDescription = contentDescription
                if (stateDescription != null) this.stateDescription = stateDescription
            },
        )
        if (rangeEnds != null) {
            Row(Modifier.fillMaxWidth()) {
                val ends = MaterialTheme.typography.labelSmall.tabular()
                Text(rangeEnds.first, style = ends, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text(rangeEnds.second, style = ends, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** "−2", "0", "+3" with a real minus sign. */
fun signedLevel(value: Int): String = when {
    value > 0 -> "+$value"
    value < 0 -> "−${-value}"
    else -> "0"
}
