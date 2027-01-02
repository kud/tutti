package app.beansontoast.tutti.ui.remote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.motion.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pure-line geometry parameters for [MuteMorphIcon] in the 24x24 icon viewport so unit tests can
 * verify resting states (unmuted vs muted) and bounded wave / slash transitions.
 */
internal data class MuteWaveSpec(
    val innerRadius: Float,
    val innerAlpha: Float,
    val outerRadius: Float,
    val outerAlpha: Float,
    val slashProgress: Float,
)

internal fun muteWaveSpec(innerWave: Float, outerWave: Float, slash: Float): MuteWaveSpec {
    val i = innerWave.coerceIn(0f, 1.25f)
    val o = outerWave.coerceIn(0f, 1.25f)
    val s = slash.coerceIn(0f, 1f)
    return MuteWaveSpec(
        innerRadius = lerp(2.0f, 3.6f, i),
        innerAlpha = i.coerceIn(0f, 1f),
        outerRadius = lerp(4.2f, 6.8f, o),
        outerAlpha = o.coerceIn(0f, 1f),
        slashProgress = s,
    )
}

/**
 * The Volume rail's Mute / Unmute icon drawn with pure vector strokes matching [PowerMorphIcon]'s
 * tactile craft:
 * - On mute: sound wave arcs contract inward into the speaker cone while a crisp diagonal slash
 *   draws across with a subtle recoil tilt.
 * - On unmute: the slash retracts cleanly and the two sound waves ripple outward in staggered
 *   sequence as the speaker cone gives a gentle pulse.
 * Respects [LocalReducedMotion]: snaps directly between the clean unmuted and muted symbols.
 */
@Composable
internal fun MuteMorphIcon(
    muted: Boolean,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 20.dp,
) {
    val reduced = LocalReducedMotion.current
    var initialized by remember { mutableStateOf(false) }
    val innerWave = remember { Animatable(if (muted) 0f else 1f) }
    val outerWave = remember { Animatable(if (muted) 0f else 1f) }
    val slash = remember { Animatable(if (muted) 1f else 0f) }
    val tilt = remember { Animatable(0f) }
    val coneScale = remember { Animatable(1f) }

    LaunchedEffect(muted, reduced) {
        if (!initialized || reduced) {
            initialized = true
            innerWave.snapTo(if (muted) 0f else 1f)
            outerWave.snapTo(if (muted) 0f else 1f)
            slash.snapTo(if (muted) 1f else 0f)
            tilt.snapTo(0f)
            coneScale.snapTo(1f)
            return@LaunchedEffect
        }
        if (muted) {
            // Muting: outer wave collapses first, then inner, while diagonal slash draws and speaker recoils.
            launch { outerWave.animateTo(0f, tween(150, easing = FastOutSlowInEasing)) }
            launch {
                delay(40L)
                innerWave.animateTo(0f, tween(150, easing = FastOutSlowInEasing))
            }
            launch {
                delay(45L)
                slash.animateTo(1f, tween(230, easing = Motion.Emphasized))
            }
            launch {
                delay(120L)
                tilt.animateTo(-9f, tween(90, easing = FastOutSlowInEasing))
                tilt.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
            }
        } else {
            // Unmuting: slash retracts cleanly, cone pulses subtly, waves ripple outward staggered.
            launch { slash.animateTo(0f, tween(170, easing = FastOutSlowInEasing)) }
            launch {
                delay(70L)
                coneScale.animateTo(1.09f, tween(100, easing = FastOutSlowInEasing))
                coneScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium))
            }
            launch {
                delay(90L)
                innerWave.animateTo(1f, spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMedium))
            }
            launch {
                delay(155L)
                outerWave.animateTo(1f, spring(dampingRatio = 0.56f, stiffness = Spring.StiffnessMedium))
            }
        }
    }

    val conePath = remember { Path() }

    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / VIEWPORT
        val strokeWidth = 1.9f * unit
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val spec = muteWaveSpec(innerWave.value, outerWave.value, slash.value)

        rotate(degrees = tilt.value, pivot = Offset(9f * unit, 12f * unit)) {
            scale(scale = coneScale.value, pivot = Offset(8.5f * unit, 12f * unit)) {
                // Speaker cone contour (pure line, matching PowerMorphIcon weight).
                conePath.reset()
                conePath.moveTo(3.4f * unit, 9.5f * unit)
                conePath.lineTo(6.8f * unit, 9.5f * unit)
                conePath.lineTo(11.3f * unit, 5.4f * unit)
                conePath.lineTo(11.3f * unit, 18.6f * unit)
                conePath.lineTo(6.8f * unit, 14.5f * unit)
                conePath.lineTo(3.4f * unit, 14.5f * unit)
                conePath.close()
                drawPath(conePath, color = tint, style = stroke)
            }

            // Inner sound wave arc
            if (spec.innerAlpha > 0.01f) {
                val r = spec.innerRadius * unit
                val cx = 11.8f * unit
                val cy = 12f * unit
                drawArc(
                    color = tint.copy(alpha = spec.innerAlpha),
                    startAngle = -44f,
                    sweepAngle = 88f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke,
                )
            }

            // Outer sound wave arc
            if (spec.outerAlpha > 0.01f) {
                val r = spec.outerRadius * unit
                val cx = 11.8f * unit
                val cy = 12f * unit
                drawArc(
                    color = tint.copy(alpha = spec.outerAlpha),
                    startAngle = -52f,
                    sweepAngle = 104f,
                    useCenter = false,
                    topLeft = Offset(cx - r, cy - r),
                    size = Size(r * 2f, r * 2f),
                    style = stroke,
                )
            }
        }

        // Diagonal mute slash drawn smoothly from top-left to bottom-right
        if (spec.slashProgress > 0.01f) {
            val sx = 4.0f * unit
            val sy = 4.0f * unit
            val ex = lerp(4.0f, 20.0f, spec.slashProgress) * unit
            val ey = lerp(4.0f, 20.0f, spec.slashProgress) * unit
            drawLine(
                color = tint,
                start = Offset(sx, sy),
                end = Offset(ex, ey),
                strokeWidth = strokeWidth,
                cap = StrokeCap.Round,
            )
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

private const val VIEWPORT = 24f
