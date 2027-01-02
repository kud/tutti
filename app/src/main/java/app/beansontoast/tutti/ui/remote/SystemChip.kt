package app.beansontoast.tutti.ui.remote

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.graphics.StrokeCap
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import app.beansontoast.tutti.ui.common.LocalChipNudge
import app.beansontoast.tutti.ui.motion.Motion
import app.beansontoast.tutti.ui.motion.snappyOrFade
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.Link
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.ui.common.AppIcon

private fun Link.isDown() = this == Link.UNREACHABLE || this == Link.NEEDS_PAIRING

/**
 * "Salon · BRAVIA 8 + Bar 9" with one status dot. Splits into two lines only when exactly
 * one device drops ("Bar 9 injoignable").
 */
@Composable
fun SystemChip(
    state: TuttiUiState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    showNow: Boolean = true,
    /** Where the keys go when that isn't simply the TV over the network ([targetWords]): the second line says it. */
    keysGo: String? = null,
) {
    val tv = state.devices.tv
    val bar = state.devices.bar
    // The shown link (TvLinkRule): the link as it is. A drop reads "Reconnecting…" at once, with the
    // working ring, never the down mark before give-up (Iris, 2026-11-07).
    // The bar on its own with the TV known asleep: a sleeping TV is not a fault, so its silent
    // link reads neither "unreachable" nor "Connecting…"; the chip says "on standby" instead.
    val tvAsleepAlone = barAlone(state)?.tvAsleep == true
    val tvLink = when {
        tv == null -> Link.ABSENT
        tvAsleepAlone -> Link.ONLINE
        else -> state.links.tvShown.link
    }
    val barLink = if (bar != null) state.links.bar else Link.ABSENT
    val configured = listOfNotNull(tv?.let { it.name to tvLink }, bar?.let { it.name to barLink })
    val down = configured.filter { it.second.isDown() }
    val dotState = when {
        configured.isEmpty() -> DotState.NONE
        down.size == configured.size -> DotState.DOWN
        down.isNotEmpty() -> DotState.PARTIAL
        // Waking the TV: the open ring until it answers, then the full dot (motion spec).
        configured.any { it.second == Link.CONNECTING } || (state.waking && tv != null) -> DotState.CONNECTING
        else -> DotState.ONLINE
    }
    val dotTarget = when (dotState) {
        DotState.NONE -> MaterialTheme.colorScheme.outline
        DotState.DOWN -> MaterialTheme.colorScheme.error
        // Scheme roles, so the dot follows dynamic colour and keeps its contrast in both themes;
        // the state itself is told by shape (dot, open ring, hollow) and the chip's words.
        DotState.PARTIAL, DotState.CONNECTING -> MaterialTheme.colorScheme.tertiary
        DotState.ONLINE -> MaterialTheme.colorScheme.secondary
    }
    val nudge = LocalChipNudge.current
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(nudge.pokes) {
        if (nudge.pokes == 0) return@LaunchedEffect
        pulse.animateTo(NUDGE_LAYER, tween(Motion.FADE_OUT))
        pulse.animateTo(0f, tween(Motion.LONG))
    }
    val pulseColor = MaterialTheme.colorScheme.onSurface
    val dot by animateColorAsState(dotTarget, snappyOrFade(), label = "dot")
    // The open ring closes into the full dot with one pulse out of it; none under reduced motion.
    val reduced = LocalReducedMotion.current
    val landed = remember { Animatable(0f) }
    var lastDot by remember { mutableStateOf(dotState) }
    LaunchedEffect(dotState) {
        val was = lastDot
        lastDot = dotState
        if (was == DotState.CONNECTING && dotState == DotState.ONLINE && !reduced) {
            landed.snapTo(0f)
            landed.animateTo(1f, tween(LANDED_PULSE_MS, easing = Motion.Emphasized))
            landed.snapTo(0f)
        }
    }
    val room = stringResource(R.string.system_room)
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier.drawWithContent {
            drawContent()
            if (pulse.value > 0f) drawRoundRect(pulseColor.copy(alpha = pulse.value), cornerRadius = CornerRadius(24.dp.toPx()))
        },
    ) {
        Row(Modifier.padding(start = 16.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            // Ring to dot (and back) is a short fade between shapes; the colour follows on its own.
            Crossfade(
                dotState,
                Modifier.size(12.dp).drawBehind {
                    val p = landed.value
                    if (p > 0f) drawCircle(dot, size.minDimension / 2f * (1f + 1.2f * p), style = Stroke(1.5.dp.toPx()), alpha = 1f - p)
                },
                animationSpec = tween(Motion.SHORT),
                label = "dotShape",
            ) { shape ->
                StatusDot(shape, dot, Modifier.size(12.dp), turning = !reduced)
            }
            Spacer(Modifier.width(8.dp))
            // The chip is always two lines tall, whatever it has to say: a silent ghost of both
            // lines holds the height, so connecting, landing or losing a device never moves the
            // remote below it. With a device set up both lines are always filled, so the name never
            // slides between the middle and the top (Erwann, 2026-12-28); only "No device" is centred.
            Box(contentAlignment = Alignment.CenterStart) {
                Column(Modifier.alpha(0f).clearAndSetSemantics {}) {
                    Text(" ", style = MaterialTheme.typography.titleSmall, maxLines = 1)
                    Text(" ", style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Column {
                    if (configured.isEmpty()) {
                        Text(stringResource(R.string.system_no_device), style = MaterialTheme.typography.titleSmall)
                    } else if (down.size == 1 && configured.size == 2) {
                        val healthy = configured.first { !it.second.isDown() }
                        val (name, link) = down.first()
                        Text("$room · ${healthy.first}", style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = if (link == Link.NEEDS_PAIRING) {
                                stringResource(R.string.system_needs_pairing, name)
                            } else {
                                stringResource(R.string.system_unreachable, name)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 1,
                        )
                    } else {
                        Text(
                            text = "$room · " + configured.joinToString(" + ") { it.first },
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (dotState == DotState.DOWN) {
                            Text(
                                stringResource(R.string.system_nothing_reachable),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                maxLines = 1,
                            )
                        } else if (dotState == DotState.CONNECTING) {
                            // The words carry the state with the ring's shape; the colour only follows.
                            Text(
                                stringResource(
                                    if (tv != null && state.links.tvShown.reconnecting) R.string.system_reconnecting_tv else R.string.system_connecting,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        } else if (tvAsleepAlone && tv != null) {
                            Text(
                                stringResource(R.string.system_tv_standby, tv.name),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        } else {
                            // What is on screen: the tuner's channel and programme, an input, or the
                            // app the catalogue knows (daily-state: now playing). Text says it all;
                            // the app's icon is decoration beside its name. While the now-showing
                            // card says it ([showNow] off), or with nothing to name, the line
                            // stays and says "Connected".
                            val now = nowShowing(state)?.takeIf { showNow && keysGo == null }
                            if (now == null) {
                                Text(
                                    keysGo ?: stringResource(R.string.system_connected),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            } else {
                                val what = when (now) {
                                    is NowShowing.Channel -> now.text ?: stringResource(R.string.system_tv_channel)
                                    is NowShowing.Input -> now.title
                                    is NowShowing.App -> now.name
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (now is NowShowing.App) {
                                        AppIcon(
                                            name = now.name,
                                            iconPath = state.appIcons[now.packageName],
                                            packageName = now.packageName,
                                            size = 14.dp,
                                            corner = 3.dp,
                                        )
                                        Spacer(Modifier.width(4.dp))
                                    }
                                    Text(
                                        stringResource(R.string.system_current_app, what),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private enum class DotState { NONE, ONLINE, CONNECTING, PARTIAL, DOWN }

/**
 * Online is a filled dot, connecting an open ring that turns once every 900 ms (with
 * "Connecting…"), one device down a half-filled dot (with the second line), all down a slashed
 * ring (with "Nothing reachable"). Under reduced motion ([turning] off) the open ring holds still:
 * its shape and the words already say it (the splash notes, 2026-10-24).
 */
@Composable
private fun StatusDot(state: DotState, color: Color, modifier: Modifier = Modifier, turning: Boolean = true) {
    val turn = if (state == DotState.CONNECTING && turning) {
        rememberInfiniteTransition(label = "dot").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(durationMillis = CONNECTING_TURN_MS, easing = LinearEasing)),
            label = "turn",
        ).value
    } else {
        0f
    }
    Canvas(modifier) {
        val width = 1.5.dp.toPx()
        val radius = size.minDimension / 2f - width / 2f
        val ring = Stroke(width)
        when (state) {
            DotState.ONLINE -> drawCircle(color)
            DotState.NONE -> drawCircle(color, radius, style = ring)
            DotState.CONNECTING -> rotate(turn) {
                drawArc(
                    color,
                    startAngle = -90f,
                    sweepAngle = 270f,
                    useCenter = false,
                    topLeft = Offset(center.x - radius, center.y - radius),
                    size = Size(radius * 2f, radius * 2f),
                    style = Stroke(width, cap = StrokeCap.Round),
                )
            }
            DotState.PARTIAL -> {
                drawCircle(color, radius, style = ring)
                drawArc(color, 90f, 180f, useCenter = true, topLeft = Offset(center.x - radius, center.y - radius), size = Size(radius * 2f, radius * 2f))
            }
            DotState.DOWN -> {
                drawCircle(color, radius, style = ring)
                val arm = radius * 0.7f
                drawLine(color, center + Offset(-arm, arm), center + Offset(arm, -arm), width, StrokeCap.Round)
            }
        }
    }
}

private const val NUDGE_LAYER = 0.16f

/** One turn of the connecting ring (the splash notes). */
private const val CONNECTING_TURN_MS = 900

/** The pulse out of the dot when the connection lands. */
private const val LANDED_PULSE_MS = 220
