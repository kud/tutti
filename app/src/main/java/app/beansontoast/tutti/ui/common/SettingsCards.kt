package app.beansontoast.tutti.ui.common

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.ui.motion.Motion

/**
 * The shared settings language: a titled group is one calm tonal card ([TONAL_CARD_SHAPE]) with a
 * hairline border and 1 dp tinted seams between rows, matching the Sound and Power sheets. Every
 * row shares the same flat anatomy: an optional clean icon, a title, one detail line, an optional
 * footer, and one trailing control.
 *
 * Rhythm: 16 dp page margin, 16 dp inside a row, 1 dp hairline between rows, 24 dp above a group title.
 */
@Composable
fun SettingsGroup(title: String?, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = scheme.onSurface,
                // A header, for TalkBack's heading navigation (2026-11-12: Settings has five).
                modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 22.dp, bottom = 8.dp).semantics { heading() },
            )
        }
        Column(
            Modifier
                .padding(horizontal = 16.dp)
                .fillMaxWidth()
                .clip(GroupShape)
                .background(scheme.outlineVariant.copy(alpha = TONAL_DIVIDER_ALPHA))
                .border(TONAL_BORDER_WIDTH, scheme.outlineVariant.copy(alpha = TONAL_BORDER_ALPHA), GroupShape),
            verticalArrangement = Arrangement.spacedBy(RowGap),
        ) {
            CompositionLocalProvider(LocalRowSurface provides scheme.surfaceContainer) {
                content()
            }
        }
    }
}

/** The fill a row paints: the card's surface inside a [SettingsGroup], nothing elsewhere. */
val LocalRowSurface = staticCompositionLocalOf { Color.Transparent }

/**
 * One settings row. [notice] replaces [detail] when the setting is inactive for a reason outside
 * tutti: it leads with a warning glyph so the state reads in shape and words, never colour alone.
 * A disabled row fades but always keeps a detail that says why; read-only information is not
 * disabled: pass no [onClick] and it keeps full contrast, with no ripple or click semantics.
 * [mark] leads the detail with a [StateMark] (true connected / on / paired, false nothing / off).
 * [detailMaxLines] holds a live line to its lines, ending in an ellipsis.
 */
@Composable
fun SettingsRow(
    title: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    detailMaxLines: Int = Int.MAX_VALUE,
    @DrawableRes icon: Int? = null,
    notice: String? = null,
    mark: Boolean? = null,
    enabled: Boolean = true,
    onClick: (() -> Unit)? = null,
    role: Role? = null,
    footer: (@Composable () -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
    /** Drawn in the icon's place when there is no [icon]: an app's own icon, say. */
    leading: (@Composable () -> Unit)? = null,
) {
    val fade = Modifier.alpha(if (enabled) 1f else DISABLED_ALPHA)
    Row(
        modifier
            .fillMaxWidth()
            .background(LocalRowSurface.current)
            .then(if (onClick != null) Modifier.clickable(enabled = enabled, role = role, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            RowIcon(icon, fade)
            Spacer(Modifier.width(16.dp))
        } else if (leading != null) {
            leading()
            Spacer(Modifier.width(16.dp))
        }
        Column(Modifier.weight(1f).then(fade)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            when {
                notice != null -> Notice(notice)
                detail != null && mark != null -> Row(verticalAlignment = Alignment.Top) {
                    StateMark(mark, Modifier.padding(top = 2.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        detail,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = detailMaxLines,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                detail != null -> Text(
                    detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = detailMaxLines,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            footer?.invoke()
        }
        if (trailing != null) {
            Spacer(Modifier.width(16.dp))
            Box(fade) { trailing() }
        }
    }
}

/**
 * A binary or link state told by shape (design.md › Status): [Status.OK] for connected / on /
 * paired, [Status.NOT_YET] for nothing connected / off. The words always sit beside it; it is
 * decorative to TalkBack, which reads them.
 */
@Composable
fun StateMark(on: Boolean, modifier: Modifier = Modifier) {
    StatusGlyph(if (on) Status.OK else Status.NOT_YET, modifier)
}

/** A trailing chevron for a row that opens another screen. */
@Composable
fun OpensChevron() {
    Icon(painterResource(R.drawable.ic_chevron_right), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

/**
 * A row that comes and goes with another setting (the guard's limit under Volume guard): it grows
 * and fades so the card doesn't jump; under reduced motion it only fades (2026-10-23).
 */
@Composable
fun ColumnScope.RevealRow(visible: Boolean, content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        visible = visible,
        enter = if (reduced) fadeIn(Motion.fade()) else expandVertically(Motion.enter()) + fadeIn(Motion.enter()),
        exit = if (reduced) fadeOut(Motion.fade()) else shrinkVertically(Motion.exit()) + fadeOut(Motion.exit()),
    ) { content() }
}

/** Clean, flat leading glyph matching PowerSheet and SoundSheet rows without a heavy circular disc. */
@Composable
internal fun RowIcon(@DrawableRes icon: Int, modifier: Modifier) {
    Box(
        modifier.size(24.dp),
        contentAlignment = Alignment.Center,
    ) {
        Icon(painterResource(icon), contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
    }
}

@Composable
internal fun Notice(text: String) {
    Row(verticalAlignment = Alignment.Top) {
        Icon(
            painterResource(R.drawable.ic_warning),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 2.dp).size(16.dp),
        )
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private val GroupShape = TONAL_CARD_SHAPE
private val RowGap = 1.dp
internal const val DISABLED_ALPHA = 0.6f
