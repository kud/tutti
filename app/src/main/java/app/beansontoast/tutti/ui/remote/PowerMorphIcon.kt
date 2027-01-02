package app.beansontoast.tutti.ui.remote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.motion.Motion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** One power-toggle animation pulse triggered directly on the Power button icon. */
internal data class PowerPulse(val id: Long, val on: Boolean)

/**
 * Pure-line geometry for [PowerMorphIcon] in the 24x24 icon viewport so tests can verify the
 * resting Power geometry, wake smile, and sleep expression stay bounded and symmetric.
 */
internal data class PowerArcSpec(
    val startAngle: Float,
    val sweepAngle: Float,
    val centerY: Float,
    val radius: Float,
)

internal fun powerArcSpec(on: Boolean, morph: Float): PowerArcSpec {
    val t = morph.coerceIn(0f, 1f)
    val targetHalfSweep = if (on) WAKE_HALF_SWEEP else SLEEP_HALF_SWEEP
    val halfSweep = lerp(REST_HALF_SWEEP, targetHalfSweep, t)
    val centerY = lerp(12f, if (on) 11.2f else 11.8f, t)
    val radius = lerp(8f, if (on) 7.6f else 7.2f, t)
    return PowerArcSpec(
        startAngle = 90f - halfSweep,
        sweepAngle = halfSweep * 2f,
        centerY = centerY,
        radius = radius,
    )
}

/**
 * The Power button's icon drawn with pure vector strokes matching `ic_power.xml` at rest, then
 * smoothly morphing its own lines on power-on (into a winking smile) or power-off (into peaceful
 * closed eyelids with a small drawn "z") before returning seamlessly to the normal Power symbol.
 * Respects [LocalReducedMotion]: stays static as the crisp Power icon when reduced motion is on.
 */
@Composable
internal fun PowerMorphIcon(
    pulse: PowerPulse?,
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
) {
    val reduced = LocalReducedMotion.current
    var activeOn by remember { mutableStateOf(true) }
    val morph = remember { Animatable(0f) }
    val wink = remember { Animatable(0f) }
    val zDraw = remember { Animatable(0f) }
    val zAlpha = remember { Animatable(0f) }

    LaunchedEffect(pulse?.id, reduced) {
        if (pulse == null || reduced) {
            morph.snapTo(0f)
            wink.snapTo(0f)
            zDraw.snapTo(0f)
            zAlpha.snapTo(0f)
            return@LaunchedEffect
        }
        // If a second tap arrives mid-morph in the opposite direction, briefly settle back before morphing.
        if (morph.value > 0.05f && activeOn != pulse.on) {
            wink.snapTo(0f)
            zAlpha.snapTo(0f)
            zDraw.snapTo(0f)
            morph.animateTo(0f, tween(160, easing = Motion.Emphasized))
        }
        activeOn = pulse.on
        wink.snapTo(0f)
        zDraw.snapTo(0f)
        zAlpha.snapTo(0f)

        if (pulse.on) {
            // Wake: Power strokes morph into a smiling face, right eye gives a quick wink, then returns.
            morph.animateTo(1f, tween(WAKE_MORPH_MS, easing = Motion.Emphasized))
            delay(80L)
            wink.animateTo(1f, tween(WINK_CLOSE_MS, easing = FastOutSlowInEasing))
            delay(WINK_HOLD_MS)
            wink.animateTo(0f, tween(WINK_OPEN_MS, easing = FastOutSlowInEasing))
            delay(180L)
            morph.animateTo(0f, tween(RETURN_MORPH_MS, easing = Motion.Emphasized))
        } else {
            // Sleep: Power strokes fold into closed eyelids + small drawn "z", then return to Power.
            morph.animateTo(1f, tween(SLEEP_MORPH_MS, easing = Motion.Emphasized))
            launch { zAlpha.animateTo(1f, tween(140)) }
            zDraw.animateTo(1f, tween(Z_DRAW_MS, easing = FastOutSlowInEasing))
            delay(SLEEP_HOLD_MS)
            zAlpha.animateTo(0f, tween(180))
            morph.animateTo(0f, tween(RETURN_MORPH_MS, easing = Motion.Emphasized))
            zDraw.snapTo(0f)
        }
    }

    val eyePath = remember { Path() }
    val zPath = remember { Path() }

    Canvas(modifier.size(size)) {
        val unit = this.size.minDimension / VIEWPORT
        val strokeWidth = 2f * unit
        val stroke = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val t = morph.value
        val w = wink.value
        val arc = powerArcSpec(activeOn, t)
        val tilt = if (activeOn) w * 5f else -7f * t

        rotate(degrees = tilt, pivot = center) {
            // 1. Power open ring <-> Wake smile / Sleep calm mouth
            drawArc(
                color = tint,
                startAngle = arc.startAngle,
                sweepAngle = arc.sweepAngle,
                useCenter = false,
                topLeft = Offset((12f - arc.radius) * unit, (arc.centerY - arc.radius) * unit),
                size = Size(arc.radius * 2f * unit, arc.radius * 2f * unit),
                style = stroke,
            )

            // 2. Power vertical stem <-> Left & right eyes (winking on wake, closed curves on sleep)
            if (activeOn) {
                // Left eye: vertical stem (12, 3.8..12.2) -> crisp vertical pill eye (8.2, 7.2..10.4)
                val lx = lerp(12f, 8.2f, t)
                val ly1 = lerp(STEM_TOP, 7.2f, t)
                val ly2 = lerp(STEM_BOTTOM, 10.4f, t)
                drawLine(
                    color = tint,
                    start = Offset(lx * unit, ly1 * unit),
                    end = Offset(lx * unit, ly2 * unit),
                    strokeWidth = strokeWidth,
                    cap = StrokeCap.Round,
                )

                // Right eye: splits to (15.8, 7.2..10.4), then bends into a happy arch ◠ during wink
                val rxBase = lerp(12f, 15.8f, t)
                val ry1Base = lerp(STEM_TOP, 7.2f, t)
                val ry2Base = lerp(STEM_BOTTOM, 10.4f, t)
                val ryMidBase = (ry1Base + ry2Base) * 0.5f

                val rx1 = lerp(rxBase, 13.6f, w)
                val ry1 = lerp(ry1Base, 9.5f, w)
                val rcx = lerp(rxBase, 15.8f, w)
                val rcy = lerp(ryMidBase, 6.5f, w)
                val rx2 = lerp(rxBase, 18.0f, w)
                val ry2 = lerp(ry2Base, 9.5f, w)

                eyePath.reset()
                eyePath.moveTo(rx1 * unit, ry1 * unit)
                eyePath.quadraticTo(rcx * unit, rcy * unit, rx2 * unit, ry2 * unit)
                drawPath(eyePath, color = tint, style = stroke)
            } else {
                // Left closed eyelid ◡: vertical stem -> downward curve (5.4, 10.2) via (7.8, 13.4) to (10.2, 10.2)
                eyePath.reset()
                eyePath.moveTo(lerp(12f, 5.4f, t) * unit, lerp(STEM_TOP, 10.2f, t) * unit)
                eyePath.quadraticTo(
                    lerp(12f, 7.8f, t) * unit,
                    lerp(STEM_MID, 13.4f, t) * unit,
                    lerp(12f, 10.2f, t) * unit,
                    lerp(STEM_BOTTOM, 10.2f, t) * unit,
                )
                drawPath(eyePath, color = tint, style = stroke)

                // Right closed eyelid ◡: vertical stem -> downward curve (13.8, 10.2) via (16.2, 13.4) to (18.6, 10.2)
                eyePath.reset()
                eyePath.moveTo(lerp(12f, 13.8f, t) * unit, lerp(STEM_TOP, 10.2f, t) * unit)
                eyePath.quadraticTo(
                    lerp(12f, 16.2f, t) * unit,
                    lerp(STEM_MID, 13.4f, t) * unit,
                    lerp(12f, 18.6f, t) * unit,
                    lerp(STEM_BOTTOM, 10.2f, t) * unit,
                )
                drawPath(eyePath, color = tint, style = stroke)
            }
        }

        // 3. Sleep-only progressive single-line "z" floating gently at the top-right corner
        if (!activeOn && zAlpha.value > 0.01f && zDraw.value > 0.01f) {
            val lift = -1.2f * zDraw.value
            val p0 = Offset(16.6f * unit, (3.6f + lift) * unit)
            val p1 = Offset(20.4f * unit, (3.6f + lift) * unit)
            val p2 = Offset(16.6f * unit, (7.0f + lift) * unit)
            val p3 = Offset(20.4f * unit, (7.0f + lift) * unit)

            val seg = zDraw.value * 3f
            zPath.reset()
            zPath.moveTo(p0.x, p0.y)
            val s1 = seg.coerceIn(0f, 1f)
            zPath.lineTo(lerp(p0.x, p1.x, s1), lerp(p0.y, p1.y, s1))
            if (seg > 1f) {
                val s2 = (seg - 1f).coerceIn(0f, 1f)
                zPath.lineTo(lerp(p1.x, p2.x, s2), lerp(p1.y, p2.y, s2))
            }
            if (seg > 2f) {
                val s3 = (seg - 2f).coerceIn(0f, 1f)
                zPath.lineTo(lerp(p2.x, p3.x, s3), lerp(p2.y, p3.y, s3))
            }
            drawPath(
                path = zPath,
                color = tint.copy(alpha = zAlpha.value),
                style = Stroke(width = 1.55f * unit, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}

private fun lerp(start: Float, end: Float, fraction: Float): Float = start + (end - start) * fraction

private const val VIEWPORT = 24f
private const val REST_HALF_SWEEP = 135f
private const val WAKE_HALF_SWEEP = 58f
private const val SLEEP_HALF_SWEEP = 22f
private const val STEM_TOP = 3.8f
private const val STEM_BOTTOM = 12.2f
private const val STEM_MID = (STEM_TOP + STEM_BOTTOM) * 0.5f

private const val WAKE_MORPH_MS = 300
private const val WINK_CLOSE_MS = 140
private const val WINK_HOLD_MS = 170L
private const val WINK_OPEN_MS = 140
private const val SLEEP_MORPH_MS = 320
private const val Z_DRAW_MS = 340
private const val SLEEP_HOLD_MS = 320L
private const val RETURN_MORPH_MS = 320
