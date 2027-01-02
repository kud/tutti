package app.beansontoast.tutti.controller

import app.beansontoast.tutti.platform.data.AppPrefs
import app.beansontoast.tutti.platform.data.Devices
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.protocol.atv.RemoteState
import app.beansontoast.tutti.protocol.bravia.Capabilities
import app.beansontoast.tutti.protocol.bravia.ExternalInput
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.bravia.SystemInfo
import app.beansontoast.tutti.protocol.bravia.TvApp
import app.beansontoast.tutti.protocol.bravia.TvSetting
import app.beansontoast.tutti.protocol.grpc.CloudPlaneState
import app.beansontoast.tutti.protocol.net.WakeAttempt
import app.beansontoast.tutti.protocol.scenes.AppProfile
import app.beansontoast.tutti.protocol.scenes.Scene
import app.beansontoast.tutti.protocol.scenes.SceneKey
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState

/**
 * Sony's "Normal" IP-control authentication, as stored on this phone (the cookie itself never
 * leaves the secure store): no cookie, a cookie in use, or one the TV refused even after renewal,
 * so a new code must be shown on the TV (« Contrôle IP : code à renouveler »).
 */
enum class IpCodeStatus { NONE, SET, RENEW }

/** Where the « Code affiché sur la TV » flow stands after a step ([TuttiController.requestTvCode]). */
sealed interface TvCodeStep {
    /** The TV shows its 4-digit code now. */
    data object Shown : TvCodeStep

    /** The cookie is stored and IP control restarts with it. */
    data object Registered : TvCodeStep

    /** The TV refused the code; it can be typed again. */
    data object WrongCode : TvCodeStep

    data class Failed(val why: TvCodeFailure) : TvCodeStep
}

enum class TvCodeFailure {
    NO_TV,

    /** Nothing answered: the TV is off, asleep without Remote start, or on another network. */
    UNREACHABLE,

    /** The TV answered but won't register: IP control off, or authentication not "Normal". */
    NOT_ENABLED,

    /** Sony's 40005: the screen is off, so there is nowhere to show the code. */
    SCREEN_OFF,

    /** REST presented another pinned server key: pair again before trusting it. */
    CERTIFICATE,
    OTHER,
}

/** One channel's health, as the system chip shows it. */
enum class Link {
    /** Not configured. */
    ABSENT,
    CONNECTING,
    ONLINE,
    UNREACHABLE,

    /** The TV forgot us or a pinned TV identity changed: "Associer à nouveau". */
    NEEDS_PAIRING,

    /** REST answered 401/403: the PSK or the code's cookie is wrong, expired or missing. */
    UNAUTHORIZED,
}

/**
 * The redacted detail behind each channel's last failure ([app.beansontoast.tutti.protocol.diagnostic.FailureReport]),
 * for "Copy details" beside a link that is down. Null once the channel connects again.
 */
data class LinkNotes(val tv: String? = null, val rest: String? = null, val bar: String? = null)

/**
 * tv = remote v2 (6466), rest = BRAVIA REST + PSK, bar = TCP 33336, each as it is. [tvShown] is
 * the TV's link as [TvLinkRule.shown] reads it: what the remote screen shows.
 */
data class Links(
    val tv: Link = Link.ABSENT,
    val rest: Link = Link.ABSENT,
    val bar: Link = Link.ABSENT,
    val tvShown: TvShown = TvShown(Link.ABSENT),
    /** Which generation of sessions these links describe ([TuttiController.retainSession]). */
    val epoch: Int = 0,
) {
    /** A new generation: nothing it has not heard itself counts as up, or as given up on. */
    fun restarted(epoch: Int): Links = copy(tv = tv.restarted(), rest = rest.restarted(), bar = bar.restarted(), epoch = epoch)
}

/** What a link reads once its session has stopped: no longer up, and no longer trying. */
fun Link.stopped(): Link = if (this == Link.ONLINE || this == Link.CONNECTING) Link.UNREACHABLE else this

/** What a link reads as a new session starts: a live or failed link is asked again; a verdict (absent, pairing, key) stands until the loop says otherwise. */
fun Link.restarted(): Link = if (this == Link.ONLINE || this == Link.UNREACHABLE) Link.CONNECTING else this

data class TvSettingsState(
    val loading: Boolean = false,
    val picture: List<TvSetting> = emptyList(),
    val sound: List<TvSetting> = emptyList(),
    val speaker: List<TvSetting> = emptyList(),
    val powerSaving: String? = null,
    /** getPowerSavingMode or setPowerSavingMode listed. */
    val powerSavingSupported: Boolean = false,
    /** Wake-on-LAN (getWolMode); null when the TV does not list it. */
    val wol: Boolean? = null,
    /** Illumination LED mode (system.getLEDIndicatorStatus); null when unknown or not listed. */
    val ledIndicator: String? = null,
    /** getLEDIndicatorStatus or setLEDIndicatorStatus listed. */
    val ledIndicatorSupported: Boolean = false,
    /** system.requestReboot listed. */
    val rebootSupported: Boolean = false,
    /** appControl.terminateApps listed. */
    val terminateAppsSupported: Boolean = false,
    /** Scene select for the current input (videoScreen.getSceneSetting); null when not offered. */
    val scene: TvSetting? = null,
    /**
     * Sony documents setSoundSettings (outputTerminal) but no getter: when the TV lists the setter
     * and not getSoundSettings, the output shows as a write-only choice of the documented values.
     */
    val outputWriteOnly: Boolean = false,
    /** IRCC code for the TV's own sleep timer, when getRemoteControllerInfo lists one. */
    val sleepCode: String? = null,
    /** Every IRCC key getRemoteControllerInfo listed, for the action picker (`Ircc.shortcuts`). */
    val ircc: List<app.beansontoast.tutti.protocol.bravia.IrccCode> = emptyList(),
    /** True once a load finished: an empty list then means the TV listed nothing, not "not asked yet". */
    val loaded: Boolean = false,
    val system: SystemInfo? = null,
    /**
     * The parts of a load still on their way: each lands on screen as soon as the TV answers it,
     * and the screen holds its place with a waiting row until then (2026-10-26).
     */
    val waiting: Set<TvSettingsPart> = emptySet(),
)

/** What [TvSettingsState.waiting] counts, in the order the TV is asked. */
enum class TvSettingsPart { PICTURE, SOUND, POWER }

data class TvState(
    val power: PowerStatus = PowerStatus.UNKNOWN,
    /** Current source URI from getPlayingContentInfo (e.g. `extInput:hdmi?port=2`). */
    val input: String? = null,
    /** The last getPlayingContentInfo answer; null when the TV gave none (an app, standby, no PSK). */
    val playing: app.beansontoast.tutti.protocol.bravia.PlayingContent? = null,
    /** The TV refuses the stored PSK on calls that need it ([PskRules.refused]), while IP control answers. */
    val pskRefused: Boolean = false,
    val inputs: List<ExternalInput> = emptyList(),
    val apps: List<TvApp> = emptyList(),
    val capabilities: Capabilities = Capabilities.EMPTY,
    val pictureMode: String? = null,
    /** The picture modes the TV offers now (its `pictureMode` candidates), from the same poll; empty until read. */
    val pictureModes: List<String> = emptyList(),
    val settings: TvSettingsState = TvSettingsState(),
    /** Where the sound comes out (`outputTerminal`) as the TV reports it; null when it can't, or hasn't yet. */
    val soundOutput: String? = null,
    /** `getVolumeInformation` for the TV's speakers: answered, or refused; asked only while [soundOutput] is unknown. */
    val speakerAnswers: Boolean? = null,
    /** What the remote link's volume says beside each output, learnt from this TV. */
    val soundRanges: app.beansontoast.tutti.protocol.sound.RangeMemory = app.beansontoast.tutti.protocol.sound.RangeMemory(),
    /** The output just asked for, until the TV has taken or refused it. */
    val soundOutputAsked: String? = null,
)

/** The TV's own volume, on its own scale. */
data class TvLevel(val level: Int, val max: Int, val muted: Boolean)

/** What the volume rail shows and drives: the bar, or the TV while its sound comes out of its own speakers. */
data class RailLevel(
    val onTv: Boolean,
    /** Whether [onTv] is known, or only what was last chosen; null with a single device, where there is nothing to name. */
    val outputSure: Boolean?,
    /** An absolute level can be set; else only steps, while [canStep]. */
    val live: Boolean,
    val canStep: Boolean,
    val level: Int?,
    val max: Int,
    val cap: Int?,
    val muted: Boolean,
    val guardLine: Int?,
    val landmarks: List<Int>,
) {
    /** The level, only where it is a live one. */
    val shown: Int? get() = level.takeIf { live }
}

enum class SceneStatus { IDLE, ACTIVE, MODIFIED }

data class SceneUi(
    val scene: Scene,
    val status: SceneStatus = SceneStatus.IDLE,
    /** 0..1 while applying (the pill fills left to right), null otherwise. */
    val progress: Float? = null,
    val modifiedKeys: Set<SceneKey> = emptySet(),
    /** The last run's failed steps, kept until the scene is applied again; null when it all applied. */
    val failure: SceneFailure? = null,
)

/** [failed] of [total] steps did not apply. */
data class SceneFailure(val failed: Int, val total: Int)

/** A scene's run as the controller tracks it: [fraction] while applying, [failure] once it ended short. */
data class SceneRun(val fraction: Float?, val failure: SceneFailure? = null)

sealed interface PairingUi {
    data object Idle : PairingUi

    data object Connecting : PairingUi

    /** The TV shows a 6-character code. attempt > 1 means the previous code was wrong. */
    data class AwaitingCode(val attempt: Int) : PairingUi

    data object Done : PairingUi

    /** [detail] is the redacted technical detail (steps, cause chain, context), for "Copy details". */
    data class Failed(val reason: PairingError, val detail: String? = null) : PairingUi
}

enum class PairingError { UNREACHABLE, BAD_CODE, REFUSED }

sealed interface TuttiEvent {
    /**
     * A scene finished applying: double pulse. [detail] says which steps failed, when any did.
     * [undoable]: what it changed can still be put back ([TuttiController.undoLastScene]).
     */
    data class SceneFinished(val sceneId: String, val failedSteps: Int, val detail: String? = null, val undoable: Boolean = false) : TuttiEvent

    /** The last scene was undone: [failedSteps] of its restoring steps did not apply. */
    data class SceneUndone(val sceneName: String?, val failedSteps: Int, val detail: String? = null) : TuttiEvent

    /** Volume hit 0, 100, the guard, or a cap (with [cecCapBlocked] when CEC volume up was blocked). */
    data class VolumeLimit(val cecCapBlocked: Boolean = false) : TuttiEvent

    /** [detail] is the redacted technical detail, for "Copy details". */
    /** [keyRefused]: the TV refused IP control's key (401/403), so the words say so. */
    data class ActionFailed(val detail: String, val keyRefused: Boolean = false) : TuttiEvent

    /** The phone's mic would not open for TV voice. */
    data class MicUnavailable(val detail: String) : TuttiEvent

    /**
     * Power was pressed while a device was out of reach, and it never came back.
     * [cause] picks the user message: a TV whose MAC was never learnt needs the PSK, not only Remote start.
     */
    data class WakeFailed(val cause: WakeAttempt.Cause, val detail: String) : TuttiEvent

    /** A TV key met a link that wasn't up: held for a moment, or not sent ([TvLinkRule]). */
    data class KeyNotSent(val outcome: KeyOutcome) : TuttiEvent

    /** An app tapped while the TV slept: the TV is being turned on, and the app opens once it is ([app.beansontoast.tutti.protocol.apps.LaunchQueue.WAKE_MS]). */
    data class AppLaunchWaking(val appName: String) : TuttiEvent

    /**
     * An app launch that didn't bring the app up: [asleep] when the TV it woke never came on, else
     * every route was tried.
     * [detail] is the redacted trace, for developers.
     */
    data class AppNotOpened(val appName: String, val detail: String?, val asleep: Boolean = false) : TuttiEvent

    /** "Open the TV's own apps screen" finished: what the remote link saw ([AppsScreenOpener]). */
    data class AppsScreen(val verdict: app.beansontoast.tutti.protocol.apps.AppsScreenVerdict) : TuttiEvent
}

data class TuttiUiState(
    /** False until the stores have loaded: do not route to onboarding before that. */
    val loaded: Boolean = false,
    val devices: Devices = Devices(),
    val prefs: AppPrefs = AppPrefs(),
    val dock: DockConfig = DockConfig(),
    val links: Links = Links(),
    val linkNotes: LinkNotes = LinkNotes(),
    val tv: TvState = TvState(),
    val remote: RemoteState = RemoteState(),
    val bar: TheatreState = TheatreState(),
    /** Voice Zoom 3 is shown only if the bar answered the probe. */
    val voiceZoomAvailable: Boolean = false,
    val scenes: List<SceneUi> = emptyList(),
    val profiles: List<AppProfile> = emptyList(),
    /** Where the sound comes out, and whether that is known ([app.beansontoast.tutti.protocol.sound.SoundTruth]). */
    val sound: app.beansontoast.tutti.protocol.sound.SoundVerdict = app.beansontoast.tutti.protocol.sound.SoundVerdict(),
    /** The device [soundOnTv] names is known to be the one that plays, not only the last one chosen. */
    val soundSure: Boolean = false,
    /** The volume drives the TV: a bar is set up, and the TV's sound comes out of its own speakers ([app.beansontoast.tutti.protocol.sound.SoundRoute]). */
    val soundOnTv: Boolean = false,
    /** The TV's own volume, optimistic; null while unknown (it reports no range while the bar plays). */
    val tvLevel: TvLevel? = null,
    /** Soundbar volume 0..100, optimistic: always the bar's, wherever the sound comes out. */
    val volume: Int? = null,
    /**
     * The effective ceiling: the lower of the active scene's cap (Nuit: 20) and the cap for tonight
     * ([tonightCap]); null when nothing caps the volume.
     */
    val volumeCap: Int? = null,
    /** The active scene's own cap, for the volume sheet's words. */
    val sceneVolumeCap: Int? = null,
    /** The cap for tonight, while it lasts. */
    val tonightCap: app.beansontoast.tutti.platform.data.TonightCap? = null,
    /** Where the high-volume guard stops a change right now, or null ([VolumeRules.guardLine]). */
    val volumeGuardLine: Int? = null,
    /** Levels a volume move is felt crossing: saved levels, the guard's line, tonight's cap ([VolumeRules.landmarks]). */
    val volumeLandmarks: List<Int> = emptyList(),
    /** The guard's question, while it waits for an answer. */
    val volumeAsk: VolumeAsk? = null,
    /** A quick surface was stopped at the guard: they say going above needs the app. */
    val volumeGuardNotice: Boolean = false,
    /** The last scene can still be undone ([app.beansontoast.tutti.protocol.scenes.SceneUndo]); null once stale. */
    val sceneUndo: app.beansontoast.tutti.protocol.scenes.SceneUndo? = null,
    val powered: Boolean? = null,
    /** Power was pressed with a device out of reach: waking it and waiting for it to answer. */
    val waking: Boolean = false,
    val pairing: PairingUi = PairingUi.Idle,
    val cloud: CloudPlaneState = CloudPlaneState.Disabled,
    /** Every app tutti knows (catalog plus every app the TV ever listed), by name. */
    val apps: List<app.beansontoast.tutti.protocol.apps.KnownApp> = emptyList(),
    /** Cached official icons: package name to a file in the cache dir. */
    val appIcons: Map<String, String> = emptyMap(),
    /** A TV PSK is stored on this phone (the key itself never leaves the secure store). */
    val pskSet: Boolean = false,
    /** The IP-control cookie from the code shown on the TV: none, working, or refused and to renew. */
    val ipCode: IpCodeStatus = IpCodeStatus.NONE,
    /** Readouts fetched when Technical details opens. */
    val technical: TechnicalReadouts = TechnicalReadouts(),
    /** App launches in flight and the app shown optimistically meanwhile ([app.beansontoast.tutti.protocol.apps.LaunchQueue]). */
    val launches: app.beansontoast.tutti.protocol.apps.LaunchBook = app.beansontoast.tutti.protocol.apps.LaunchBook(),
    /**
     * Android 17 keeps the local network shut behind a runtime permission and nothing is granted
     * (or it was asked and refused): every LAN link is down for that reason alone, said in the
     * Connexions sheet and the banner, until the permission is granted.
     */
    val lanPermissionMissing: Boolean = false,
) {
    /** [apps] minus the ones hidden in Settings: what the Apps sheet and pickers offer. */
    val visibleApps: List<app.beansontoast.tutti.protocol.apps.KnownApp>
        get() = apps.filterNot { it.packageName in prefs.hiddenApps }

    /** IP control has a credential that should work: the PSK, or a cookie the TV has not refused. */
    val ipControlSet: Boolean get() = pskSet || ipCode == IpCodeStatus.SET

    /** IP control answers: the TV's own app list, its icons and `setActiveApp` are live. */
    val ipControl: Boolean get() = links.rest == Link.ONLINE

    /**
     * Muted as the device that plays says now, the bar or the TV ([soundOnTv]): false once it drops,
     * never the remembered value (the reducer keeps `confirmed` across a drop). The tile, widget,
     * notification and overlay all read this one.
     */
    val muted: Boolean get() = if (soundOnTv) tvLevel?.muted == true else bar.liveOn(TheatreFeature.MUTE) == true

    /** [soundSure], or the TV shows a volume of its own to move: then the bar's cap has nothing to protect. */
    val soundOnTvCertain: Boolean get() = soundOnTv && (soundSure || tvLevel != null)

    /** The caps, the guard and the saved levels are all on the bar's scale, so the TV's rail has none. */
    val rail: RailLevel
        get() = if (soundOnTv) {
            val up = links.tv == Link.ONLINE
            RailLevel(
                onTv = true, outputSure = soundSure, live = up && tvLevel != null, canStep = up || ipControl,
                level = tvLevel?.level, max = tvLevel?.max ?: TuttiController.MAX_VOLUME,
                cap = null, muted = muted, guardLine = null, landmarks = emptyList(),
            )
        } else {
            RailLevel(
                onTv = false, outputSure = soundSure.takeIf { devices.tv != null && devices.bar != null }, live = bar.connected, canStep = bar.connected || links.tv == Link.ONLINE,
                level = volume, max = TuttiController.MAX_VOLUME,
                cap = volumeCap, muted = muted, guardLine = volumeGuardLine, landmarks = volumeLandmarks,
            )
        }

    val activeScene: SceneUi? get() = scenes.firstOrNull { it.status != SceneStatus.IDLE }

    val keyboardField get() = remote.ime
}

/** Where an on-demand read stands. */
enum class Fetch { IDLE, LOADING, DONE, FAILED, UNSUPPORTED }

/**
 * Technical details readouts that are not part of any live session: fetched each time that
 * screen opens, never polled. The bar's TCP readouts live in [TuttiUiState.bar] like every
 * other bar feature.
 */
data class TechnicalReadouts(
    /** HTTP 54545; the last answer is kept while a new read runs. */
    val barHttp: app.beansontoast.tutti.protocol.theatre.BarHttpReadouts? = null,
    val barHttpFetch: Fetch = Fetch.IDLE,
    /** REST `getSystemSupportedFunction`, only reachable with IP control and the PSK. */
    val tvFunctions: List<app.beansontoast.tutti.protocol.bravia.SupportedFunction>? = null,
    val tvFunctionsFetch: Fetch = Fetch.IDLE,
)
