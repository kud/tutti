package io.kud.tutti.ui.remote

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.kud.tutti.R
import io.kud.tutti.controller.PowerTarget
import io.kud.tutti.ui.common.LocalReducedMotion
import io.kud.tutti.ui.motion.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.random.Random

/** One brief, playful power greeting triggered when the user turns a device on or off. */
internal data class PowerGreeting(
    val id: Long,
    val on: Boolean,
    val target: PowerTarget,
    val line: String,
)

/**
 * Picks a short greeting without repeating [lastLine] back-to-back when the pool has more than one
 * entry. Soundbar-only toggles use their dedicated short audio phrase.
 */
internal fun pickPowerGreeting(
    target: PowerTarget,
    lines: List<String>,
    barLine: String,
    lastLine: String?,
    random: Random = Random.Default,
): String {
    if (target == PowerTarget.BAR) return barLine
    if (lines.isEmpty()) return barLine
    val pool = if (lines.size > 1 && lastLine != null) lines.filterNot { it == lastLine } else lines
    return pool[random.nextInt(pool.size)]
}

/**
 * A light, non-blocking floating pill that briefly says hello on wake and bye on sleep, with a
 * small animated pulse (wake) or sleepy crescent + drifting dots (sleep). Respects reduced motion.
 */
@Composable
internal fun PowerGreetingOverlay(
    greeting: PowerGreeting?,
    onFinished: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = LocalReducedMotion.current
    var visible by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(greeting) }

    LaunchedEffect(greeting?.id) {
        if (greeting == null) {
            visible = false
            return@LaunchedEffect
        }
        shown = greeting
        visible = true
        delay(GREETING_HOLD_MS)
        visible = false
        delay(GREETING_EXIT_MS.toLong())
        onFinished(greeting.id)
    }

    val current = shown ?: return
    val scheme = MaterialTheme.colorScheme
    val borderColor = if (current.on) {
        scheme.primary.copy(alpha = 0.35f)
    } else {
        scheme.outlineVariant.copy(alpha = 0.45f)
    }
    val containerColor = if (current.on) {
        scheme.surfaceContainerHighest
    } else {
        scheme.surfaceContainerHigh
    }
    val textColor = if (current.on) scheme.onSurface else scheme.onSurfaceVariant

    AnimatedVisibility(
        visible = visible,
        modifier = modifier,
        enter = if (reduced) {
            fadeIn(tween(Motion.SHORT))
        } else {
            fadeIn(tween(Motion.SHORT)) +
                scaleIn(Motion.bouncy(), initialScale = 0.88f) +
                slideInVertically(tween(Motion.MEDIUM, easing = Motion.Emphasized)) {
                    if (current.on) it / 3 else -it / 3
                }
        },
        exit = if (reduced) {
            fadeOut(tween(Motion.SHORT))
        } else {
            fadeOut(tween(GREETING_EXIT_MS)) +
                slideOutVertically(tween(GREETING_EXIT_MS, easing = FastOutSlowInEasing)) {
                    if (current.on) -it / 3 else it / 3
                }
        },
    ) {
        Surface(
            shape = RoundedCornerShape(50),
            color = containerColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 4.dp,
            tonalElevation = 4.dp,
        ) {
            Row(
                Modifier.padding(start = 12.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (current.on) {
                    WakeEmblem(
                        key = current.id,
                        tint = scheme.primary,
                        reduced = reduced,
                    )
                } else {
                    SleepEmblem(
                        key = current.id,
                        tint = scheme.onSurfaceVariant,
                        accent = scheme.primary.copy(alpha = 0.7f),
                        reduced = reduced,
                    )
                }
                Text(
                    text = current.line,
                    style = MaterialTheme.typography.labelLarge,
                    color = textColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** A crisp power glyph with a single soft concentric pulse ring expanding outward on wake. */
@Composable
private fun WakeEmblem(key: Long, tint: Color, reduced: Boolean) {
    val ring = remember(key) { Animatable(0f) }
    val pop = remember(key) { Animatable(if (reduced) 1f else 0.6f) }

    LaunchedEffect(key, reduced) {
        if (reduced) return@LaunchedEffect
        launch { pop.animateTo(1f, Motion.bouncy()) }
        launch { ring.animateTo(1f, tween(durationMillis = 720, easing = Motion.Emphasized)) }
    }

    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        if (!reduced) {
            Canvas(Modifier.matchParentSize()) {
                val progress = ring.value
                if (progress > 0f && progress < 1f) {
                    val radius = size.minDimension * (0.32f + 0.42f * progress)
                    val alpha = (1f - progress) * 0.55f
                    drawCircle(
                        color = tint.copy(alpha = alpha),
                        radius = radius,
                        style = Stroke(width = 1.6.dp.toPx()),
                    )
                }
            }
        }
        Icon(
            painterResource(R.drawable.ic_power),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer {
                    scaleX = pop.value
                    scaleY = pop.value
                },
        )
    }
}

/** A gentle crescent moon with two tiny sleep dots drifting up and fading out on power-off. */
@Composable
private fun SleepEmblem(key: Long, tint: Color, accent: Color, reduced: Boolean) {
    val drift = remember(key) { Animatable(0f) }
    val tilt = remember(key) { Animatable(if (reduced) 0f else -14f) }

    LaunchedEffect(key, reduced) {
        if (reduced) return@LaunchedEffect
        launch { tilt.animateTo(6f, tween(durationMillis = 900, easing = FastOutSlowInEasing)) }
        launch { drift.animateTo(1f, tween(durationMillis = 1200, easing = LinearEasing)) }
    }

    Box(Modifier.size(22.dp), contentAlignment = Alignment.Center) {
        Icon(
            painterResource(R.drawable.ic_bedtime),
            contentDescription = null,
            tint = tint,
            modifier = Modifier
                .size(16.dp)
                .graphicsLayer { rotationZ = tilt.value },
        )
        if (!reduced) {
            Canvas(Modifier.matchParentSize()) {
                val t = drift.value
                val alpha1 = if (t < 0.7f) ((t / 0.25f).coerceAtMost(1f) * (1f - t / 0.7f)) else 0f
                val t2 = (t - 0.25f).coerceAtLeast(0f) / 0.75f
                val alpha2 = if (t > 0.25f) ((t2 / 0.3f).coerceAtMost(1f) * (1f - t2)) else 0f
                if (alpha1 > 0.01f) {
                    drawCircle(
                        color = accent.copy(alpha = alpha1 * 0.9f),
                        radius = 1.4.dp.toPx(),
                        center = Offset(
                            x = size.width * (0.72f + 0.14f * t),
                            y = size.height * (0.36f - 0.28f * t),
                        ),
                    )
                }
                if (alpha2 > 0.01f) {
                    drawCircle(
                        color = accent.copy(alpha = alpha2 * 0.75f),
                        radius = 1.8.dp.toPx(),
                        center = Offset(
                            x = size.width * (0.76f + 0.16f * t2),
                            y = size.height * (0.28f - 0.26f * t2),
                        ),
                    )
                }
            }
        }
    }
}

private const val GREETING_HOLD_MS = 1750L
private const val GREETING_EXIT_MS = 320
