package app.beansontoast.tutti.ui.remote

import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.ui.common.TuttiSheet
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.style.TextAlign
import app.beansontoast.tutti.ui.motion.snappyOrFade
import android.Manifest
import android.app.Activity
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.beansontoast.tutti.R
import app.beansontoast.tutti.ui.common.LocalMessages
import app.beansontoast.tutti.ui.common.LocalChipNudge
import app.beansontoast.tutti.ui.common.downFill
import app.beansontoast.tutti.ui.common.downInk
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.protocol.atv.VoiceEvent
import app.beansontoast.tutti.protocol.atv.VoiceFailure
import app.beansontoast.tutti.protocol.atv.VoiceState
import app.beansontoast.tutti.ui.common.rememberHaptics
import app.beansontoast.tutti.ui.common.rememberProblemReporter

private enum class Hold { NONE, TALKING, CANCELLING }

/**
 * Hold to talk to the TV's assistant: press opens the mic and the TV's voice session, release
 * sends, sliding off the button cancels (a tick when crossing the edge). A tap shorter than
 * [MIN_HOLD_MS] cancels and explains the gesture. The mic closes on release, cancel, failure,
 * the 15 s cap, leaving the screen and the app going to the background.
 *
 * The microphone permission is asked on first use only, after a one-line rationale.
 */
@Composable
fun VoiceButton(
    controller: TuttiController,
    /** The TV's link isn't up (controlLink): the down dress, and a press bumps and opens nothing. */
    down: Boolean,
    /** Why, for TalkBack: "Connecting to the TV", "BRAVIA 8 unreachable". */
    downReason: String? = null,
    size: Dp = 56.dp,
    modifier: Modifier = Modifier,
    /** Drawn as a dock pin, with this name under the glyph ([app.beansontoast.tutti.ui.common.TonalRoundButton]'s `pinLabel`). */
    pinLabel: String? = null,
) {
    val nudge = LocalChipNudge.current
    val context = LocalContext.current
    val resources = LocalResources.current
    val haptics = rememberHaptics()
    val voice by controller.voice.collectAsState()
    var hold by remember { mutableStateOf(Hold.NONE) }
    val reportProblem = rememberProblemReporter()
    val messages = LocalMessages.current
    var rationale by remember { mutableStateOf(false) }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val text = when {
            granted -> R.string.voice_hold_hint
            else -> R.string.voice_permission_denied
        }
        messages?.show(resources.getString(text))
    }

    val isDown by rememberUpdatedState(down)

    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        if (hold != Hold.NONE) {
            hold = Hold.NONE
            controller.cancelVoice()
        }
    }
    DisposableEffect(controller) {
        onDispose { controller.cancelVoice() }
    }

    LaunchedEffect(controller) {
        controller.voiceEvents.collect { event ->
            when (event) {
                VoiceEvent.LISTENING -> haptics.tick()
                VoiceEvent.CAPPED -> {
                    haptics.bump()
                    hold = Hold.NONE
                    messages?.show(resources.getString(R.string.voice_capped))
                }
                VoiceEvent.SENT, VoiceEvent.CANCELLED -> Unit
            }
        }
    }

    LaunchedEffect(voice) {
        val failed = voice as? VoiceState.Failed ?: return@LaunchedEffect
        hold = Hold.NONE
        haptics.bump()
        val text = when (failed.reason) {
            VoiceFailure.NOT_CONNECTED -> R.string.voice_not_connected
            VoiceFailure.UNSUPPORTED -> R.string.voice_unsupported
            VoiceFailure.NO_REPLY -> R.string.voice_no_reply
            VoiceFailure.DISCONNECTED -> R.string.voice_disconnected
        }
        reportProblem(resources.getString(text), controller.failureDetail("voice: hold to talk", outcome = failed.reason.name))
        controller.clearVoiceFailure()
    }

    val slop = with(LocalDensity.current) { CANCEL_SLOP.toPx() }
    val scheme = MaterialTheme.colorScheme
    val talking = hold == Hold.TALKING
    val corner by animateIntAsState(if (hold != Hold.NONE) 30 else 50, snappyOrFade(), label = "corner")
    val scale by animateFloatAsState(
        when (hold) {
            Hold.TALKING -> 1.12f
            Hold.CANCELLING -> 0.92f
            Hold.NONE -> 1f
        },
        snappyOrFade(),
        label = "scale",
    )
    val rest = if (pinLabel != null) scheme.surfaceContainerHigh else scheme.secondaryContainer
    val container by animateColorAsState(
        if (down) downFill(rest) else when (hold) {
            Hold.TALKING -> scheme.primary
            Hold.CANCELLING -> scheme.errorContainer
            Hold.NONE -> rest
        },
        snappyOrFade(),
        label = "container",
    )
    val content = if (down) downInk(if (pinLabel != null) scheme.onSurfaceVariant else scheme.onSecondaryContainer) else when (hold) {
        Hold.TALKING -> scheme.onPrimary
        Hold.CANCELLING -> scheme.onErrorContainer
        Hold.NONE -> if (pinLabel != null) scheme.onSurfaceVariant else scheme.onSecondaryContainer
    }
    val voiceShape: androidx.compose.ui.graphics.Shape =
        if (pinLabel != null) RoundedCornerShape(app.beansontoast.tutti.ui.common.PIN_CORNER) else RoundedCornerShape(percent = corner)
    val label = stringResource(R.string.voice_button)
    val listeningLabel = stringResource(R.string.voice_listening)
    val startLabel = stringResource(R.string.voice_action_start)
    val sendLabel = stringResource(R.string.voice_action_send)
    val cancelLabel = stringResource(R.string.voice_action_cancel)

    Box(
        modifier = modifier
            .then(if (pinLabel != null) Modifier.heightIn(min = app.beansontoast.tutti.ui.common.PIN_MIN_HEIGHT) else Modifier.size(size))
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val outline = voiceShape.createOutline(this.size, layoutDirection, this)
                drawOutline(outline, container)
            }
            .clip(voiceShape)
            .semantics {
                contentDescription = label
                when {
                    downReason != null -> stateDescription = downReason
                    talking -> stateDescription = listeningLabel
                }
                // TalkBack can't hold and release, so it gets a toggle: activate to start talking,
                // again to send, or the Cancel action to drop it. Down, it offers nothing.
                if (downReason == null && !down) {
                    onClick(label = if (talking) sendLabel else startLabel) {
                        when {
                            talking -> {
                                hold = Hold.NONE
                                haptics.click()
                                controller.finishVoice()
                            }
                            !controller.micGranted() -> rationale = true
                            else -> {
                                haptics.select()
                                hold = Hold.TALKING
                                controller.startVoice()
                            }
                        }
                        true
                    }
                    if (talking) {
                        customActions = listOf(
                            CustomAccessibilityAction(cancelLabel) {
                                hold = Hold.NONE
                                controller.cancelVoice()
                                true
                            },
                        )
                    }
                }
            }
            .pointerInput(controller) {
                awaitEachGesture {
                    val down = awaitFirstDown()
                    down.consume()
                    if (isDown) {
                        // As every down control: a bump, the chip nudged to say why, nothing sent.
                        haptics.bump()
                        nudge.poke()
                        return@awaitEachGesture
                    }
                    if (!controller.micGranted()) {
                        rationale = true
                        return@awaitEachGesture
                    }
                    val pressedAt = SystemClock.uptimeMillis()
                    haptics.select()
                    hold = Hold.TALKING
                    controller.startVoice()
                    var cancelled = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id }
                        if (change == null) {
                            cancelled = true
                            break
                        }
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        val p = change.position
                        val outside = p.x < -slop || p.y < -slop ||
                            p.x > this.size.width + slop || p.y > this.size.height + slop
                        val next = if (outside) Hold.CANCELLING else Hold.TALKING
                        if (next != hold && hold != Hold.NONE) {
                            haptics.tick()
                            hold = next
                        }
                        change.consume()
                    }
                    val wasCancelling = hold == Hold.CANCELLING
                    val stillHeld = hold != Hold.NONE
                    hold = Hold.NONE
                    when {
                        // Capped or failed while held: the session is already closed.
                        !stillHeld -> Unit
                        cancelled || wasCancelling -> controller.cancelVoice()
                        SystemClock.uptimeMillis() - pressedAt < MIN_HOLD_MS -> {
                            controller.cancelVoice()
                            messages?.show(resources.getString(R.string.voice_hold_hint))
                        }
                        else -> {
                            haptics.click()
                            controller.finishVoice()
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (pinLabel != null) {
            app.beansontoast.tutti.ui.common.PinKeyFace(R.drawable.ic_mic, null, pinLabel, content)
        } else {
            Icon(painterResource(R.drawable.ic_mic), contentDescription = null, tint = content)
        }
        if (hold != Hold.NONE) {
            val lift = with(LocalDensity.current) { -(size + 20.dp).roundToPx() }
            Popup(alignment = Alignment.TopCenter, offset = IntOffset(0, lift)) {
                Text(
                    text = stringResource(if (talking) R.string.voice_listening else R.string.voice_release_to_cancel),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (talking) scheme.onPrimaryContainer else scheme.onErrorContainer,
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (talking) scheme.primaryContainer else scheme.errorContainer)
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }

    if (rationale) {
        val activity = context as? Activity
        AlertDialog(
            onDismissRequest = { rationale = false },
            title = { Text(stringResource(R.string.voice_permission_title)) },
            text = { Text(stringResource(R.string.voice_permission_rationale)) },
            confirmButton = {
                TextButton(onClick = {
                    rationale = false
                    if (activity != null) permission.launch(Manifest.permission.RECORD_AUDIO)
                }) { Text(stringResource(R.string.voice_permission_continue)) }
            },
            dismissButton = {
                TextButton(onClick = { rationale = false }) { Text(stringResource(R.string.voice_permission_not_now)) }
            },
        )
    }
}

/** Below this, a press reads as a tap: nothing is sent. */
private const val MIN_HOLD_MS = 300L

/** How far past the button's edge the finger may drift before release cancels. */
private val CANCEL_SLOP = 24.dp

/**
 * The mic from the ⋮ while no pin holds it (2026-10-29: the row joined the dock, and he may unpin
 * the mic): the same hold-to-talk key, large, under its name and one line saying how it works.
 */
@Composable
fun VoiceSheet(state: TuttiUiState, controller: TuttiController, onDismiss: () -> Unit) {
    val tv = state.controlLink(Owner.TV)
    val reason = controlLinkReason(tv, Owner.TV, state)
    TuttiSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(stringResource(R.string.row_voice), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.height(8.dp))
            Text(
                reason ?: stringResource(R.string.voice_sheet_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(56.dp))
            VoiceButton(controller = controller, down = tv.down, downReason = reason, size = 88.dp)
            Spacer(Modifier.height(32.dp))
        }
    }
}
