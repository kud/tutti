package app.beansontoast.tutti.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The shared calm dark-room surface card across sheets and settings: one quiet rounded container
 * with a hairline border and no heavy shadows.
 */
@Composable
fun TonalCard(
    modifier: Modifier = Modifier,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    borderColor: Color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = TONAL_BORDER_ALPHA),
    borderWidth: Dp = TONAL_BORDER_WIDTH,
    shape: Shape = TONAL_CARD_SHAPE,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(containerColor)
            .border(borderWidth, borderColor, shape),
        content = content,
    )
}

/** A quiet hairline divider inside a [TonalCard] or grouped list. */
@Composable
fun TonalDivider(modifier: Modifier = Modifier) {
    HorizontalDivider(
        modifier = modifier,
        thickness = TONAL_BORDER_WIDTH,
        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = TONAL_DIVIDER_ALPHA),
    )
}

val TONAL_CARD_SHAPE = RoundedCornerShape(20.dp)
val TONAL_BORDER_WIDTH = 0.5.dp
const val TONAL_BORDER_ALPHA = 0.35f
const val TONAL_DIVIDER_ALPHA = 0.4f
