package app.beansontoast.tutti.ui

import app.beansontoast.tutti.ui.remote.InputRules
import androidx.compose.ui.res.stringResource
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.collectAsState
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.beansontoast.tutti.R
import app.beansontoast.tutti.controller.KeyOutcome
import app.beansontoast.tutti.controller.TuttiController
import app.beansontoast.tutti.controller.TuttiEvent
import app.beansontoast.tutti.controller.TuttiUiState
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.diagnostic.Diagnostics
import app.beansontoast.tutti.platform.discovery.TvDiscovery
import app.beansontoast.tutti.protocol.apps.AppsScreenVerdict
import app.beansontoast.tutti.protocol.net.WakeAttempt
import app.beansontoast.tutti.ui.about.AboutScreen
import app.beansontoast.tutti.ui.common.LocalDeveloperMode
import app.beansontoast.tutti.ui.common.LocalMessages
import app.beansontoast.tutti.ui.common.LocalProblems
import app.beansontoast.tutti.ui.common.LocalReducedMotion
import app.beansontoast.tutti.ui.common.Messages
import app.beansontoast.tutti.ui.common.Problems
import app.beansontoast.tutti.ui.common.rememberHaptics
import app.beansontoast.tutti.ui.motion.Motion
import app.beansontoast.tutti.ui.onboarding.OnboardingScreen
import app.beansontoast.tutti.ui.remote.RemoteScreen
import app.beansontoast.tutti.ui.scenes.SceneEditorScreen
import app.beansontoast.tutti.ui.scenes.ScenesScreen
import app.beansontoast.tutti.ui.settings.BarSettingsScreen
import app.beansontoast.tutti.ui.settings.DiagnosticScreen
import app.beansontoast.tutti.ui.settings.SettingsCategory
import app.beansontoast.tutti.ui.settings.SettingsMenu
import app.beansontoast.tutti.ui.settings.SettingsPageScreen
import app.beansontoast.tutti.ui.settings.DashAction
import app.beansontoast.tutti.ui.settings.SettingsScreen
import app.beansontoast.tutti.ui.settings.TechnicalScreen
import app.beansontoast.tutti.ui.settings.TvPage
import app.beansontoast.tutti.ui.settings.TvSettingsPageScreen
import app.beansontoast.tutti.ui.settings.TvSettingsScreen
import app.beansontoast.tutti.ui.settings.UnlockScreen
import app.beansontoast.tutti.ui.remote.ConnAction

/** Three places, opening on the remote; Settings › TV › Picture › Advanced picture is the deepest. */
sealed interface Screen {
    data object Remote : Screen

    /** The remote layout and dock editor, pushed onto the stack so Done/Cancel return to its caller. */
    data object LayoutEditor : Screen

    data object Scenes : Screen

    /** Null id: a new scene. */
    data class SceneEditor(val sceneId: String?) : Screen

    /** Settings' top level: one row per category. */
    data object Settings : Screen

    /** A category with its own screen under Settings ([SettingsMenu.pages]): Devices, Remote & dock, Display & feedback, Advanced. */
    data class SettingsPage(val category: SettingsCategory) : Screen

    /** The TV hub: Picture, Sound, Inputs, Power, About this TV. */
    data object TvSettings : Screen

    /** One screen under the TV hub. */
    data class TvSettingsPage(val page: TvPage) : Screen

    data object BarSettings : Screen

    data object Diagnostic : Screen

    /** The onboarding; [barOnly] opens it on the bar step alone, for a bar added after the TV. */
    data class Onboarding(val barOnly: Boolean = false, val cancellable: Boolean = false) : Screen

    data object About : Screen

    /** What's new in the release this build carries (About, the after-update message and notification). */
    data object WhatsNew : Screen

    /** What tutti can do; [focus] opens one step (from a nudge). */
    data class Unlock(val focus: app.beansontoast.tutti.ui.settings.Unlock? = null) : Screen

    data object Technical : Screen

    /** Developer mode's recent-events log. */
    data object EventLog : Screen
}

/**
 * A [Screen] as a string, so the stack outlives the activity being recreated: choosing a theme
 * recreates it, and a plain `remember` sent Erwann back to the remote from Settings.
 */
internal object ScreenKey {
    fun of(screen: Screen): String = when (screen) {
        Screen.Remote -> "remote"
        Screen.LayoutEditor -> "layout-editor"
        Screen.Scenes -> "scenes"
        is Screen.SceneEditor -> "scene:" + screen.sceneId.orEmpty()
        Screen.Settings -> "settings"
        is Screen.SettingsPage -> "settings:" + screen.category.name
        Screen.TvSettings -> "tv-settings"
        is Screen.TvSettingsPage -> "tv-settings:" + screen.page.name
        Screen.BarSettings -> "bar-settings"
        Screen.Diagnostic -> "diagnostic"
        is Screen.Onboarding -> "onboarding:${screen.barOnly}:${screen.cancellable}"
        Screen.About -> "about"
        Screen.WhatsNew -> "whats-new"
        is Screen.Unlock -> "unlock:" + screen.focus?.name.orEmpty()
        Screen.Technical -> "technical"
        Screen.EventLog -> "event-log"
    }

    /** Null for a key this version does not know. */
    fun screen(key: String): Screen? = when {
        key == "remote" -> Screen.Remote
        key == "layout-editor" -> Screen.LayoutEditor
        key == "scenes" -> Screen.Scenes
        key.startsWith("scene:") -> Screen.SceneEditor(key.removePrefix("scene:").ifEmpty { null })
        key == "settings" -> Screen.Settings
        // A retired page (Remote & dock) lands on the list it was opened from.
        key.removePrefix("settings:") in SettingsMenu.retired -> Screen.Settings
        // A renamed page (Title links) opens the page that took its place.
        key.startsWith("settings:") && key.removePrefix("settings:") in SettingsMenu.renamed ->
            Screen.SettingsPage(SettingsMenu.renamed.getValue(key.removePrefix("settings:")))
        key.startsWith("settings:") -> SettingsMenu.pages.firstOrNull { it.name == key.removePrefix("settings:") }?.let { Screen.SettingsPage(it) }
        key == "tv-settings" -> Screen.TvSettings
        key.startsWith("tv-settings:") -> TvPage.entries.firstOrNull { it.name == key.removePrefix("tv-settings:") }?.let { Screen.TvSettingsPage(it) }
        key == "bar-settings" -> Screen.BarSettings
        key == "diagnostic" -> Screen.Diagnostic
        key.startsWith("onboarding:") -> key.split(':').let { Screen.Onboarding(it.getOrNull(1) == "true", it.getOrNull(2) == "true") }
        key == "about" -> Screen.About
        key == "whats-new" -> Screen.WhatsNew
        key.startsWith("unlock:") -> Screen.Unlock(app.beansontoast.tutti.ui.settings.Unlock.entries.firstOrNull { it.name == key.removePrefix("unlock:") })
        key == "technical" -> Screen.Technical
        key == "event-log" -> Screen.EventLog
        else -> null
    }

    /** The stack back from its keys; always starts on the remote. */
    fun stack(keys: List<String>): List<Screen> {
        // A retired key resolves to the Settings list it sat on: one Settings, not two.
        val screens = keys.mapNotNull(::screen).fold(emptyList<Screen>()) { acc, s -> if (acc.lastOrNull() == s) acc else acc + s }
        return if (screens.firstOrNull() == Screen.Remote) screens else listOf(Screen.Remote) + screens.filter { it != Screen.Remote }
    }
}

private val StackSaver = listSaver<SnapshotStateList<Screen>, String>(
    save = { stack -> stack.map(ScreenKey::of) },
    restore = { keys -> mutableStateListOf(*ScreenKey.stack(keys).toTypedArray()) },
)

@Composable
fun TuttiApp(
    controller: TuttiController,
    discovery: TvDiscovery,
    diagnostics: Diagnostics,
    hid: HidLink,
    state: TuttiUiState,
    target: app.beansontoast.tutti.controller.TargetController,
    whatsNewAsked: Boolean = false,
    onWhatsNewAsked: () -> Unit = {},
) {
    val stack = rememberSaveable(saver = StackSaver) { mutableStateListOf<Screen>(Screen.Remote) }
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val resources = LocalResources.current

    // Which way the screens slide: deeper comes in from the end, back from the start.
    var forward by remember { mutableStateOf(true) }

    fun push(screen: Screen) {
        forward = true
        stack.add(screen)
    }

    /** Back to the remote, whatever is open. */
    fun home() {
        forward = false
        controller.commitLayoutEdit()
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
    }

    fun pushAll(screens: List<Screen>) {
        forward = true
        stack.addAll(screens)
    }

    fun pop() {
        if (stack.size > 1) {
            forward = false
            stack.removeAt(stack.lastIndex)
        }
    }

    val messages = LocalMessages.current ?: remember { Messages() }
    val problems = remember(messages, context) { Problems(messages, context) }
    problems.developer = state.prefs.developerMode

    LaunchedEffect(controller, haptics, problems) {
        controller.events.collect { event ->
            when (event) {
                is TuttiEvent.SceneFinished -> {
                    if (event.failedSteps == 0) haptics.doublePulse() else haptics.reject()
                    if (event.detail != null) {
                        problems.report(resources.getString(R.string.scene_failed_steps), event.detail)
                    } else if (event.undoable) {
                        // One step back in one gesture (the gesture audit): the message carries Undo,
                        // and the pill's menu keeps it until the undo goes stale.
                        val name = controller.state.value.scenes.firstOrNull { it.scene.id == event.sceneId }?.scene?.name
                        if (name != null) {
                            messages.show(
                                resources.getString(R.string.scene_applied, name),
                                actionLabel = resources.getString(R.string.scene_undo),
                                onAction = { controller.undoLastScene() },
                            )
                        }
                    }
                }
                is TuttiEvent.SceneUndone -> {
                    if (event.failedSteps == 0) haptics.confirm() else haptics.reject()
                    if (event.detail != null) {
                        problems.report(resources.getString(R.string.scene_undo_failed), event.detail)
                    } else {
                        messages.show(event.sceneName?.let { resources.getString(R.string.scene_undone, it) } ?: resources.getString(R.string.scene_undone_generic))
                    }
                }
                is TuttiEvent.VolumeLimit -> {
                    haptics.bump()
                    if (event.cecCapBlocked) {
                        val text = resources.getString(R.string.volume_cec_cap_blocked)
                        if (messages.current?.text != text) messages.show(text)
                    }
                }
                is TuttiEvent.ActionFailed -> problems.report(resources.getString(if (event.keyRefused) R.string.error_key_refused else R.string.error_action_failed), event.detail)
                is TuttiEvent.KeyNotSent -> {
                    // The press's own click already played: a dropped key gets the reject, and nothing
                    // goes later (Erwann, 2026-11-07). The words repeat only once the last ones have gone.
                    haptics.reject()
                    val text = resources.getString(
                        when (event.outcome) {
                            KeyOutcome.DROPPED_WAITING -> R.string.key_dropped_waiting
                            KeyOutcome.DROPPED_DOWN -> R.string.key_dropped_down
                            KeyOutcome.DROPPED_PAIRING -> R.string.key_dropped_pairing
                            KeyOutcome.EXPIRED -> R.string.key_expired
                        },
                    )
                    if (messages.current?.text != text) messages.show(text)
                }
                is TuttiEvent.AppsScreen -> {
                    // The tap's own click already played. Opened shows on the TV and needs no words;
                    // anything else says what the remote link could, and could not, see.
                    val text = when (event.verdict) {
                        AppsScreenVerdict.OPENED -> null
                        AppsScreenVerdict.SENT -> R.string.apps_screen_unconfirmed
                        AppsScreenVerdict.FAILED -> R.string.apps_screen_failed
                        AppsScreenVerdict.NOT_SENT -> R.string.key_dropped_waiting
                    }?.let(resources::getString)
                    if (event.verdict == AppsScreenVerdict.FAILED || event.verdict == AppsScreenVerdict.NOT_SENT) haptics.reject()
                    if (text != null && messages.current?.text != text) messages.show(text)
                }
                is TuttiEvent.AppLaunchWaking -> {
                    // The tap's own click already played: a soft bump, the wake is on its way.
                    haptics.bump()
                    messages.show(resources.getString(R.string.apps_launch_waking, event.appName))
                }
                is TuttiEvent.AppNotOpened -> {
                    // The optimistic app has already rolled back on the card; say so quietly.
                    haptics.reject()
                    val words = when {
                        event.asleep -> R.string.apps_launch_not_woken
                        else -> R.string.apps_launch_not_opened
                    }
                    val text = resources.getString(words, event.appName)
                    if (event.detail != null && problems.developer) problems.report(text, event.detail) else messages.show(text)
                }
                is TuttiEvent.MicUnavailable -> problems.report(resources.getString(R.string.voice_mic_unavailable), event.detail)
                is TuttiEvent.WakeFailed -> problems.report(
                    resources.getString(
                        when (event.cause) {
                            WakeAttempt.Cause.TV_NO_MAC -> R.string.power_wake_failed_tv_no_mac
                            WakeAttempt.Cause.TV_NOT_FOUND -> R.string.power_wake_failed_tv_not_found
                            WakeAttempt.Cause.TV_ASLEEP -> R.string.power_wake_failed_tv
                            WakeAttempt.Cause.BAR_SILENT -> R.string.power_wake_failed_bar
                        },
                    ),
                    event.detail,
                    help = {
                        push(
                            Screen.Unlock(
                                when (event.cause) {
                                    WakeAttempt.Cause.TV_NO_MAC -> app.beansontoast.tutti.ui.settings.Unlock.IP_CONTROL
                                    WakeAttempt.Cause.TV_NOT_FOUND, WakeAttempt.Cause.TV_ASLEEP -> app.beansontoast.tutti.ui.settings.Unlock.REMOTE_START
                                    WakeAttempt.Cause.BAR_SILENT -> app.beansontoast.tutti.ui.settings.Unlock.SOUNDBAR
                                },
                            ),
                        )
                    },
                )
            }
        }
    }
    BackHandler(enabled = stack.size > 1) { pop() }

    // The TV's settings load once on the way into the hub, and again when IP control comes back while
    // any TV screen is open: moving between the hub and its screens asks the TV nothing new.
    val inTvSettings = stack.any { it == Screen.TvSettings || it is Screen.TvSettingsPage }
    val rest = state.links.rest
    LaunchedEffect(inTvSettings, rest) { if (inTvSettings && rest == app.beansontoast.tutti.controller.Link.ONLINE) controller.loadTvSettings() }

    // The keyboard comes to him: a field the TV opens while another screen is in front is offered
    // with "Type" (InputRules.offerAway); the Keyboard tile and shortcut ask too. Either way the
    // remote comes forward and opens its keyboard view.
    val keyboardAsked by controller.keyboardAsked.collectAsState()
    LaunchedEffect(keyboardAsked) { if (keyboardAsked && stack.last() != Screen.Remote) home() }
    var seenShows by remember { mutableIntStateOf(state.remote.imeShows) }
    val fieldWords = stringResource(R.string.keyboard_field_open)
    val typeWords = stringResource(R.string.keyboard_field_type)
    LaunchedEffect(state.remote.ime != null, state.remote.imeShows) {
        val shows = state.remote.imeShows
        if (InputRules.offerAway(seenShows, state.remote.ime != null, shows, onRemote = stack.last() == Screen.Remote)) {
            messages.show(fieldWords, actionLabel = typeWords, onAction = { controller.askKeyboard() })
        }
        seenShows = shows
    }

    // A newer build makes itself known (docs/design.md, "Updates"): the check, its once-per-build
    // message, the ⋮'s dot and row, and the one-tap sheet all come from ui/about/UpdateSection.kt.
    val updateCue = app.beansontoast.tutti.ui.about.rememberUpdateCue()
    var updateSheet by rememberSaveable { mutableStateOf(false) }
    val onRemote by rememberUpdatedState(stack.last() == Screen.Remote)
    val editingNow by rememberUpdatedState(stack.last() == Screen.LayoutEditor)
    app.beansontoast.tutti.ui.about.UpdateCheckEffect(onRemote = { onRemote }, editing = { editingNow }, onInstall = { updateSheet = true })

    // What's new (docs/design.md, "What's new"): once after an update, a quiet message on the plain
    // remote; the after-update notification's tap opens the page itself.
    val openWhatsNew = {
        app.beansontoast.tutti.ui.about.installedNotes()?.let { app.beansontoast.tutti.ui.about.WhatsNewMemory(context).markSeen(it.version) }
        if (stack.last() != Screen.WhatsNew) push(Screen.WhatsNew)
    }
    app.beansontoast.tutti.ui.about.WhatsNewHintEffect(
        ready = state.loaded,
        established = !state.devices.isEmpty || state.prefs.onboarded,
        onRemote = { onRemote },
        editing = { editingNow },
        onOpen = openWhatsNew,
    )
    LaunchedEffect(whatsNewAsked, state.loaded) {
        if (whatsNewAsked && state.loaded) {
            onWhatsNewAsked()
            openWhatsNew()
        }
    }

    LaunchedEffect(state.loaded) {
        if (state.loaded && state.devices.isEmpty && !state.prefs.onboarded && stack.none { it is Screen.Onboarding }) push(Screen.Onboarding())
    }

    if (!state.loaded) {
        // Dark from the first frame; no flash of onboarding before the stores load.
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background))
        return
    }

    CompositionLocalProvider(LocalProblems provides problems, LocalDeveloperMode provides state.prefs.developerMode) {
        val reducedMotion = LocalReducedMotion.current
        val slide = with(LocalDensity.current) { SCREEN_SLIDE.roundToPx() }
        // Sideways, a camera cutout sits at one side: every screen keeps clear of it rather than the app
        // locking portrait (2026-10-25), so auto-rotate never hides a control. Upright, the status
        // bar already covers it and this pads nothing.
        Box(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
        ) {
                val screenStates = rememberScreenStates(stack.map(ScreenKey::of))
                AnimatedContent(
                    targetState = stack.last(),
                    transitionSpec = { screenTransition(forward, reducedMotion, slide) },
                    label = "screen",
                ) { screen ->
                    // A Settings screen keeps its scroll while it is in the stack ([rememberScreenStates]).
                    val body: @Composable () -> Unit = {
                        when (screen) {
                            Screen.Remote -> RemoteScreen(
                                state = state,
                                controller = controller,
                                target = target,
                                onOpenScenes = { push(Screen.Scenes) },
                                onOpenSettings = { push(Screen.Settings) },
                                onEditScene = { push(Screen.SceneEditor(it)) },
                                onConnectionStep = { step ->
                                    // IP control's home is its checklist step: the TV's menu path and tutti's
                                    // own field for the key; a computer's pairing is its row in Settings › Devices.
                                    if (step == ConnAction.PAIR_TV) controller.resetPairing()
                                    pushAll(SettingsRoutes.connectionStep(step))
                                },
                                onEditLayout = { push(Screen.LayoutEditor) },
                                update = updateCue.newer,
                                updateNotice = updateCue.notice,
                                onUpdate = { updateSheet = true },
                            )
                            Screen.LayoutEditor -> app.beansontoast.tutti.ui.remote.LayoutEditorScreen(
                                state = state,
                                controller = controller,
                                onClose = ::pop,
                            )
                            Screen.Scenes -> ScenesScreen(
                                state = state,
                                controller = controller,
                                onBack = ::pop,
                                onEdit = { push(Screen.SceneEditor(it)) },
                            )
                            is Screen.SceneEditor -> SceneEditorScreen(
                                sceneId = screen.sceneId,
                                state = state,
                                controller = controller,
                                onDone = ::pop,
                            )
                            Screen.Settings -> SettingsScreen(
                                state = state,
                                onBack = ::pop,
                                onOpen = { category -> push(SettingsRoutes.category(category)) },
                                onTile = { push(SettingsRoutes.tile(it, hasTv = state.devices.tv != null, hasBar = state.devices.bar != null)) },
                                onDashAction = { action ->
                                    if (action == DashAction.PAIR_TV) controller.resetPairing()
                                    push(SettingsRoutes.dashAction(action))
                                },
                                hasUpdate = updateCue.newer != null,
                            )
                            is Screen.SettingsPage -> SettingsPageScreen(
                                category = screen.category,
                                state = state,
                                controller = controller,
                                onBack = ::pop,
                                onOpenDiagnostic = { push(Screen.Diagnostic) },
                                hid = hid,
                                onPair = {
                                    controller.resetPairing()
                                    push(Screen.Onboarding(cancellable = true))
                                },
                                onAddBar = { push(Screen.Onboarding(barOnly = true, cancellable = true)) },
                                onOpenTechnical = { push(Screen.Technical) },
                                onOpenEventLog = { push(Screen.EventLog) },
                            )
                            Screen.TvSettings -> TvSettingsScreen(
                                state = state,
                                controller = controller,
                                onBack = ::pop,
                                onOpenPage = { push(Screen.TvSettingsPage(it)) },
                                onOpenUnlock = { push(Screen.Unlock(app.beansontoast.tutti.ui.settings.Unlock.IP_CONTROL)) },
                            )
                            is Screen.TvSettingsPage -> TvSettingsPageScreen(
                                page = screen.page,
                                state = state,
                                controller = controller,
                                onBack = ::pop,
                                onOpenPage = { push(Screen.TvSettingsPage(it)) },
                                onOpenUnlock = { push(Screen.Unlock(app.beansontoast.tutti.ui.settings.Unlock.IP_CONTROL)) },
                            )
                            is Screen.Unlock -> UnlockScreen(
                                state = state,
                                controller = controller,
                                focus = screen.focus,
                                onBack = ::pop,
                                onPair = { push(Screen.Onboarding(cancellable = true)) },
                                onAddBar = { push(Screen.Onboarding(barOnly = true, cancellable = true)) },
                            )
                            Screen.Technical -> {
                                val mismatches by controller.pinMismatches.collectAsState()
                                TechnicalScreen(state = state, onOpen = controller::loadTechnical, onProbeLink = controller::probeLink, onBack = ::pop, pinMismatches = mismatches)
                            }
                            Screen.BarSettings -> BarSettingsScreen(state = state, controller = controller, onBack = ::pop)
                            Screen.Diagnostic -> DiagnosticScreen(diagnostics = diagnostics, onBack = ::pop)
                            Screen.EventLog -> app.beansontoast.tutti.ui.settings.EventLogScreen(onBack = ::pop)
                            is Screen.Onboarding -> OnboardingScreen(
                                state = state,
                                controller = controller,
                                discovery = discovery,
                                barOnly = screen.barOnly,
                                // The bar alone lands back on the remote, where it now plays (Erwann, 2026-10-24).
                                onDone = if (screen.barOnly) ::home else ::pop,
                                onCancel = if (screen.cancellable) ::pop else null,
                            )
                            Screen.About -> AboutScreen(onBack = ::pop, onWhatsNew = { push(Screen.WhatsNew) })
                            Screen.WhatsNew -> app.beansontoast.tutti.ui.about.WhatsNewScreen(onBack = ::pop)
                        }
                    }
                    if (keepsState(screen)) screenStates.SaveableStateProvider(ScreenKey.of(screen), body) else body()
                }
            // The one-tap install, over whichever screen asked for it.
            if (updateSheet) app.beansontoast.tutti.ui.about.UpdateNowSheet(onDismiss = { updateSheet = false })
        }
    }
}

/** How far a screen travels as it comes or goes (the motion spec: 24 dp with a crossfade). */
private val SCREEN_SLIDE: Dp = 24.dp

/**
 * One calm transition for every screen change: the new screen slides [slide] px in from the end
 * (from the start on the way back) and fades in along [Motion.Emphasized] over [Motion.MEDIUM],
 * while the old one drifts the other way and fades out over [Motion.SHORT]. Reduced motion: the
 * same fades, no travel.
 */
private fun screenTransition(forward: Boolean, reduced: Boolean, slide: Int): ContentTransform {
    if (reduced) return fadeIn(Motion.fade()) togetherWith fadeOut(Motion.fade())
    val towards = if (forward) 1 else -1
    val enter = slideInHorizontally(Motion.enter()) { towards * slide } + fadeIn(Motion.enter())
    val exit = slideOutHorizontally(Motion.exit()) { -towards * slide } + fadeOut(Motion.exit())
    return enter togetherWith exit
}
