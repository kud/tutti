package app.beansontoast.tutti.ui.remote

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.speech.RecognizerIntent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.ui.common.MessageKind
import app.beansontoast.tutti.ui.common.LocalMessages
import app.beansontoast.tutti.platform.data.PadMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import app.beansontoast.tutti.protocol.atv.ImeField
import app.beansontoast.tutti.protocol.atv.V2Key
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.common.PressStyle
import app.beansontoast.tutti.ui.common.ValueTag
import app.beansontoast.tutti.ui.common.rememberHaptics
import app.beansontoast.tutti.ui.common.rememberPressSource
import app.beansontoast.tutti.ui.motion.Motion
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The full input view: while the TV has a text field, tutti stops being a remote and becomes
 * the field. The TV's label as the title, the text big and mirrored live, Enter, arrows to move
 * on the TV; with the phone keyboard down, a D-pad takes its space. A state of [RemoteScreen]:
 * [mode] and [phase] come from [InputRules], every keystroke goes out at once as the whole value.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InputView(
    field: ImeField?,
    mode: InputMode,
    phase: FieldPhase,
    tvName: String,
    volume: Int?,
    onText: (String) -> Unit,
    onEnter: () -> Unit,
    onKey: (Int) -> Unit,
    onSelectHold: (Boolean) -> Unit,
    /** An arrow held on the D-pad ([Pad]'s onDirectionHold). */
    onDirectionHold: (code: Int, down: Boolean) -> Boolean = { _, _ -> false },
    onHoldRenew: () -> Unit = {},
    onLeave: () -> Unit,
    onTypingChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    /** Text goes to the TV as key presses (no input session there): the status line says so. */
    byKeys: Boolean = false,
    /** Bumped by [app.beansontoast.tutti.protocol.atv.RemoteSession] only on TV-originated field updates. */
    tvVersion: Int = 0,
    /** Matches [Hand.padOnRight] from the main remote so the thumb stays on the same side. */
    padOnRight: Boolean = true,
) {
    val haptics = rememberHaptics()
    val resources = LocalResources.current
    val messages = LocalMessages.current
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val clipboard = LocalClipboardManager.current
    val reduced = LocalReducedMotion.current
    val imeVisible = WindowInsets.isImeVisible
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val live = phase == FieldPhase.LIVE
    // Waiting is typable too: opened from the Keyboard key before the TV said it has a field,
    // the first character goes out with the counters the TV gave on focus, and its echo makes
    // the field live (RemoteSession). Erwann, 2026-10-25: show it, and type, from the start.
    val typable = live || phase == FieldPhase.WAITING
    var focused by remember { mutableStateOf(false) }
    var undo by remember { mutableStateOf<String?>(null) }
    var value by remember {
        val initial = field?.text.orEmpty()
        mutableStateOf(TextFieldValue(initial, TextRange(initial.length)))
    }

    // Once the user edits this field on the phone, the phone's text box is the single source of
    // truth while the phone keyboard is up (or right after a local edit): TV echoes never yank the
    // cursor, break Gboard composition, or undo spaces/backspaces/autocorrect. Only initial
    // pre-filled text (before local edits), a genuinely new field, or a TV-side change while the
    // phone keyboard is dismissed updates the field from the TV.
    var userEdited by remember { mutableStateOf(false) }
    var lastLabel by remember { mutableStateOf(field?.label.orEmpty()) }
    var lastLocalEditMs by remember { mutableStateOf(0L) }
    var lastTvVersion by remember { mutableIntStateOf(tvVersion) }
    LaunchedEffect(tvVersion) {
        if (tvVersion == lastTvVersion) return@LaunchedEffect
        lastTvVersion = tvVersion
        val current = field ?: return@LaunchedEffect
        val phoneOwnsField = userEdited &&
            (imeVisible || android.os.SystemClock.uptimeMillis() - lastLocalEditMs < TV_ECHO_GRACE_MS)
        if (!phoneOwnsField && current.text != value.text && value.composition == null) {
            value = TextFieldValue(current.text, TextRange(current.selectionEnd.coerceIn(0, current.text.length)))
            lastLabel = current.label
        }
    }
    // A new field took over in place: adopt its text only when it is genuinely a new field
    // (empty field like Email -> Password, a different field label, or before local edits).
    // Never yank the field or wipe Undo when a TV live-search re-announces the current field.
    LaunchedEffect(mode.handOvers) {
        if (mode.handOvers == 0) return@LaunchedEffect
        val text = field?.text.orEmpty()
        val nextLabel = field?.label.orEmpty()
        val labelChanged = nextLabel.isNotEmpty() && nextLabel != lastLabel
        if (text.isEmpty() || !userEdited || labelChanged) {
            value = TextFieldValue(text, TextRange(text.length))
            userEdited = false
            lastLabel = nextLabel
            if (labelChanged || text.isNotEmpty()) undo = null
            haptics.select()
        }
    }
    var lastPhase by remember { mutableStateOf<FieldPhase?>(null) }
    LaunchedEffect(phase) {
        val was = lastPhase
        lastPhase = phase
        when (phase) {
            FieldPhase.LIVE -> {
                focus.requestFocus()
                keyboard?.show()
            }
            FieldPhase.CLOSED -> {
                keyboard?.hide()
                if (mode.sent) haptics.confirm()
            }
            // Once, not per keystroke.
            FieldPhase.UNREACHABLE -> if (was != null) haptics.reject()
            FieldPhase.WAITING -> if (mode.origin == InputOrigin.KEY) {
                focus.requestFocus()
                keyboard?.show()
            }
        }
    }
    // The rail is gone, so a hardware volume press shows its value for a moment.
    var shownVolume by remember { mutableStateOf<Int?>(null) }
    var lastVolume by remember { mutableStateOf(volume) }
    LaunchedEffect(volume) {
        val was = lastVolume
        lastVolume = volume
        if (volume == null || was == null || volume == was) return@LaunchedEffect
        haptics.tick()
        shownVolume = volume
        delay(VOLUME_TAG_MS)
        shownVolume = null
    }
    DisposableEffect(Unit) {
        onDispose { onTypingChange(false) }
    }
    BackHandler {
        when (InputRules.back(imeVisible)) {
            BackAction.HIDE_KEYBOARD -> keyboard?.hide()
            BackAction.LEAVE -> onLeave()
        }
    }

    fun replace(text: String) {
        userEdited = true
        lastLocalEditMs = android.os.SystemClock.uptimeMillis()
        value = TextFieldValue(text, TextRange(text.length))
        onText(text)
    }

    val dictate = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (result.resultCode == Activity.RESULT_OK && !spoken.isNullOrBlank()) {
            if (value.text.isNotEmpty()) undo = value.text
            replace(join(value.text, spoken))
        }
    }

    fun leaveToRemote() {
        keyboard?.hide()
        onLeave()
    }

    val label = field?.label?.takeIf { it.isNotBlank() } ?: stringResource(R.string.keyboard_label_default)

    val header: @Composable (Modifier) -> Unit = { m ->
        val scheme = MaterialTheme.colorScheme
        val backPress = rememberPressSource(PressStyle.KEY) { haptics.click() }
        Row(m, verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(50))
                    .background(scheme.surfaceContainerHigh)
                    .clickable(
                        interactionSource = backPress.interaction,
                        indication = LocalIndication.current,
                        onClickLabel = stringResource(R.string.keyboard_back),
                    ) { leaveToRemote() }
                    .semantics { contentDescription = resources.getString(R.string.keyboard_back) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_back),
                    contentDescription = null,
                    tint = scheme.onSurface,
                    modifier = Modifier.size(20.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = label,
                    transitionSpec = { fadeIn(tween(Motion.SHORT)) togetherWith fadeOut(tween(Motion.SHORT)) },
                    label = "field label",
                ) { text ->
                    Text(text, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                StatusLine(phase, mode.sent, tvName, byKeys)
            }
        }
    }

    @Composable
    fun SoftActionPill(
        labelText: String,
        iconRes: Int,
        enabled: Boolean,
        accented: Boolean = false,
        onClick: () -> Unit,
    ) {
        val scheme = MaterialTheme.colorScheme
        val press = rememberPressSource(PressStyle.ROW) { haptics.click() }
        val background = when {
            !enabled -> scheme.surfaceContainerHigh.copy(alpha = 0.55f)
            accented -> scheme.secondaryContainer
            else -> scheme.surfaceContainerHigh
        }
        val iconTint = when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
            accented -> scheme.onSecondaryContainer
            else -> scheme.primary
        }
        val textTint = when {
            !enabled -> scheme.onSurfaceVariant.copy(alpha = 0.38f)
            accented -> scheme.onSecondaryContainer
            else -> scheme.onSurface
        }
        Row(
            Modifier
                .clip(RoundedCornerShape(20.dp))
                .background(background)
                .clickable(
                    enabled = enabled,
                    interactionSource = press.interaction,
                    indication = LocalIndication.current,
                ) { onClick() }
                .padding(horizontal = 14.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            Icon(
                painterResource(iconRes),
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(16.dp),
            )
            Text(
                labelText,
                style = MaterialTheme.typography.labelLarge,
                color = textTint,
                maxLines = 1,
            )
        }
    }

    // Tools sit cleanly OUTSIDE the text card so the input stays uncluttered and Undo stays
    // persistently available (Erwann, 2026-12-27) without any expiry timer.
    val toolsRow: @Composable (Modifier) -> Unit = { m ->
        val canUndo = typable && undo != null
        Row(
            m,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoftActionPill(
                labelText = stringResource(R.string.keyboard_paste),
                iconRes = R.drawable.ic_paste,
                enabled = typable,
                onClick = {
                    clipboard.getText()?.text?.takeIf { it.isNotEmpty() }?.let { pasted ->
                        if (value.text.isNotEmpty()) undo = value.text
                        replace(join(value.text, pasted))
                    }
                },
            )
            SoftActionPill(
                labelText = stringResource(R.string.keyboard_dictate),
                iconRes = R.drawable.ic_mic,
                enabled = typable,
                onClick = {
                    val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    try {
                        dictate.launch(intent)
                    } catch (e: ActivityNotFoundException) {
                        messages?.show(resources.getString(R.string.keyboard_dictation_unavailable), MessageKind.PROBLEM)
                    }
                },
            )
            SoftActionPill(
                labelText = stringResource(R.string.keyboard_undo),
                iconRes = R.drawable.ic_undo,
                enabled = canUndo,
                accented = canUndo,
                onClick = {
                    val restore = undo ?: return@SoftActionPill
                    val current = value.text
                    undo = current.takeIf { it.isNotEmpty() && it != restore }
                    replace(restore)
                },
            )
        }
    }

    val fieldBox: @Composable (Modifier) -> Unit = { m ->
        val scheme = MaterialTheme.colorScheme
        val shape = RoundedCornerShape(FIELD_CORNER)
        val outline = when (phase) {
            FieldPhase.LIVE -> if (focused && imeVisible) {
                Modifier.border(1.dp, scheme.primary.copy(alpha = 0.55f), shape)
            } else {
                Modifier.border(1.dp, scheme.outlineVariant.copy(alpha = 0.35f), shape)
            }
            FieldPhase.WAITING -> Modifier.border(1.dp, scheme.outlineVariant.copy(alpha = 0.35f), shape)
            FieldPhase.CLOSED -> Modifier
            FieldPhase.UNREACHABLE -> Modifier.drawBehind {
                val dash = 6.dp.toPx()
                val width = 1.5.dp.toPx()
                drawRoundRect(
                    color = scheme.outline,
                    topLeft = Offset(width / 2, width / 2),
                    size = size.copy(width = size.width - width, height = size.height - width),
                    cornerRadius = CornerRadius(FIELD_CORNER.toPx()),
                    style = Stroke(width = width, pathEffect = PathEffect.dashPathEffect(floatArrayOf(dash, dash))),
                )
            }
        }
        val textColor = if (phase == FieldPhase.CLOSED) scheme.onSurface.copy(alpha = 0.6f) else scheme.onSurface
        val placeholderText = stringResource(
            if (phase == FieldPhase.WAITING) R.string.keyboard_waiting_hint else R.string.keyboard_input_placeholder,
        )
        Box(
            m
                .fillMaxWidth()
                .clip(shape)
                .background(if (phase == FieldPhase.CLOSED) scheme.surfaceContainer else scheme.surfaceContainerHigh)
                .then(outline)
                .padding(horizontal = 18.dp, vertical = 12.dp),
        ) {
            BasicTextField(
                value = value,
                onValueChange = { next ->
                    // TV fields are single-line: a newline is the IME's Enter, never text.
                    if (next.text.contains('\n')) {
                        onEnter()
                        return@BasicTextField
                    }
                    val changed = next.text != value.text
                    value = next
                    if (changed) {
                        userEdited = true
                        lastLocalEditMs = android.os.SystemClock.uptimeMillis()
                        onText(next.text)
                    }
                },
                enabled = typable,
                textStyle = MaterialTheme.typography.headlineSmall.copy(color = textColor),
                cursorBrush = SolidColor(scheme.primary),
                minLines = 1,
                maxLines = 2,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onEnter() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focus)
                    // Backspace on an empty phone field changes no text, so nothing would go out; Google
                    // TV's keyboard still deletes on the TV. Send it as the TV's own Delete key.
                    .onPreviewKeyEvent { event ->
                        val empty = event.key == Key.Backspace && event.type == KeyEventType.KeyDown && value.text.isEmpty() && typable
                        if (empty) onKey(V2Key.DEL)
                        empty
                    }
                    .onFocusChanged {
                        focused = it.isFocused
                        onTypingChange(it.isFocused)
                    },
                decorationBox = { inner ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = FIELD_INNER_MIN_HEIGHT),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(Modifier.weight(1f)) {
                            if (value.text.isEmpty()) {
                                Text(
                                    placeholderText,
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = scheme.onSurfaceVariant.copy(alpha = 0.48f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            inner()
                        }
                        Spacer(Modifier.width(8.dp))
                        // Always reserve the 36 dp Clear slot so typing the first character or
                        // clearing never shifts the text width or card height.
                        Box(Modifier.size(36.dp), contentAlignment = Alignment.Center) {
                            if (typable && value.text.isNotEmpty()) {
                                Box(
                                    Modifier
                                        .fillMaxSize()
                                        .clip(RoundedCornerShape(50))
                                        .background(scheme.surfaceContainerHighest)
                                        .clickable {
                                            haptics.click()
                                            undo = value.text
                                            replace("")
                                        }
                                        .semantics { contentDescription = resources.getString(R.string.keyboard_clear) },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Icon(
                                        painterResource(R.drawable.ic_close),
                                        contentDescription = null,
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                            }
                        }
                    }
                },
            )
        }
    }

    val enter: @Composable (Modifier) -> Unit = { m ->
        val press = rememberPressSource(PressStyle.KEY) { haptics.click() }
        Button(
            onClick = onEnter,
            enabled = typable,
            interactionSource = press.interaction,
            shape = RoundedCornerShape(22.dp),
            modifier = m.height(BAR_HEIGHT),
        ) { Text(stringResource(R.string.keyboard_enter)) }
    }

    val arrows: @Composable (Modifier) -> Unit = { m ->
        ArrowBar(enabled = phase != FieldPhase.CLOSED, onKey = onKey, modifier = m)
    }

    val sideTvBack: @Composable (Modifier) -> Unit = { m ->
        val press = rememberPressSource(PressStyle.KEY) { haptics.click() }
        FilledTonalButton(
            onClick = { onKey(V2Key.BACK) },
            enabled = phase != FieldPhase.CLOSED,
            interactionSource = press.interaction,
            shape = RoundedCornerShape(24.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = m.fillMaxWidth(),
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                Icon(painterResource(R.drawable.ic_tv_back), contentDescription = null, modifier = Modifier.size(20.dp))
                Spacer(Modifier.height(4.dp))
                Text(
                    stringResource(R.string.keyboard_tv_back),
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }

    val sideEnter: @Composable (Modifier) -> Unit = { m ->
        val press = rememberPressSource(PressStyle.KEY) { haptics.click() }
        Button(
            onClick = onEnter,
            enabled = typable,
            interactionSource = press.interaction,
            shape = RoundedCornerShape(24.dp),
            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
            modifier = m.fillMaxWidth(),
        ) {
            Text(
                stringResource(R.string.keyboard_enter),
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }

    val tvBackIconButton: @Composable () -> Unit = {
        val scheme = MaterialTheme.colorScheme
        val press = rememberPressSource(PressStyle.KEY) { haptics.click() }
        val enabled = phase != FieldPhase.CLOSED
        Box(
            Modifier
                .size(BAR_HEIGHT)
                .clip(RoundedCornerShape(22.dp))
                .background(scheme.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.5f))
                .clickable(
                    enabled = enabled,
                    interactionSource = press.interaction,
                    indication = LocalIndication.current,
                    onClickLabel = stringResource(R.string.keyboard_tv_back),
                ) { onKey(V2Key.BACK) }
                .semantics { contentDescription = resources.getString(R.string.keyboard_tv_back) },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                painterResource(R.drawable.ic_tv_back),
                contentDescription = null,
                tint = if (enabled) scheme.onSurface else scheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = Modifier.size(20.dp),
            )
        }
    }

    val showKeyboard: @Composable (Modifier) -> Unit = { m ->
        val press = rememberPressSource(PressStyle.KEY) { haptics.click() }
        FilledTonalButton(
            onClick = {
                focus.requestFocus()
                keyboard?.show()
            },
            enabled = typable,
            interactionSource = press.interaction,
            shape = RoundedCornerShape(22.dp),
            modifier = m.height(BAR_HEIGHT),
        ) {
            Icon(painterResource(R.drawable.ic_keyboard), contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(stringResource(R.string.keyboard_show))
        }
    }

    val landscapeDpad: @Composable (Modifier) -> Unit = { m ->
        BoxWithConstraints(m, contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight).coerceAtMost(DPAD_MAX_SIZE)
            AnimatedVisibility(
                visible = !imeVisible && phase != FieldPhase.CLOSED && side >= DPAD_MIN_SIZE,
                enter = if (reduced) fadeIn(tween(Motion.SHORT)) else fadeIn(tween(Motion.SHORT)) + scaleIn(tween(Motion.SHORT, easing = Motion.Emphasized), initialScale = 0.96f),
                exit = if (reduced) fadeOut(tween(Motion.SHORT)) else fadeOut(tween(Motion.SHORT)) + scaleOut(tween(Motion.SHORT), targetScale = 0.96f),
            ) {
                Pad(
                    mode = PadMode.DPAD,
                    onKey = onKey,
                    onSelectHold = onSelectHold,
                    onDirectionHold = onDirectionHold,
                    onHoldRenew = onHoldRenew,
                    onPlayPause = { onKey(V2Key.MEDIA_PLAY_PAUSE) },
                    onVolumeStep = {},
                    onSkip = { onKey(skipKey(it)) },
                    onModeChange = null,
                    modifier = Modifier.size(side),
                )
            }
        }
    }

    Box(modifier.fillMaxSize()) {
        if (!landscape) {
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                header(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp))
                fieldBox(Modifier)
                Spacer(Modifier.height(10.dp))
                toolsRow(Modifier.fillMaxWidth())
                Spacer(Modifier.height(8.dp))
                // Always-visible D-pad + Enter in portrait (Erwann, 2026-12-27): with the phone
                // keyboard up, the D-pad stays on the same side as the main remote (padOnRight) so
                // the thumb never juggles left/right, with TV Back + Enter stacked beside it; with
                // the keyboard down, the full D-pad centres above Keyboard / TV Back / Enter.
                if (imeVisible) {
                    BoxWithConstraints(
                        Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(bottom = 10.dp),
                    ) {
                        val gap = 12.dp
                        val railWidth = (maxWidth * 0.30f).coerceIn(108.dp, 132.dp)
                        val side = minOf((maxWidth - railWidth - gap).coerceAtLeast(0.dp), maxHeight)
                            .coerceAtMost(DPAD_MAX_SIZE)
                        val dpadFits = phase != FieldPhase.CLOSED && side >= DPAD_MIN_SIZE
                        if (dpadFits) {
                            val dpad: @Composable () -> Unit = {
                                Pad(
                                    mode = PadMode.DPAD,
                                    onKey = onKey,
                                    onSelectHold = onSelectHold,
                                    onDirectionHold = onDirectionHold,
                                    onHoldRenew = onHoldRenew,
                                    onPlayPause = { onKey(V2Key.MEDIA_PLAY_PAUSE) },
                                    onVolumeStep = {},
                                    onSkip = { onKey(skipKey(it)) },
                                    // Always a D-pad here: no mode switch on it.
                                    onModeChange = null,
                                    modifier = Modifier.size(side),
                                )
                            }
                            val actions: @Composable (Modifier) -> Unit = { colMod ->
                                Column(
                                    colMod.height(side),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    sideTvBack(Modifier.weight(1f))
                                    sideEnter(Modifier.weight(1.25f))
                                }
                            }
                            Row(
                                Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.spacedBy(gap),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                if (padOnRight) {
                                    actions(Modifier.weight(1f))
                                    dpad()
                                } else {
                                    dpad()
                                    actions(Modifier.weight(1f))
                                }
                            }
                        } else {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
                                Row(
                                    Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    arrows(Modifier.weight(1f))
                                    enter(Modifier.width(ENTER_WIDTH))
                                }
                            }
                        }
                    }
                } else {
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val barReserved = BAR_HEIGHT + 18.dp
                        val dpadSpace = (maxHeight - barReserved).coerceAtLeast(0.dp)
                        val side = minOf(maxWidth, dpadSpace).coerceAtMost(DPAD_MAX_SIZE)
                        val dpadFits = phase != FieldPhase.CLOSED && side >= DPAD_MIN_SIZE
                        Column(Modifier.fillMaxSize()) {
                            Box(
                                Modifier.weight(1f).fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (dpadFits) {
                                    Pad(
                                        mode = PadMode.DPAD,
                                        onKey = onKey,
                                        onSelectHold = onSelectHold,
                                        onDirectionHold = onDirectionHold,
                                        onHoldRenew = onHoldRenew,
                                        onPlayPause = { onKey(V2Key.MEDIA_PLAY_PAUSE) },
                                        onVolumeStep = {},
                                        onSkip = { onKey(skipKey(it)) },
                                        onModeChange = null,
                                        modifier = Modifier.size(side),
                                    )
                                }
                            }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                showKeyboard(Modifier.weight(1f))
                                tvBackIconButton()
                                enter(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        } else if (imeVisible) {
            // Landscape, keyboard up: two bands, so the field never sits under the keyboard.
            Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    header(Modifier.weight(0.42f))
                    Spacer(Modifier.width(8.dp))
                    fieldBox(Modifier.weight(0.58f))
                }
                Spacer(Modifier.weight(1f))
                Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    toolsRow(Modifier)
                    Spacer(Modifier.width(12.dp))
                    arrows(Modifier.weight(1f))
                    Spacer(Modifier.width(10.dp))
                    enter(Modifier.width(ENTER_WIDTH))
                }
            }
        } else {
            val landscapeControls: @Composable (Modifier) -> Unit = { colMod ->
                LandscapeLeft(colMod) {
                    header(Modifier.fillMaxWidth().padding(top = 4.dp, bottom = 8.dp))
                    fieldBox(Modifier)
                    Spacer(Modifier.height(10.dp))
                    toolsRow(Modifier.fillMaxWidth())
                    Spacer(Modifier.weight(1f))
                    Row(
                        Modifier.fillMaxWidth().padding(vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        showKeyboard(Modifier.weight(1f))
                        tvBackIconButton()
                        enter(Modifier.weight(1f))
                    }
                }
            }
            Row(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                if (padOnRight) {
                    landscapeControls(Modifier.weight(1f))
                    Spacer(Modifier.width(16.dp))
                    landscapeDpad(Modifier.weight(1f).fillMaxHeight())
                } else {
                    landscapeDpad(Modifier.weight(1f).fillMaxHeight())
                    Spacer(Modifier.width(16.dp))
                    landscapeControls(Modifier.weight(1f))
                }
            }
        }
        AnimatedVisibility(
            visible = shownVolume != null,
            enter = fadeIn(tween(Motion.SHORT)),
            exit = fadeOut(tween(Motion.SHORT)),
            modifier = Modifier.align(Alignment.TopCenter).padding(top = VOLUME_TAG_TOP),
        ) {
            ValueTag(stringResource(R.string.keyboard_volume, shownVolume ?: lastVolume ?: 0))
        }
    }
}

@Composable
private fun LandscapeLeft(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxHeight(), content = content)
}

/**
 * "Move on the TV": four segments, each its own key, a tick on down like every D-pad direction.
 * A quick press sends its key on release; a held one repeats on the [KeyRepeat] schedule from
 * the press and sends nothing more on release.
 */
@Composable
private fun ArrowBar(enabled: Boolean, onKey: (Int) -> Unit, modifier: Modifier = Modifier) {
    val haptics = rememberHaptics()
    Row(
        modifier
            .height(BAR_HEIGHT)
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        listOf(
            Triple(V2Key.DPAD_LEFT, R.drawable.ic_chevron_left, R.string.pad_left),
            Triple(V2Key.DPAD_UP, R.drawable.ic_arrow_up, R.string.pad_up),
            Triple(V2Key.DPAD_DOWN, R.drawable.ic_arrow_down, R.string.pad_down),
            Triple(V2Key.DPAD_RIGHT, R.drawable.ic_chevron_right, R.string.pad_right),
        ).forEach { (key, icon, name) ->
            val press = rememberPressSource(PressStyle.KEY) { haptics.tick() }
            val description = stringResource(name)
            val held = remember { HeldKey() }
            val send by rememberUpdatedState(onKey)
            LaunchedEffect(press.interaction, enabled) {
                if (!enabled) return@LaunchedEffect
                press.interaction.interactions.collect { event ->
                    when (event) {
                        is PressInteraction.Press -> {
                            held.stop()
                            held.repeats = 0
                            held.job = launch {
                                KeyRepeat.run {
                                    held.repeats++
                                    haptics.tick()
                                    send(key)
                                }
                            }
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> held.stop()
                    }
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable(
                        interactionSource = press.interaction,
                        indication = LocalIndication.current,
                        enabled = enabled,
                    ) {
                        // The click lands on release: stop the repeat here too, before it can fire once more.
                        val repeated = held.repeats > 0
                        held.stop()
                        if (!repeated) onKey(key)
                    }
                    .semantics { contentDescription = description },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(icon),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.38f),
                )
            }
        }
    }
}

/** One arrow's hold: the running repeat and how many keys it has sent this press. */
private class HeldKey {
    var job: Job? = null
    var repeats = 0

    fun stop() {
        job?.cancel()
        job = null
    }
}

/** The field's state in a mark and words: a dot, a ring, a check, a slashed ring. Never colour. */
@Composable
private fun StatusLine(phase: FieldPhase, sent: Boolean, tvName: String, byKeys: Boolean = false) {
    val color = MaterialTheme.colorScheme.onSurfaceVariant
    val text = when {
        byKeys && (phase == FieldPhase.LIVE || phase == FieldPhase.WAITING) -> stringResource(R.string.keyboard_by_keys)
        phase == FieldPhase.LIVE -> stringResource(R.string.keyboard_live)
        phase == FieldPhase.WAITING -> stringResource(R.string.keyboard_waiting)
        phase == FieldPhase.CLOSED -> stringResource(if (sent) R.string.keyboard_sent_closed else R.string.keyboard_closed)
        else -> stringResource(R.string.keyboard_unreachable, tvName)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (phase == FieldPhase.CLOSED) {
            Box(
                Modifier.size(MARK).clip(RoundedCornerShape(50)).background(color),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.size(MARK - 2.dp),
                )
            }
        } else {
            Canvas(Modifier.size(MARK)) {
                val stroke = 1.5.dp.toPx()
                val radius = size.minDimension / 2
                when (phase) {
                    FieldPhase.LIVE -> drawCircle(color, radius * 0.8f)
                    FieldPhase.WAITING -> drawCircle(color, radius - stroke, style = Stroke(stroke))
                    else -> {
                        drawCircle(color, radius - stroke, style = Stroke(stroke))
                        drawLine(color, Offset(size.width * 0.15f, size.height * 0.85f), Offset(size.width * 0.85f, size.height * 0.15f), stroke)
                    }
                }
            }
        }
        Spacer(Modifier.width(6.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

private fun join(current: String, addition: String): String =
    if (current.isEmpty() || current.endsWith(' ')) current + addition else "$current $addition"

private val FIELD_INNER_MIN_HEIGHT = 44.dp
private val FIELD_CORNER = 24.dp
private val BAR_HEIGHT = 52.dp
private val ENTER_WIDTH = 112.dp
private val DPAD_MIN_SIZE = 124.dp
private val DPAD_MAX_SIZE = 360.dp
private val MARK = 12.dp
private val VOLUME_TAG_TOP = 72.dp
private const val VOLUME_TAG_MS = 1_500L
private const val TV_ECHO_GRACE_MS = 4_000L

