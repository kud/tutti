package app.beansontoast.tutti.ui.remote

import androidx.compose.ui.semantics.contentDescription
import androidx.compose.material3.HorizontalDivider
import app.beansontoast.tutti.protocol.apps.LinkProbeResult
import app.beansontoast.tutti.protocol.apps.LinkOutcome
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.protocol.apps.KnownApp
import app.beansontoast.tutti.protocol.apps.LaunchPhase
import app.beansontoast.tutti.ui.common.AppIcon
import app.beansontoast.tutti.ui.common.LocalDeveloperMode
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.common.PressStyle
import app.beansontoast.tutti.ui.common.ProblemNote
import app.beansontoast.tutti.ui.common.PinnedHeader
import app.beansontoast.tutti.ui.common.TuttiSheet
import app.beansontoast.tutti.ui.common.actionLabel
import app.beansontoast.tutti.ui.common.pressScale
import app.beansontoast.tutti.ui.common.rememberFeedback
import app.beansontoast.tutti.ui.common.rememberPressSource
import app.beansontoast.tutti.ui.common.rememberTuttiIndication
import app.beansontoast.tutti.ui.motion.rememberWaiting

/** Every app tutti knows, full height over the remote. Back or a tap outside closes it. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppsSheet(
    state: TuttiUiState,
    onLaunch: (KnownApp) -> Long?,
    onLaunched: () -> Unit,
    onAllApps: () -> Unit,
    onPin: (KnownApp, slot: Int) -> Unit,
    onDismiss: () -> Unit,
    recents: List<String> = emptyList(),
    inputs: TvInputsRow? = null,
    onInput: (uri: String) -> Unit = {},
    onPinInput: ((uri: String, name: String) -> Unit)? = null,
    onHide: ((KnownApp) -> Unit)? = null,
    onSetDestination: ((KnownApp, String?) -> Unit)? = null,
    onTryLink: (suspend (String) -> LinkProbeResult)? = null,
    onPlayStoreTv: ((query: String) -> Unit)? = null,
) {
    TuttiSheet(onDismissRequest = onDismiss) {
        AppsSheetContent(
            state, onLaunch, onLaunched, onAllApps, onPin, Modifier.fillMaxHeight(), recents, inputs, onInput, onPinInput, onHide,
            onSetDestination, onTryLink, onPlayStoreTv,
        )
    }
}

/**
 * Tapping a tile launches optimistically (Erwann, 2026-10-25: "faut un click optimiste"): the
 * controller shows the app on the now-showing card at once and the sheet closes the moment the
 * launch goes out, without waiting for the TV to confirm; the card rolls back, with a quiet
 * message, if it didn't open. Tapped with the TV's link down, the launch is refused and nothing
 * goes later (Erwann, 2026-11-07); tapped while the TV sleeps, the tile says it is waking it. Every
 * tap reaches the controller, which never launches the same app twice and lets a newer app win.
 * [recents] (packages, newest first, never the app in front) lead the grid under "Recent", the
 * living room's app switcher that Google TV lacks; long-press Home opens this sheet for them.
 * The TV's [inputs] follow, one row of chips (2026-10-25): an input is what's on the TV,
 * like an app, so it is chosen here rather than behind Power's long press.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppsSheetContent(
    state: TuttiUiState,
    onLaunch: (KnownApp) -> Long?,
    onLaunched: () -> Unit,
    onAllApps: () -> Unit,
    onPin: (KnownApp, slot: Int) -> Unit,
    modifier: Modifier = Modifier,
    recents: List<String> = emptyList(),
    inputs: TvInputsRow? = null,
    onInput: (uri: String) -> Unit = {},
    onPinInput: ((uri: String, name: String) -> Unit)? = null,
    onHide: ((KnownApp) -> Unit)? = null,
    onSetDestination: ((KnownApp, String?) -> Unit)? = null,
    onTryLink: (suspend (String) -> LinkProbeResult)? = null,
    onPlayStoreTv: ((query: String) -> Unit)? = null,
) {
    var pinning by remember { mutableStateOf<KnownApp?>(null) }
    // "Opens at…" from the long-press menu: the app whose default destination is being chosen.
    var choosing by remember { mutableStateOf<KnownApp?>(null) }
    var storeDialog by remember { mutableStateOf(false) }
    // The launch this sheet asked for (its id): the sheet closes once it has gone out.
    var asked by remember { mutableStateOf<Long?>(null) }
    val inFlight = state.launches.pending
    // Only a failure from while the sheet is open marks a tile; one from before is old news.
    val before = remember { state.launches.failure }
    val failure = state.launches.failure?.takeIf { it !== before }
    val feedback = rememberFeedback()
    val developer = LocalDeveloperMode.current
    val sent = state.launches.lastSentId
    LaunchedEffect(asked, sent) {
        val id = asked ?: return@LaunchedEffect
        if (sent >= id) {
            asked = null
            feedback.confirm()
            onLaunched()
        }
    }
    val pinLabel = stringResource(R.string.apps_pin_action)
    val grid = rememberLazyGridState()
    // Title and subtitle are the pinned header: only the grid scrolls (design.md, Sheets).
    PinnedHeader(
        scrolled = grid.canScrollBackward,
        modifier = modifier.fillMaxWidth(),
        header = {
            Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 12.dp)) {
                Text(
                    stringResource(R.string.apps_title),
                    style = MaterialTheme.typography.headlineSmall,
                    modifier = Modifier.semantics { heading() },
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    stringResource(R.string.apps_pin_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
    ) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 96.dp),
            // Down to the sheet's foot, so a drag under the last row scrolls too (design.md, Sheets).
            modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            state = grid,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }, key = "header") {
                Column {
                    if (!state.ipControl) {
                        Text(
                            stringResource(R.string.apps_no_ip_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                        )
                        Spacer(Modifier.size(12.dp))
                    }
                    val scheme = MaterialTheme.colorScheme
                    val cardShape = RoundedCornerShape(18.dp)
                    val tvAppsDesc = stringResource(R.string.apps_open_tv_screen)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .clip(cardShape)
                                .background(scheme.surfaceContainerHigh)
                                .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f), cardShape)
                                .clickable(onClick = onAllApps)
                                .semantics { contentDescription = tvAppsDesc }
                                .padding(horizontal = 14.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                painterResource(R.drawable.ic_tv),
                                contentDescription = null,
                                tint = scheme.primary,
                                modifier = Modifier.size(19.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.apps_open_tv_short),
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        if (onPlayStoreTv != null) {
                            Row(
                                Modifier
                                    .weight(1f)
                                    .heightIn(min = 52.dp)
                                    .clip(cardShape)
                                    .background(scheme.surfaceContainerHigh)
                                    .border(0.5.dp, scheme.outlineVariant.copy(alpha = 0.4f), cardShape)
                                    .clickable { storeDialog = true }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                            ) {
                                Icon(
                                    painterResource(R.drawable.ic_download),
                                    contentDescription = null,
                                    tint = scheme.primary,
                                    modifier = Modifier.size(19.dp),
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    stringResource(R.string.apps_play_store),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = scheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
            val failedApp = failure?.let { f -> state.visibleApps.firstOrNull { it.packageName == f.packageName } }
            if (failedApp != null && developer) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "launch-failure") {
                    ProblemNote(stringResource(R.string.apps_launch_failed_note, failedApp.name), failure?.detail)
                }
            }
            // Names the visible list carries more than once, compared as the eye reads them.
            val shared = state.visibleApps.groupBy { it.name.trim().lowercase() }.filterValues { it.size > 1 }.keys
            @Composable
            fun Tile(app: KnownApp) = AppTile(
                app = app,
                iconPath = state.appIcons[app.packageName],
                pending = inFlight?.packageName == app.packageName,
                waking = inFlight?.packageName == app.packageName && inFlight.phase == LaunchPhase.WAKING,
                failed = failure?.packageName == app.packageName,
                pinLabel = pinLabel,
                variant = app.packageName.takeIf { app.name.trim().lowercase() in shared },
                destination = state.prefs.appDestinations[app.packageName]?.takeUnless { it.isBlank() },
                onLongClick = { pinning = app },
                onClick = {
                    // Refused (the TV down): the message says why and the sheet stays.
                    onLaunch(app)?.let { asked = it }
                },
            )
            val recentApps = recents.mapNotNull { p -> state.visibleApps.firstOrNull { it.packageName == p } }
            if (recentApps.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "recent-title") { SectionTitle(stringResource(R.string.apps_recent)) }
                items(recentApps, key = { "recent:" + it.packageName }) { Tile(it) }
            }
            // After Recent (long-press Home's switcher leads), before every app: a handful of chips.
            if (inputs != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "inputs") { TvInputChips(inputs, onInput, onPinInput) }
            }
            if (recentApps.isNotEmpty() || inputs != null) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "all-title") { SectionTitle(stringResource(R.string.apps_all)) }
            }
            items(state.visibleApps, key = { it.packageName }) { Tile(it) }
        }
    }

    pinning?.let { app ->
        PinDialog(
            app = app,
            state = state,
            onPick = { slot ->
                onPin(app, slot)
                pinning = null
            },
            onDismiss = { pinning = null },
            onHide = onHide?.let { hide -> { hide(app); pinning = null } },
            destination = state.prefs.appDestinations[app.packageName],
            onOpensAt = onSetDestination?.let { { choosing = app; pinning = null } },
        )
    }
    choosing?.let { app ->
        DestinationPicker(
            appName = app.name,
            packageName = app.packageName,
            current = state.prefs.appDestinations[app.packageName],
            forPin = false,
            appDefault = null,
            onPick = { link ->
                onSetDestination?.invoke(app, link)
                choosing = null
            },
            onTry = { link -> onTryLink?.invoke(link) ?: LinkProbeResult(LinkOutcome.NOT_SENT, null, null) },
            onDismiss = { choosing = null },
        )
    }
    if (storeDialog && onPlayStoreTv != null) {
        val context = androidx.compose.ui.platform.LocalContext.current
        PlayStoreDialog(
            onOpenOnTv = { query ->
                storeDialog = false
                onPlayStoreTv(query)
            },
            onOpenOnPhone = { query ->
                storeDialog = false
                val market = android.content.Intent(
                    android.content.Intent.ACTION_VIEW,
                    android.net.Uri.parse(app.beansontoast.tutti.protocol.apps.PlayStoreLinks.phoneMarketUri(query)),
                ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                val opened = runCatching { context.startActivity(market) }.isSuccess
                if (!opened) {
                    val web = android.content.Intent(
                        android.content.Intent.ACTION_VIEW,
                        android.net.Uri.parse(app.beansontoast.tutti.protocol.apps.PlayStoreLinks.phoneWebUrl(query)),
                    ).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    runCatching { context.startActivity(web) }
                }
            },
            onDismiss = { storeDialog = false },
        )
    }
}

@Composable
private fun PlayStoreDialog(
    onOpenOnTv: (query: String) -> Unit,
    onOpenOnPhone: (query: String) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apps_store_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    stringResource(R.string.apps_store_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                androidx.compose.material3.OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text(stringResource(R.string.apps_store_query_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(R.string.apps_store_phone_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpenOnTv(query) }) {
                Text(stringResource(R.string.apps_store_open_tv))
            }
        },
        dismissButton = {
            TextButton(onClick = { onOpenOnPhone(query) }) {
                Text(stringResource(R.string.apps_store_open_phone))
            }
        },
    )
}

/**
 * One app: answers on down (scale and click), shows a ring round the icon while the TV is asked
 * (after the grace delay), and a cross badge plus "Didn't open" when it failed. Never colour alone.
 */
@Composable
private fun SectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp).semantics { heading() },
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppTile(
    app: KnownApp,
    iconPath: String?,
    pending: Boolean,
    waking: Boolean,
    failed: Boolean,
    pinLabel: String,
    variant: String?,
    destination: String?,
    onLongClick: () -> Unit,
    onClick: () -> Unit,
) {
    val feedback = rememberFeedback()
    val press = rememberPressSource(PressStyle.TILE, onDown = feedback::click)
    val waiting = rememberWaiting(pending)
    val scheme = MaterialTheme.colorScheme
    val pendingLabel = stringResource(
        when {
            waking -> R.string.apps_launch_waking_tile
            else -> R.string.apps_launch_pending
        },
    )
    val failedLabel = stringResource(R.string.apps_launch_failed)
    Column(
        Modifier
            .pressScale(press.state)
            .clip(TILE_SHAPE)
            .combinedClickable(
                interactionSource = press.interaction,
                indication = rememberTuttiIndication(TILE_SHAPE),
                onClickLabel = app.name,
                onLongClickLabel = pinLabel,
                onLongClick = onLongClick,
                onClick = onClick,
            )
            .semantics {
                when {
                    waiting.held -> stateDescription = pendingLabel
                    failed -> stateDescription = failedLabel
                }
            }
            .padding(4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(contentAlignment = Alignment.Center) {
            AppIcon(
                name = app.name,
                iconPath = iconPath,
                packageName = app.packageName,
                size = 88.dp,
                corner = 20.dp,
                modifier = Modifier.aspectRatio(1f),
            )
            if (waiting.spinner) {
                // Reduced motion: a still three-quarter ring says "working" without turning.
                if (LocalReducedMotion.current) {
                    CircularProgressIndicator(progress = { 0.75f }, modifier = Modifier.size(40.dp), color = scheme.onSurface, strokeWidth = 3.dp, trackColor = scheme.surface)
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(40.dp), color = scheme.onSurface, strokeWidth = 3.dp, trackColor = scheme.surface)
                }
            }
            if (destination != null) {
                DestinationBadge(destination, scheme.onSurfaceVariant, scheme.surfaceContainerLow, Modifier.align(Alignment.BottomEnd))
            }
            if (failed && !waiting.held) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .size(28.dp)
                        .background(scheme.errorContainer, CircleShape)
                        .border(2.dp, scheme.surface, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(painterResource(R.drawable.ic_warning), contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.size(16.dp))
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        val destinationName = destination?.let { destinationLabel(it) }
        Text(
            app.name,
            // "YouTube, Subscriptions": the badge's meaning in words.
            modifier = if (destinationName != null) Modifier.semantics { contentDescription = "${app.name}, $destinationName" } else Modifier,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
        )
        if (variant != null) {
            // Two apps the TV names alike (two "Plex"): the package tells them apart, in words, never
            // by the icon or its colour alone (2026-10-27). Full readability: it is information.
            Text(
                variant,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (failed && !waiting.held) {
            Text(
                failedLabel,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.error,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
        } else if (waking) {
            // Waiting on the TV's wake: say what it waits for, not only a ring.
            Text(
                pendingLabel,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val TILE_SHAPE = RoundedCornerShape(16.dp)

/** Which dock slot takes the app; each row says what it replaces. */
@Composable
internal fun PinDialog(
    app: KnownApp,
    state: TuttiUiState,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
    onHide: (() -> Unit)? = null,
    destination: String? = null,
    onOpensAt: (() -> Unit)? = null,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.apps_pin_title, app.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                // Where a plain tap opens this app (2026-11-11); the long press keeps its menu.
                if (onOpensAt != null) {
                    OpensAtRow(destinationLabel(destination), onOpensAt)
                    HorizontalDivider(Modifier.padding(vertical = 4.dp))
                }
                val pages = state.dock.pages
                for (index in 0 until pages.size * DockConfig.PAGE_SIZE) {
                    val page = index / DockConfig.PAGE_SIZE
                    val offset = index % DockConfig.PAGE_SIZE
                    // Every page's pins, each page under its own heading once there are two.
                    if (pages.size > 1 && offset == 0) {
                        Text(
                            stringResource(R.string.apps_pin_page, page + 1),
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 8.dp, top = if (page > 0) 8.dp else 0.dp, bottom = 2.dp),
                        )
                    }
                    val current = state.dock.slot(index).primary
                    val what = current?.let { actionLabel(it, state) } ?: stringResource(R.string.apps_slot_empty)
                    Text(
                        stringResource(R.string.apps_slot, offset + 1, what),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPick(index) }
                            .padding(vertical = 14.dp, horizontal = 8.dp),
                    )
                }
            }
        },
        // A long press on a tile is the app's only menu there, so hiding sits beside Cancel.
        confirmButton = {
            if (onHide != null) TextButton(onClick = onHide) { Text(stringResource(R.string.app_actions_hide)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}
