package app.beansontoast.tutti.controller

import app.beansontoast.tutti.protocol.apps.AppDestinations
import app.beansontoast.tutti.platform.data.AppPrefs
import app.beansontoast.tutti.platform.data.VibrationLevel
import android.app.UiModeManager
import android.content.Context
import android.os.Build
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import app.beansontoast.tutti.platform.data.DockAction
import app.beansontoast.tutti.platform.data.DockConfig
import app.beansontoast.tutti.platform.data.DockSlot
import app.beansontoast.tutti.platform.data.MacroStep
import app.beansontoast.tutti.platform.data.PadMode
import app.beansontoast.tutti.platform.data.ThemeMode
import app.beansontoast.tutti.platform.data.RemoteLayout
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.data.SecondaryButton
import app.beansontoast.tutti.platform.data.TvDevice
import app.beansontoast.tutti.platform.diagnostic.AppVersion
import app.beansontoast.tutti.platform.data.BarDevice
import app.beansontoast.tutti.platform.net.LanRoute
import app.beansontoast.tutti.platform.net.LocalNetworkPermission
import app.beansontoast.tutti.platform.net.LocalNetworkPermissionMissing
import app.beansontoast.tutti.platform.net.OkHttpBarHttpTransport
import app.beansontoast.tutti.platform.net.OkHttpBraviaTransport
import app.beansontoast.tutti.platform.net.PinMismatchException
import app.beansontoast.tutti.platform.net.WakeOnLanSender
import app.beansontoast.tutti.platform.security.ClientIdentityStore
import app.beansontoast.tutti.platform.security.StagedIdentity
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.apps.AppIcons
import app.beansontoast.tutti.protocol.apps.AppLauncher
import app.beansontoast.tutti.protocol.apps.IpControl
import app.beansontoast.tutti.protocol.apps.LaunchPlan
import app.beansontoast.tutti.protocol.apps.toDestination
import app.beansontoast.tutti.protocol.apps.RestWait
import app.beansontoast.tutti.protocol.apps.AppLibrary
import app.beansontoast.tutti.protocol.apps.AppsScreen
import app.beansontoast.tutti.protocol.apps.AppsScreenOpener
import app.beansontoast.tutti.protocol.apps.AppsScreenRoute
import app.beansontoast.tutti.protocol.apps.IconAttempt
import app.beansontoast.tutti.protocol.apps.IconBook
import app.beansontoast.tutti.protocol.apps.IconOutcome
import app.beansontoast.tutti.protocol.apps.KnownApp
import app.beansontoast.tutti.protocol.apps.LaunchBook
import app.beansontoast.tutti.protocol.apps.LaunchEffect
import app.beansontoast.tutti.protocol.apps.LaunchLink
import app.beansontoast.tutti.protocol.apps.AppHistory
import app.beansontoast.tutti.protocol.apps.LaunchQueue
import app.beansontoast.tutti.protocol.apps.LaunchStep
import app.beansontoast.tutti.protocol.apps.LaunchVerdict
import app.beansontoast.tutti.protocol.apps.LaunchResult
import app.beansontoast.tutti.platform.diagnostic.AppLog
import app.beansontoast.tutti.protocol.diagnostic.EventLog
import app.beansontoast.tutti.protocol.diagnostic.IssueLink
import app.beansontoast.tutti.protocol.apps.LaunchRoute
import app.beansontoast.tutti.protocol.net.PollMisses
import app.beansontoast.tutti.protocol.net.ReconnectPace
import app.beansontoast.tutti.protocol.net.Redact
import app.beansontoast.tutti.protocol.net.other
import app.beansontoast.tutti.protocol.bravia.TvApp
import app.beansontoast.tutti.platform.data.ResumeStore
import app.beansontoast.tutti.protocol.resume.ResumeChange
import app.beansontoast.tutti.protocol.resume.ResumeLook
import app.beansontoast.tutti.protocol.resume.ResumePoint
import app.beansontoast.tutti.protocol.resume.ResumeArrival
import app.beansontoast.tutti.protocol.resume.ResumePlan
import app.beansontoast.tutti.protocol.resume.ResumeRecord
import app.beansontoast.tutti.protocol.resume.ResumeTrace
import app.beansontoast.tutti.protocol.resume.ResumeTracker
import app.beansontoast.tutti.protocol.resume.ResumeWatch
import app.beansontoast.tutti.protocol.sound.SoundOutput
import app.beansontoast.tutti.protocol.sound.SoundRoute
import app.beansontoast.tutti.protocol.sound.SoundSigns
import app.beansontoast.tutti.protocol.sound.SoundTruth
import java.io.File
import app.beansontoast.tutti.protocol.atv.AtvPairing
import app.beansontoast.tutti.protocol.atv.AtvRemote
import app.beansontoast.tutti.protocol.atv.ClientDeviceInfo
import app.beansontoast.tutti.protocol.atv.HardwareKey
import app.beansontoast.tutti.protocol.atv.HoldLease
import app.beansontoast.tutti.protocol.atv.ImeStyle
import app.beansontoast.tutti.protocol.atv.KeyBacklog
import app.beansontoast.tutti.protocol.atv.KeyHold
import app.beansontoast.tutti.protocol.atv.KeyMap
import app.beansontoast.tutti.protocol.atv.PairingFailure
import app.beansontoast.tutti.protocol.atv.PairingResult
import app.beansontoast.tutti.protocol.atv.V2Key
import app.beansontoast.tutti.protocol.bravia.AuthCookie
import app.beansontoast.tutti.protocol.bravia.BraviaClient
import app.beansontoast.tutti.protocol.bravia.BraviaError
import app.beansontoast.tutti.protocol.bravia.BraviaResult
import app.beansontoast.tutti.protocol.bravia.BraviaService
import app.beansontoast.tutti.protocol.bravia.CookieRenewal
import app.beansontoast.tutti.protocol.bravia.IpRegistration
import app.beansontoast.tutti.protocol.bravia.PowerStatus
import app.beansontoast.tutti.protocol.bravia.Registration
import app.beansontoast.tutti.protocol.bravia.getOrNull
import app.beansontoast.tutti.protocol.grpc.SonyCloudPlane
import app.beansontoast.tutti.protocol.net.LanAddress
import app.beansontoast.tutti.protocol.net.BarAddressOffer
import app.beansontoast.tutti.protocol.net.PublicKeyPin
import app.beansontoast.tutti.protocol.net.Rediscovery
import app.beansontoast.tutti.protocol.theatre.BarProbe
import app.beansontoast.tutti.protocol.net.ClientIdentity
import app.beansontoast.tutti.protocol.diagnostic.ErrorClass
import app.beansontoast.tutti.protocol.diagnostic.FailureReport
import app.beansontoast.tutti.protocol.net.TvPowerDecision
import app.beansontoast.tutti.protocol.net.TvPowerGuard
import app.beansontoast.tutti.protocol.net.TvPowerGuardState
import app.beansontoast.tutti.protocol.net.WakeAttempt
import app.beansontoast.tutti.protocol.net.WakeOnLan
import app.beansontoast.tutti.protocol.scenes.AppProfile
import app.beansontoast.tutti.protocol.scenes.AppProfiles
import app.beansontoast.tutti.protocol.scenes.DeviceSnapshot
import app.beansontoast.tutti.protocol.scenes.Scene
import app.beansontoast.tutti.protocol.scenes.SceneActuator
import app.beansontoast.tutti.protocol.scenes.SceneEngine
import app.beansontoast.tutti.protocol.scenes.SceneKey
import app.beansontoast.tutti.protocol.picture.PictureContext
import app.beansontoast.tutti.protocol.picture.PictureFollow
import app.beansontoast.tutti.protocol.picture.PictureFollowConfig
import app.beansontoast.tutti.protocol.picture.PictureFollowState
import app.beansontoast.tutti.protocol.scenes.SceneMatch
import app.beansontoast.tutti.protocol.scenes.SceneRunner
import app.beansontoast.tutti.protocol.scenes.SceneStep
import app.beansontoast.tutti.protocol.scenes.SceneUndo
import app.beansontoast.tutti.protocol.scenes.SceneValue
import app.beansontoast.tutti.protocol.theatre.BarHttpClient
import app.beansontoast.tutti.protocol.theatre.BarHttpUnavailable
import app.beansontoast.tutti.protocol.theatre.FeatureKind
import app.beansontoast.tutti.protocol.theatre.SilenceWatch
import app.beansontoast.tutti.protocol.theatre.TheatreClient
import app.beansontoast.tutti.protocol.theatre.TheatreFeature
import app.beansontoast.tutti.protocol.theatre.TheatreState
import app.beansontoast.tutti.platform.voice.VoiceCapture
import app.beansontoast.tutti.protocol.atv.VoiceEvent
import app.beansontoast.tutti.protocol.atv.VoiceState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.runningFold
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.isActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.channels.Channel
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.util.concurrent.atomic.AtomicInteger
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLException

/**
 * The one owner of the three device sessions (remote v2, BRAVIA REST, soundbar TCP).
 *
 * Every action returns at once: the reducers update state before the network, so the UI
 * (and the caller's haptic) responds within a frame. Sessions run while at least one
 * holder has called [retain], and pause [PAUSE_DEBOUNCE_MS] after the last [release].
 *
 * Hooks for the widget, Quick Settings tile and media notification: inject this singleton,
 * call [retain]/[release] around their lifetime, read [state] and [events], and use
 * [power], [setVolume], [volumeStep], [toggleMute], [applyScene] and [run].
 */
@Singleton
class TuttiController @Inject constructor(
    @ApplicationContext private val context: Context,
    private val store: TuttiStore,
    private val secure: SecureStore,
    private val identities: ClientIdentityStore,
    private val tls: app.beansontoast.tutti.protocol.net.TlsConnector,
    private val tcp: app.beansontoast.tutti.protocol.net.TcpConnector,
    val cloud: SonyCloudPlane,
    cast: app.beansontoast.tutti.protocol.cast.CastConnector,
    private val discovery: app.beansontoast.tutti.platform.discovery.TvDiscovery,
    private val lan: app.beansontoast.tutti.platform.net.LocalNetworkPermission,
) {
    /** Application-lifetime scope; widgets may launch into it. */
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default + loggingHandler { Log.e(TAG, it) })

    private val theatre = TheatreClient(tcp, scope)
    // elapsedRealtime counts deep sleep: a session left over from before the screen went off is judged on it.
    private val atv = AtvRemote(
        connector = tls,
        scope = scope,
        deviceInfo = ClientDeviceInfo(model = "tutti", packageName = context.packageName),
        clock = SystemClock::elapsedRealtime,
        onImeStyleLearnt = { style -> remoteHost?.let { saveImeStyle(it, style) } },
    )

    private fun imeStylePrefs() = context.getSharedPreferences("ime_style", Context.MODE_PRIVATE)

    private fun loadImeStyle(host: String): ImeStyle =
        imeStylePrefs().getString(host, null)?.let { name -> ImeStyle.entries.firstOrNull { it.name == name } } ?: ImeStyle.UNKNOWN

    private fun saveImeStyle(host: String, style: ImeStyle) {
        if (style == ImeStyle.UNKNOWN) return
        imeStylePrefs().edit().putString(host, style.name).apply()
    }

    @Volatile private var psk: String? = null

    /** Whether a PSK is stored, for the setup checklist; never the key itself. */
    private val pskSet = MutableStateFlow(false)

    /** The IP-control cookie (Sony's "Normal" auth, from the code shown on the TV). Never logged. */
    @Volatile private var ipCookie: AuthCookie? = null
    private val ipCode = MutableStateFlow(IpCodeStatus.NONE)

    /** When renewal was last tried (epoch ms), so a TV that renews without a new cookie, or can't be reached, is not asked every poll. */
    @Volatile private var renewTriedAt = 0L

    /** The transport and client id between asking the TV for its code and sending it back. */
    @Volatile private var codeSession: Pair<OkHttpBraviaTransport, String>? = null
    private val technical = MutableStateFlow(TechnicalReadouts())
    @Volatile private var bravia: BraviaClient? = null
    @Volatile private var braviaTransport: OkHttpBraviaTransport? = null

    /** Official icons, cached by package in the app cache dir. */
    private val iconDir: File get() = File(context.cacheDir, "app-icons")
    private val icons = MutableStateFlow<Map<String, String>>(emptyMap())
    private val iconBook = MutableStateFlow(IconBook())
    private val iconPass = Mutex()
    @Volatile private var tvHostForIcons: String? = null
    private val library = combine(store.apps, icons) { seen, cached -> AppLibrary.all(seen) to cached }

    private val links = MutableStateFlow(Links())
    private val linkNotes = MutableStateFlow(LinkNotes())
    private val tv = MutableStateFlow(TvState())
    private val voiceZoom = MutableStateFlow(false)
    private val progress = MutableStateFlow<Map<String, SceneRun>>(emptyMap())
    private val activeSceneId = MutableStateFlow<String?>(null)
    /** One level of "undo the last scene", taken just before a scene runs ([SceneUndo]). */
    private val sceneUndo = MutableStateFlow<SceneUndo?>(null)
    /** The high-volume guard's runtime: unlocked, its pending question, the quick surfaces' notice. */
    private val guard = MutableStateFlow(GuardRuntime())
    /** Bumped when a cap for tonight runs out, so the state drops it on time. */
    private val capClock = MutableStateFlow(0)
    private val pairing = MutableStateFlow<PairingUi>(PairingUi.Idle)
    private val overrides = MutableStateFlow(Overrides())
    /** App launches, optimistic ([LaunchQueue]): what is in flight and the app shown meanwhile. */
    private val launches = MutableStateFlow(LaunchBook())
    private val restart = MutableStateFlow(0)
    private val planeRestarts = PlaneRestarts()

    /**
     * The identity a pinned TV plane presented instead of a trusted one, at most one per plane,
     * waiting for [app.beansontoast.tutti.protocol.net.AutoTrust] to admit it ([autoTrust]) or drop it.
     * [event] is the recorded mismatch, whose labels the admission entry reuses. Cleared by pairing.
     */
    private data class TrustOffer(val pending: app.beansontoast.tutti.protocol.net.PendingIdentity, val event: app.beansontoast.tutti.protocol.net.PinMismatchEvent)

    private val trustOffers = MutableStateFlow<Map<app.beansontoast.tutti.protocol.net.PinPlane, TrustOffer>>(emptyMap())

    /** Watches [trustOffers] against the links; started by the first mismatch. */
    private val autoTrustWatch by lazy {
        scope.launch { combine(trustOffers, links) { offers, current -> offers to current }.collect { (offers, current) -> autoTrust(offers, current) } }
    }

    /** The host the Remote v2 session talks to, for [app.beansontoast.tutti.protocol.net.TrustGate]. */
    @Volatile private var remoteHost: String? = null

    private val pinMismatchList = MutableStateFlow<List<app.beansontoast.tutti.protocol.net.PinMismatchEvent>>(emptyList())

    /** Recorded pin mismatches, newest first, for the developer-mode diagnostics (Technical details). */
    val pinMismatches: StateFlow<List<app.beansontoast.tutti.protocol.net.PinMismatchEvent>> = pinMismatchList

    private val wakeEpoch = MutableStateFlow(0)
    private val barRetryEpoch = MutableStateFlow(0)
    /** Host and monotonic deadline for a silent bar (TCP 33336 open, 0 bytes): survives stopIfIdle/restart. */
    @Volatile private var barSilentHost: String? = null
    @Volatile private var barSilentUntilMs: Long = 0L
    private val wakeLog = app.beansontoast.tutti.protocol.net.WakeLog()

    /** Ends the reconnect backoffs, and says why in the event log (once per cause per window). */
    private fun signalWake(cause: String) {
        wakeLog.note(cause, SystemClock.elapsedRealtime())?.let { logConnection(it) }
        wakeEpoch.update { it + 1 }
    }

    /** One connection line for the event log, about the app's own doing. */
    private fun logConnection(line: String) {
        Log.i(TAG, line)
        AppLog.events.record(EventLog.Kind.CONNECTION, line)
    }
    private val restPollNudge = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    private val appInForeground = MutableStateFlow(false)
    private val tvPowerLock = Mutex()
    private val tvPowerGuard = MutableStateFlow(TvPowerGuardState())
    private var wakeJob: Job? = null
    @Volatile private var activeWake: Deferred<WakeAttempt.Cause?>? = null

    /** Called by [app.beansontoast.tutti.MainActivity] on start/stop so Cast and LAN recovery follow visibility. */
    fun appForeground(inFront: Boolean) {
        val was = appInForeground.value
        appInForeground.value = inFront
        if (inFront && !was) {
            LanRoute.clearRefused()
            signalWake("foreground")
            castWatcher.networkChanged(dropped = false)
        }
    }

    /** Latest level to send; a Channel, not a StateFlow, so setting the level it already holds still sends it. */
    private val volumeTarget = Channel<Int>(Channel.CONFLATED)
    /** The same for the TV's own speakers, never mixed with the bar's: a level means nothing on the other device. */
    private val tvVolumeTarget = Channel<Int>(Channel.CONFLATED)

    /** One change of output at a time ([applySoundOutput]). */
    private val soundOutputLock = Mutex()

    /** Changes as an output is asked and settled, so a poll that read across one is not believed. */
    private val soundOutputTurn = java.util.concurrent.atomic.AtomicInteger()

    /** The bar's level when tutti moved the sound to the TV: it never comes back louder. */
    @Volatile private var barLevelLeft: Int? = null
    private val waking = MutableStateFlow(false)
    private val wakeOnLan = WakeOnLanSender(context, lan::require)

    /** How the remote's last connect failed (`ErrorClass`), so a failed wake can tell "nothing there" from "refused". */
    @Volatile
    private var tvLastConnect: String? = null

    /** The TV's remote link was up this session, and went down at [tvDownSince] (elapsedRealtime). */
    @Volatile private var tvWasUp = false

    @Volatile private var tvDownSince: Long? = null

    /** The TV's remote link was up when the last holder let go ([release]). */
    @Volatile private var tvUpWhenLeft = false

    /** The app came back to a TV link it must connect again ([TvLinkRule.resumes]), until it is up or settled. */
    private val tvResuming = MutableStateFlow(false)

    /** Time to ready per link, for the diagnostic ([LinkTimings]). */
    val linkTimings = app.beansontoast.tutti.protocol.diagnostic.LinkTimings()

    /** The raw numbers of the last Cast media statuses (time, duration, state), for the diagnostic. Never a title. */
    val castReadings = app.beansontoast.tutti.protocol.cast.CastReadings()

    /** When each device was last looked for by mDNS (elapsedRealtime), for [Rediscovery.due]. */
    @Volatile private var tvBrowsedAt: Long? = null

    @Volatile private var barBrowsedAt: Long? = null

    /** Rediscovery moved the TV to a new address in this process, for the diagnostic ([TvAddressFacts]). */
    @Volatile var tvMovedThisSession: Boolean = false
        private set

    /** The bar's model as it last named it, so an offer is only ever the same model. */
    @Volatile private var barModel: String? = null

    private val barOffer = MutableStateFlow<BarAddressOffer?>(null)

    /**
     * The soundbar seems to answer at another address ([Rediscovery.barOffer]): an offer the
     * Connexions sheet shows, applied only by [useBarAddressOffer]. Never applied on its own.
     */
    val barAddressOffer: StateFlow<BarAddressOffer?> = barOffer

    /** The remote's current target (a device id), as [TargetController] reports it, for scenes' [SceneKey.TARGET]. */
    private val remoteTarget = MutableStateFlow<String?>(null)

    private val targetAsks = MutableSharedFlow<String>(extraBufferCapacity = 1)

    /** A scene's [SceneStep.Target]: [TargetController] points the remote at this device. */
    val sceneTargets: SharedFlow<String> = targetAsks.asSharedFlow()

    /** The devices a scene can point the remote at (never the bar), id to name, for the scene editor. */
    val targetNames: StateFlow<Map<String, String>> = store.deviceList
        .map { list -> list.devices.filter { it.kind != app.beansontoast.tutti.protocol.devices.DeviceKind.SOUNDBAR }.associate { it.id to it.name } }
        .distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** Called by [TargetController] whenever the remote's target changes. */
    fun reportTarget(id: String?) {
        remoteTarget.value = id
    }

    private val mutableEvents = MutableSharedFlow<TuttiEvent>(extraBufferCapacity = 16)
    val events: SharedFlow<TuttiEvent> = mutableEvents.asSharedFlow()

    /**
     * [LocalNetworkPermission] says no (asked and refused, or simply never granted): every LAN
     * link is down for that reason alone. Cleared by [onLanPermissionGranted], re-raised by the
     * gates in the loops while it stays missing.
     */
    private val lanMissing = MutableStateFlow(false)

    private data class Overrides(val volume: Int? = null, val powered: Boolean? = null, val tvVolume: Int? = null)

    private data class GuardRuntime(val unlocked: Boolean = false, val ask: VolumeAsk? = null, val notice: Boolean = false)

    private data class VolumeExtra(val guard: GuardRuntime, val undo: SceneUndo?, val capClock: Int, val target: String?)

    private data class Stored(
        val devices: app.beansontoast.tutti.platform.data.Devices,
        val prefs: app.beansontoast.tutti.platform.data.AppPrefs,
        val dock: DockConfig,
        val scenes: List<Scene>,
        val profiles: List<AppProfile>,
    )

    private data class Live(
        val tv: TvState,
        val remote: app.beansontoast.tutti.protocol.atv.RemoteState,
        val bar: TheatreState,
        val links: Links,
        val voiceZoom: Boolean,
    )

    private data class Extra(
        val progress: Map<String, SceneRun>,
        val activeSceneId: String?,
        val pairing: PairingUi,
        val cloud: app.beansontoast.tutti.protocol.grpc.CloudPlaneState,
        val overrides: Overrides,
        val waking: Boolean,
        val linkNotes: LinkNotes,
        val launches: LaunchBook,
        val lanMissing: Boolean,
    )

    private val stored = combine(store.devices, store.prefs, store.dock, store.scenes, store.profiles) { d, p, k, s, f -> Stored(d, p, k, s, f) }
    private val live = combine(tv, atv.state, theatre.state, links, voiceZoom) { t, r, b, l, v -> Live(t, r, b, l, v) }
    private val extra = combine(progress, activeSceneId, pairing, cloud.state, combine(combine(overrides, waking, linkNotes, launches) { o, w, n, l -> Quad(o, w, n, l) }, lanMissing) { q, m -> Extras(q, m) }) { p, a, q, c, o ->
        Extra(p, a, q, c, o.quad.overrides, o.quad.waking, o.quad.linkNotes, o.quad.launches, o.lanMissing)
    }

    private data class Quad(val overrides: Overrides, val waking: Boolean, val linkNotes: LinkNotes, val launches: LaunchBook)

    private data class Extras(val quad: Quad, val lanMissing: Boolean)

    private val volumeExtra = combine(guard, sceneUndo, capClock, remoteTarget) { g, u, c, t -> VolumeExtra(g, u, c, t) }

    private val credentials = combine(pskSet, ipCode, ::Pair)

    val state: StateFlow<TuttiUiState> = combine(stored, live, extra, library, combine(credentials, technical, volumeExtra, ::Triple)) { s, l, e, a, k ->
        build(s, l, e, k.third).copy(apps = a.first, appIcons = a.second, linkNotes = e.linkNotes, pskSet = k.first.first, ipCode = k.first.second, technical = k.second)
    }
        .stateIn(scope, SharingStarted.Eagerly, TuttiUiState())

    private val remoteFront = MutableStateFlow(false)

    /** Set by the switch-off timer while it follows an episode: Cast keeps reading with the remote out of sight. */
    private val castKeep = MutableStateFlow(false)

    fun keepCast(on: Boolean) {
        castKeep.value = on
    }

    /**
     * Set by the remote screen while it is in front: volume rocker and hardware keyboard go to
     * the devices, and Cast reads what the TV plays ([castNowPlaying]).
     */
    var remoteInFront: Boolean
        get() = remoteFront.value
        set(value) {
            remoteFront.value = value
        }

    private val castWatcher = CastWatcher(
        connector = cast,
        scope = scope,
        active = CastWatcher.activeFrom(
            inFront = combine(remoteFront, appInForeground, castKeep) { front, fg, keep -> (front && fg) || keep },
            host = store.devices.map { it.tv?.host }.distinctUntilChanged(),
            tvOn = combine(
                state.map { it.powered },
                links.map { it.tvShown.link == Link.CONNECTING },
                castKeep,
            ) { powered, reconnecting, keep -> Triple(powered, reconnecting, keep) }
                .runningFold(false) { wasOn, (powered, reconnecting, keep) ->
                    when {
                        powered == true -> true
                        powered == false -> false
                        keep -> true
                        else -> wasOn && reconnecting
                    }
                }
                .distinctUntilChanged(),
        ),
        clock = System::currentTimeMillis,
        log = { Log.i(TAG, it) },
        onReady = { linkTimings.record(app.beansontoast.tutti.protocol.diagnostic.TimedLink.CAST, it) },
        onReading = castReadings::record,
        event = { AppLog.events.record(EventLog.Kind.CAST, it) },
        diagnose = { LanRoute.facts(context, it).line() },
        // What proves a held Cast item over: standby, another package in front, a tuner or input.
        context = state.map {
            app.beansontoast.tutti.protocol.cast.CastContext(
                standby = it.powered == false || it.tv.power == PowerStatus.STANDBY,
                foreground = it.remote.currentApp,
                source = it.tv.playing?.takeIf { p -> p.isTuner || p.isExternalInput }?.uri,
            )
        },
    )

    /**
     * What Cast reports the TV playing, while the remote is in front; null otherwise or when
     * nothing is reported. Personal viewing data: never logged, stored or put in the diagnostic.
     */
    val castNowPlaying: StateFlow<app.beansontoast.tutti.protocol.cast.CastNowPlaying?> get() = castWatcher.nowPlaying

    /** Receiver apps that said no to a playback rate this run: the Speed chip hides for them. */
    val castSpeedRefused: StateFlow<Set<String>> get() = castWatcher.speedRefused

    /** Asks the Cast app in front to play at [rate] (the Playback sheet's Speed picker). */
    suspend fun setCastSpeed(rate: Double): app.beansontoast.tutti.protocol.cast.CastSpeedResult = castWatcher.setSpeed(rate)

    /** Nudges Cast to poll the TV right away (e.g. when the Playback sheet opens). */
    fun refreshCast() = castWatcher.refreshSoon(followUp = true)

    /** Receiver apps that refused a SEEK this run: Say again? hides for them. */
    val castSeekRefused: StateFlow<Set<String>> get() = castWatcher.seekRefused

    /** What the last Say again? turned on and must put back, while its hold runs. */
    private var sayAgainHeld: app.beansontoast.tutti.protocol.cast.CastSayAgain.Restore? = null
    private var sayAgainJob: Job? = null

    /**
     * Say again? (Erwann, 2026-11-12, « Hein ? »): seeks the Cast app back [seconds], turns captions
     * (Cast text tracks, when the status lists some) and the bar's voice enhancement on for the
     * replayed span, then puts back exactly what it changed, unless he changed it himself meanwhile.
     * The event log gets the app, package, seconds and outcomes, never a title or a position.
     */
    fun sayAgain(seconds: Int) {
        scope.launch {
            val cast = castWatcher.nowPlaying.value ?: return@launch
            val at = cast.positionAt(System.currentTimeMillis()) ?: return@launch
            val tracks = castWatcher.tracks
            val bar = state.value.bar
            val voiceOn = if (bar.connected) bar.isOn(TheatreFeature.VOICE) else null
            val back = app.beansontoast.tutti.protocol.cast.CastSayAgain.seconds(seconds)
            val plan = app.beansontoast.tutti.protocol.cast.CastSayAgain.plan(
                at, back, cast.playbackRate, tracks, voiceOn, java.util.Locale.getDefault().language, sayAgainHeld,
            )
            val result = castWatcher.seek(plan.seekTo)
            if (result !is app.beansontoast.tutti.protocol.cast.CastSpeedResult.Accepted) {
                AppLog.events.record(EventLog.Kind.CAST, app.beansontoast.tutti.protocol.cast.CastSayAgain.logLine(cast.appId, castWatcher.foreground, back, result, "untouched", "untouched"))
                return@launch
            }
            var restore = plan.restore
            val captions = when {
                plan.captions != null -> {
                    val set = castWatcher.setTracks(plan.captions!!)
                    if (set is app.beansontoast.tutti.protocol.cast.CastSpeedResult.Accepted) {
                        "on"
                    } else {
                        // Not ours to put back if it never went on.
                        if (sayAgainHeld?.tracksSet == null) restore = restore.copy(tracksBefore = null, tracksSet = null)
                        "refused"
                    }
                }
                tracks.captionsOn -> "already on"
                !tracks.known -> "no tracks listed"
                else -> "no text track"
            }
            if (plan.voice) theatre.setToggle(TheatreFeature.VOICE, true)
            val voice = when {
                plan.voice -> "on"
                voiceOn == true -> "already on"
                else -> "bar unreported"
            }
            AppLog.events.record(EventLog.Kind.CAST, app.beansontoast.tutti.protocol.cast.CastSayAgain.logLine(cast.appId, castWatcher.foreground, back, result, captions, voice))
            sayAgainHeld = restore
            sayAgainJob?.cancel()
            sayAgainJob = scope.launch {
                delay(plan.holdMs)
                restoreSayAgain()
            }
        }
    }

    private suspend fun restoreSayAgain() {
        val held = sayAgainHeld ?: return
        sayAgainHeld = null
        val tracks = app.beansontoast.tutti.protocol.cast.CastSayAgain.restoreTracks(held, castWatcher.tracks)
        val tracksResult = tracks?.let { castWatcher.setTracks(it) }
        val bar = state.value.bar
        val voice = app.beansontoast.tutti.protocol.cast.CastSayAgain.restoreVoice(held, if (bar.connected) bar.isOn(TheatreFeature.VOICE) else null)
        if (voice != null) theatre.setToggle(TheatreFeature.VOICE, voice)
        val captionsWord = when {
            tracksResult == null -> "left"
            tracksResult is app.beansontoast.tutti.protocol.cast.CastSpeedResult.Accepted -> "put back"
            else -> "not put back"
        }
        AppLog.events.record(EventLog.Kind.CAST, "say again: captions $captionsWord, voice ${if (voice != null) "put back" else "left"}")
    }

    fun setSayAgainSeconds(seconds: Int) {
        if (seconds !in app.beansontoast.tutti.protocol.cast.CastSayAgain.SECONDS) return
        scope.launch { store.updatePrefs { it.copy(sayAgainSeconds = seconds) } }
    }

    /** Set while the keyboard mirror field has focus: printable hardware keys stay in the field. */
    @Volatile var typing: Boolean = false

    private val lock = Any()
    private var holders = 0
    private var sessionsJob: Job? = null
    private var epoch = 0
    private var lingerJob: Job? = null
    private var sceneJob: Job? = null
    private var pairingJob: Job? = null
    private var overrideJob: Job? = null
    @Volatile private var codeAnswer: CompletableDeferred<String?>? = null

    /**
     * The TV's foreground app and the one before it, from the remote v2's reports. Declared before
     * `init`: its collector runs on Dispatchers.Default and could read the field before the
     * constructor reached it, and the NPE then ended that collector for the process's life.
     */
    private val appHistory = MutableStateFlow(AppHistory())

    /** The picture-follows state ([followPicture]); declared before `init` for the same reason. */
    private val mutablePictureFollow = MutableStateFlow(PictureFollowState())
    private val pictureFollowLock = Mutex()

    /** Where the picture-follows rules stand (holding, paused by hand), for Settings' line. */
    val pictureFollow: StateFlow<PictureFollowState> = mutablePictureFollow

    private val resumeStore = ResumeStore(context)
    private val resumeKept = MutableStateFlow<ResumePoint?>(null)

    /** Where the TV was when it went off, for the card's "Resume"; null when there is nothing to go back to. */
    val resumePoint: StateFlow<ResumePoint?> = resumeKept
    private val resumeLock = Mutex()
    private var resumeTracker = ResumeTracker()

    /** What the file holds, so it is written only when that changes ([ResumeTracker.worthWriting]). */
    private var resumeWritten = ResumeRecord()

    /** The last look at the TV, looked at again while it stays on. */
    @Volatile private var resumeLooked: ResumeLook? = null

    /** Counts what he does to the TV himself: a resume still watching it then stops, and sends nothing. */
    private val handsOn = MutableStateFlow(0)

    private suspend fun resumeLook(look: ResumeLook) = resumeLock.withLock {
        resumeLooked = look
        val (next, change) = resumeTracker.look(look, System.currentTimeMillis())
        resumeTracker = next
        when (change) {
            ResumeChange.None -> Unit
            is ResumeChange.Keep -> resumeKept.value = change.point
            ResumeChange.Drop -> resumeKept.value = null
        }
        writeResume()
    }

    private suspend fun keepResume(point: ResumePoint?) = resumeLock.withLock {
        resumeKept.value = point
        writeResume()
    }

    /** Under [resumeLock]. Keeps the point on offer and where the TV was last seen on, across a restart. */
    private suspend fun writeResume() {
        val record = (resumeTracker.lastSeen(System.currentTimeMillis()) ?: ResumeRecord()).copy(kept = resumeKept.value)
        if (!ResumeTracker.worthWriting(resumeWritten, record)) return
        resumeWritten = record
        withContext(Dispatchers.IO) { resumeStore.write(record) }
    }

    /** A resume waiting for its launch to go: [link] is YouTube's video and second. */
    private class PendingResume(val link: String?, val askedAt: Long, val wakes: Boolean)

    private val pendingResumes = java.util.concurrent.ConcurrentHashMap<String, PendingResume>()

    /**
     * The card's "Resume" (Erwann, 2026-12-30): turns the TV on and goes back to the kept app, video
     * or input. An app goes through [LaunchQueue] like a tap, which wakes, waits and says what
     * failed; what is sent once the TV is on is [returnTo]'s choice, often nothing at all.
     */
    fun resumeWhereLeft() {
        val point = resumeKept.value ?: return
        if (!point.validAt(System.currentTimeMillis())) {
            scope.launch { keepResume(null) }
            return
        }
        val source = point.source
        if (source == null) {
            val app = point.packageName ?: return
            pendingDestinations.remove(app)
            pendingResumes[app] = PendingResume(
                link = point.link,
                askedAt = SystemClock.elapsedRealtime(),
                wakes = launchReadiness(app, wake = true) == LaunchLink.ASLEEP,
            )
            handleLaunch(tapLaunch(app, await = false, wake = true).second)
            return
        }
        scope.launch {
            val asked = SystemClock.elapsedRealtime()
            val hands = handsOn.value
            startPower(PowerTarget.TV, on = true)
            val on = withTimeoutOrNull(WAKE_TIMEOUT_MS) {
                combine(atv.state, tv, links) { remote, rest, link ->
                    link.rest == Link.ONLINE && tvPoweredFrom(remote.powered, true, rest.power) == true
                }.first { it }
            } != null
            if (!on) {
                actionFailed("resume: back to the input", "tv on over IP control not seen in time")
                return@launch
            }
            var trace = ResumeTrace(wokenMs = SystemClock.elapsedRealtime() - asked)
            delay(WAKE_KEY_SETTLE_MS)
            // Sent again once if the TV's home came over it; an input already on screen is left alone.
            for (round in 1..2) {
                if (handsOn.value != hands) {
                    trace = trace.step("he took over")
                    break
                }
                val shown = bravia?.playingContent()
                if (shown?.getOrNull()?.uri == source) {
                    trace = trace.step("input already there")
                    break
                }
                // Nothing readable after sending once: no proof it was lost, so it is not sent again.
                if (round == 2 && shown !is BraviaResult.Ok) break
                // Not [switchInput]: its failure names the uri, and a channel's is viewing data.
                val result = bravia?.setPlayContent(source)
                trace = trace.step(if (result is BraviaResult.Ok) "input sent" else "input refused")
                if (result !is BraviaResult.Ok) {
                    actionFailed("resume: back to the input", outcomeOf(result))
                    break
                }
                tv.update { it.copy(input = source) }
                if (round == 1) delay(ResumeWatch.HOLD_MS)
            }
            AppLog.events.record(EventLog.Kind.LAUNCH, trace.line())
        }
    }

    /** The app in front as the TV says it on this connection; null while it is only remembered. */
    private fun frontNow(): String? = atv.state.value.let { remote -> remote.currentApp.takeIf { remote.ready && remote.appHeard } }

    /** Watches the TV settle ([ResumeWatch]); null when he took over, or switched it off, meanwhile. */
    private suspend fun watchReturn(packageName: String, limitMs: Long, hands: Int): Pair<ResumeArrival, ResumeWatch>? {
        var watch = ResumeWatch(packageName, startedAt = SystemClock.elapsedRealtime(), limitMs = limitMs)
        while (true) {
            if (handsOn.value != hands || tvPoweredFrom(atv.state.value.powered, links.value.rest == Link.ONLINE, tv.value.power) == false) return null
            val now = SystemClock.elapsedRealtime()
            val front = frontNow()
            watch = watch.look(front, now)
            watch.arrival(now)?.let { return it to watch }
            withTimeoutOrNull((watch.nextAt(now) - now).coerceAtLeast(1)) {
                combine(atv.state, handsOn) { _, touched -> touched != hands || frontNow() != front }.first { it }
            }
        }
    }

    /**
     * Back to [packageName] on a TV that is on. First a look: an app the TV brought back by itself
     * keeps its page only if nothing is sent to it. Else the app comes forward by the route least
     * likely to reset it ([ResumePlan]), and once more if the TV's home then covers it.
     */
    private suspend fun returnTo(packageName: String, resume: PendingResume): LaunchResult {
        val hands = handsOn.value
        val started = SystemClock.elapsedRealtime()
        var trace = ResumeTrace(wokenMs = (started - resume.askedAt).takeIf { resume.wakes })
        var result = LaunchResult(packageName, LaunchVerdict.CONFIRMED, emptyList())
        try {
            for (round in 1..2) {
                val from = SystemClock.elapsedRealtime()
                val seen = watchReturn(packageName, if (round == 1) ResumeWatch.LIMIT_MS else ResumeWatch.HOLD_MS, hands)
                if (seen == null) {
                    trace = trace.step("he took over")
                    break
                }
                val (arrival, watch) = seen
                trace = trace.watched(arrival, SystemClock.elapsedRealtime() - from, watch.leftAt?.let { it - from })
                if (arrival == ResumeArrival.THERE || (round == 2 && arrival == ResumeArrival.UNKNOWN)) break
                val sentAt = SystemClock.elapsedRealtime()
                result = launchRoutes(packageName, fresh = true) { online, uri -> ResumePlan.routes(packageName, resume.link, online, uri) }
                trace = trace.launched(result, SystemClock.elapsedRealtime() - sentAt)
                if (result.verdict != LaunchVerdict.CONFIRMED) break
            }
        } finally {
            lastLaunchTrace = trace.line()
        }
        return result
    }

    init {
        AppLog.events.known = ::knownSecrets
        scope.launch {
            val now = System.currentTimeMillis()
            val stored = withContext(Dispatchers.IO) { resumeStore.read() }
            resumeLock.withLock {
                resumeWritten = stored
                val current = stored.at(now)
                resumeTracker = ResumeTracker.restored(current)
                resumeKept.value = current.kept
                writeResume()
            }
            combine(state, castNowPlaying) { s, cast ->
                ResumeLook(
                    powered = tvPoweredFrom(s.remote.powered, s.links.rest == Link.ONLINE, s.tv.power),
                    foreground = s.remote.currentApp.takeIf { s.remote.appHeard },
                    source = s.tv.playing?.takeIf { p -> s.links.rest == Link.ONLINE && (p.isTuner || p.isExternalInput) }?.uri,
                    cast = cast,
                )
            }.distinctUntilChanged().collect(::resumeLook)
        }
        scope.launch {
            // While the TV stays on with nothing changing, a long stay at home still counts as having left.
            state.map { tvPoweredFrom(it.remote.powered, it.links.rest == Link.ONLINE, it.tv.power) }.distinctUntilChanged().collectLatest { on ->
                while (on == true) {
                    delay(ResumeTracker.LOOK_EVERY_MS)
                    resumeLooked?.takeIf { it.powered == true }?.let { resumeLook(it) }
                }
            }
        }
        scope.launch {
            // Used or not, the point is over once the TV has been on a while; a wake that fails keeps it.
            state.map { tvPoweredFrom(it.remote.powered, it.links.rest == Link.ONLINE, it.tv.power) }.distinctUntilChanged().collectLatest { on ->
                if (on == true) {
                    delay(RESUME_DROP_MS)
                    keepResume(null)
                }
            }
        }
        scope.launch {
            resumeKept.collectLatest { point ->
                if (point != null) {
                    delay((point.seenAt + ResumePoint.KEEP_MS - System.currentTimeMillis()).coerceAtLeast(0))
                    keepResume(null)
                }
            }
        }
        // Each plane's connection changes, for the developer event log.
        scope.launch {
            var before: Links? = null
            links.collect { now ->
                val was = before
                before = now
                if (was != null) {
                    if (was.tv != now.tv) AppLog.events.record(EventLog.Kind.CONNECTION, "remote ${was.tv} -> ${now.tv}")
                    if (was.rest != now.rest) AppLog.events.record(EventLog.Kind.CONNECTION, "rest ${was.rest} -> ${now.rest}")
                    if (was.bar != now.bar) AppLog.events.record(EventLog.Kind.CONNECTION, "bar ${was.bar} -> ${now.bar}")
                }
            }
        }
        scope.launch {
            pskSet.value = secure.tvPsk() != null
            ipCookie = secure.tvIpCookie()
            if (ipCookie != null && ipCode.value == IpCodeStatus.NONE) ipCode.value = IpCodeStatus.SET
        }
        scope.launch(Dispatchers.IO) {
            // A cached file that is not an image (an error page saved by an older build) would
            // count as cached forever and never be fetched again: drop it instead.
            val files = iconDir.listFiles().orEmpty().filter { it.isFile }
            val (cached, broken) = files.partition { file ->
                !file.name.endsWith(".part") && file.length() > 0 &&
                    runCatching { file.inputStream().use { input -> ByteArray(16).let { head -> AppIcons.looksLikeImage(head.copyOf(input.read(head).coerceAtLeast(0))) } } }.getOrDefault(false)
            }
            broken.forEach { it.delete() }
            icons.update { current -> cached.associate { it.name to it.path } + current }
        }
        scope.launch {
            for (level in volumeTarget) {
                theatre.setLevel(TheatreFeature.VOLUME, level)
                delay(VOLUME_SEND_INTERVAL_MS)
            }
        }
        scope.launch {
            // The sound can move without tutti: from the TV's menu, its own remote, or a bar that
            // drops off. The remote link's volume and the bar say something happened at once, so the
            // TV is asked again then rather than at the next poll; twice, since it may still be moving.
            state.map { s -> listOf(s.remote.volume?.let { it.max > 0 }, s.bar.connected, s.bar.liveOn(TheatreFeature.POWER), s.bar.value(TheatreFeature.INPUT)) }
                .distinctUntilChanged().drop(1).collectLatest {
                    restPollNudge.tryEmit(Unit)
                    delay(SOUND_MOVED_MS)
                    restPollNudge.tryEmit(Unit)
                }
        }
        scope.launch {
            state.filter { it.loaded && it.devices.tv != null && it.devices.bar != null }.map(::soundLine).distinctUntilChanged().collectLatest { line ->
                // A connect brings the sources in one by one: only where they settle is worth a line.
                delay(SOUND_LOG_MS)
                AppLog.events.record(EventLog.Kind.CONNECTION, line)
            }
        }
        scope.launch {
            var reached: Int? = null
            var reachedAt = 0L
            for (level in tvVolumeTarget) {
                val client = bravia?.takeIf { links.value.rest == Link.ONLINE && !pskRefused }
                // IP control sets a level outright; it is trusted only on the scale both planes share.
                if (client != null && atv.state.value.volume?.max == MAX_VOLUME && client.setSpeakerVolume(level) is BraviaResult.Ok) {
                    reached = level
                } else {
                    // The remote link only steps: walk there from the last level sent, else the last reported.
                    val fresh = reached.takeIf { SystemClock.elapsedRealtime() - reachedAt < OVERRIDE_MS }
                    val from = fresh ?: atv.state.value.volume?.level ?: continue
                    val steps = (level - from).coerceIn(-MAX_TV_WALK, MAX_TV_WALK)
                    val key = if (steps > 0) V2Key.VOLUME_UP else V2Key.VOLUME_DOWN
                    repeat(kotlin.math.abs(steps)) { atv.sendKey(key) }
                    reached = from + steps
                }
                reachedAt = SystemClock.elapsedRealtime()
                delay(VOLUME_SEND_INTERVAL_MS)
            }
        }
        scope.launch {
            // The mic closes the moment the session stops wanting audio: release, cap, failure, drop.
            atv.voice.map { it.capturing }.distinctUntilChanged().collect { capturing ->
                if (!capturing) micJob?.cancel()
            }
        }
        scope.launch {
            // The TV's own report replaces an optimistic app once no launch is in flight (LaunchQueue).
            atv.state.map { it.currentApp }.distinctUntilChanged().collect { app ->
                launchStep { LaunchQueue.foreground(it, app) }
            }
        }
        scope.launch {
            // The app before the one in front, for long-press Back (AppHistory).
            atv.state.map { it.currentApp }.distinctUntilChanged().collect { app -> appHistory.update { it.seen(app) } }
        }
        scope.launch {
            // The high-volume guard re-arms once the bar is below its line again, or once the bar's
            // link drops (a new session); a quick surface's notice goes with it.
            state.map { Triple(it.volume, it.bar.connected, guardLevel(it.prefs)) }.distinctUntilChanged().collect { (level, connected, line) ->
                guard.update { g ->
                    val unlocked = connected && VolumeRules.stillUnlocked(g.unlocked, level, line)
                    val notice = g.notice && connected && (level == null || level >= line)
                    if (unlocked == g.unlocked && notice == g.notice) g else g.copy(unlocked = unlocked, notice = notice)
                }
            }
        }
        // The network edge's gate for third-party services follows the settings (NonFreeGate).
        scope.launch { store.prefs.collect { app.beansontoast.tutti.platform.net.NonFreeGate.update(it) } }
        scope.launch {
            // A cap for tonight ends on time, and is then forgotten.
            store.prefs.map { it.tonightCap }.distinctUntilChanged().collectLatest { cap ->
                if (cap == null) return@collectLatest
                val left = cap.until - System.currentTimeMillis()
                if (left > 0) delay(left)
                capClock.update { it + 1 }
                store.updatePrefs { prefs -> if (prefs.tonightCap == cap) prefs.copy(tonightCap = null) else prefs }
            }
        }
        scope.launch {
            // The picture follows what's on (PictureFollow): the app from Remote v2, an external
            // input from REST's source, re-run once the poll has read the mode and the TV's list.
            combine(
                atv.state.map { it.currentApp }.distinctUntilChanged(),
                tv.map { Triple(it.playing?.uri, it.pictureMode != null, it.pictureModes) }.distinctUntilChanged(),
                store.prefs.map { it.pictureFollow }.distinctUntilChanged(),
                combine(store.profiles, store.scenes) { profiles, scenes -> pictureSceneApps(profiles, scenes) }.distinctUntilChanged(),
            ) { app, (source, _, modes), config, sceneApps -> PictureFollowInput(PictureFollow.contextOf(source, app), config, modes, sceneApps) }
                .distinctUntilChanged()
                .collect { input ->
                    followPicture { state ->
                        PictureFollow.onContext(state, input.config, input.context, tv.value.pictureMode, input.modes, SystemClock.elapsedRealtime(), input.sceneApps)
                    }
                }
        }
        scope.launch {
            // A mode tutti did not set is his: PictureFollow stops until standby.
            tv.map { it.pictureMode }.distinctUntilChanged().collect { mode ->
                followPicture { PictureFollow.onObserved(it, mode, SystemClock.elapsedRealtime()) }
            }
        }
        scope.launch {
            tv.map { it.power }.distinctUntilChanged().collect { power ->
                if (power == PowerStatus.STANDBY) pictureFollowLock.withLock { mutablePictureFollow.update(PictureFollow::onStandby) }
            }
        }
        scope.launch {
            // Per-app profiles: "Quand Netflix est au premier plan, appliquer Cinéma" (while connected).
            atv.state.map { it.currentApp }.distinctUntilChanged().filterNotNull().collect { app ->
                val profiles = store.profiles.first()
                val sceneId = AppProfiles.sceneFor(app, profiles) ?: return@collect
                if (sceneId != activeSceneId.value) applyScene(sceneId, fromAppProfile = true)
            }
        }
        scope.launch {
            // What the remote shows of the TV's link (TvLinkRule.shown): the link as it is, with
            // "reconnecting" until give-up. UNREACHABLE and CONNECTING alternating in a reconnect keep the clock.
            // A resume (TvLinkRule.resumes) reads "Connecting..." on the same clock until the link is up.
            combine(links.map { it.tv }.distinctUntilChanged(), tvResuming) { raw, resuming -> raw to resuming }.collectLatest { (raw, resuming) ->
                when (raw) {
                    Link.ONLINE -> {
                        tvWasUp = true
                        tvDownSince = null
                        tvResuming.value = false
                    }
                    Link.ABSENT, Link.NEEDS_PAIRING, Link.UNAUTHORIZED -> {
                        tvWasUp = false
                        tvDownSince = null
                        tvResuming.value = false
                    }
                    Link.CONNECTING, Link.UNREACHABLE -> if ((tvWasUp || resuming) && tvDownSince == null) tvDownSince = SystemClock.elapsedRealtime()
                }
                while (true) {
                    val down = tvDownSince?.let { SystemClock.elapsedRealtime() - it }
                    val shown = TvLinkRule.shown(raw, down, resuming)
                    links.update { if (it.tvShown == shown) it else it.copy(tvShown = shown) }
                    delay(TvLinkRule.nextChangeInMs(down) ?: break)
                }
            }
        }
        scope.launch {
            // Confirm in-flight TV power transitions once either remote v2 or online IP control reports them.
            combine(
                atv.state.map { it.powered },
                tv.map { it.power },
                links.map { it.rest == Link.ONLINE },
            ) { remotePowered, restPower, restOnline ->
                tvPoweredFrom(remotePowered, restOnline, restPower)
            }.distinctUntilChanged().collect { reported ->
                tvPowerGuard.update { TvPowerGuard.observed(it, reported, SystemClock.elapsedRealtime()) }
            }
        }
        // Links ride the LAN network, not the default (LanRoute, LanLink): a default flip to
        // cellular when Wi-Fi briefly loses validation used to drop every link and send the
        // reconnects over cellular, where a private address times out until Wi-Fi is back.
        LanRoute.start(context) { step ->
            step.drop?.let { dropLinks(it) }
            castWatcher.networkChanged(dropped = step.drop != null)
            if (step.wake) signalWake("network")
        }
    }

    /**
     * A socket opened on a LAN network the phone has left is dead, but its read only says so after
     * its timeout (20 s for the TV, 75 s for the bar). Drop both now; their loops reconnect on
     * the network the phone has, at once ([ReconnectPace]) or when [signalWake] ends their backoff.
     * Cast closes its own ([CastWatcher.networkChanged]). Only [LanRoute] calls this: a change of
     * default network never does.
     */
    private fun dropLinks(why: String) {
        Log.i(TAG, "links dropped: $why")
        AppLog.events.record(EventLog.Kind.CONNECTION, "links dropped: $why")
        atv.disconnect()
        theatre.disconnect()
        braviaTransport?.evictPool()
        restart.update { it + 1 }
    }

    // region lifecycle

    /** Starts (or keeps) the sessions. Pair every call with [release]. */
    fun retain() {
        retainSession()
    }

    /**
     * [retain], returning the session epoch ([Links.epoch]) whose links the caller may trust:
     * a link reported under an older epoch belongs to sessions that have stopped. A new
     * generation starts only once the old one has finished, so its `finally` blocks can never
     * clear what the new one set.
     */
    fun retainSession(): Int {
        LanRoute.clearRefused()
        val live = sessionsLive
        val current = synchronized(lock) {
            holders++
            lingerJob?.cancel()
            lingerJob = null
            if (sessionsJob?.isActive != true) {
                val previous = sessionsJob
                val next = ++epoch
                sessionsJob = scope.launch {
                    previous?.cancelAndJoin()
                    runSessions(next)
                }
            }
            epoch
        }
        // Back from the background or a sleep: a remote session that heard nothing from the TV
        // meanwhile is dead even if it reads ready. Reconnect now, before the first key.
        val stale = atv.dropIfStale()
        if (stale) Log.i(TAG, "tv remote: stale session dropped on return")
        val linkDown = links.value.tv != Link.ONLINE
        // A TV that was up when the app left, connected again: the remote's first frame back
        // already reads "Connecting" in the down dress, so there is one transition, up (TvLinkRule).
        if (TvLinkRule.resumes(tvUpWhenLeft, live, stale || (live && linkDown))) {
            tvUpWhenLeft = false
            tvDownSince = SystemClock.elapsedRealtime()
            // The stale session is gone: the raw link says so now, not when its loop next looks.
            // Shown first, then flagged: a link already back up clears the flag and wins.
            links.update { it.copy(tv = if (stale || linkDown) Link.CONNECTING else it.tv, tvShown = TvShown(Link.CONNECTING, resuming = true)) }
            tvResuming.value = true
        }
        signalWake("retain")
        castWatcher.networkChanged(dropped = false)
        return current
    }

    /** Whether the sessions are running now (held, or lingering after the last [release]). */
    val sessionsLive: Boolean
        get() = synchronized(lock) { sessionsJob?.isActive == true }

    fun release() {
        synchronized(lock) {
            holders = (holders - 1).coerceAtLeast(0)
            if (holders > 0) return
            tvUpWhenLeft = links.value.tv == Link.ONLINE
            lingerJob?.cancel()
            lingerJob = scope.launch {
                delay(PAUSE_DEBOUNCE_MS)
                stopIfIdle()
            }
        }
    }

    private fun stopIfIdle() {
        val stopped = synchronized(lock) {
            if (holders > 0) return
            val active = sessionsJob != null
            sessionsJob?.cancel()
            sessionsJob = null
            active
        }
        if (stopped) {
            logConnection(app.beansontoast.tutti.protocol.net.SessionLines.stopped(PAUSE_DEBOUNCE_MS))
            braviaTransport?.evictPool()
        }
    }

    private suspend fun runSessions(epoch: Int) {
        // Coming back after the sessions stopped is a fresh connect, not a reconnect: the remote
        // reads "Connecting…" until the link is up (Iris, 2026-11-07). Reset before the links move,
        // so the shown link is never judged against the old clock; a resume ([retainSession]) keeps
        // the clock it started. Sessions still lingering never come through here.
        tvWasUp = false
        if (!tvResuming.value) tvDownSince = null
        // Whatever the stopped sessions left is not news: every link is asked again under this epoch.
        links.update { it.restarted(epoch) }
        if (lan.missing()) {
            // No LAN permission, no sockets: the loops only confirm it at their own gates.
            lanMissing.value = true
        }
        psk = secure.tvPsk()
        pskSet.value = psk != null
        ipCookie = secure.tvIpCookie()
        if (ipCookie == null) ipCode.value = IpCodeStatus.NONE else if (ipCode.value == IpCodeStatus.NONE) ipCode.value = IpCodeStatus.SET
        // A learnt MAC is not a reason to drop and reopen every session.
        val hosts = store.devices.map { it.copy(tv = it.tv?.copy(mac = null)) }.distinctUntilChanged()
        combine(hosts, restart, LanRoute.blocked) { devices, _, blocked -> devices to blocked }.collectLatest { (devices, blocked) ->
            if (blocked) {
                atv.disconnect()
                theatre.disconnect()
                braviaTransport?.evictPool()
                return@collectLatest
            }
            coroutineScope {
                launch { barLoop(devices.bar) }
                launch { planeRestarts.run(app.beansontoast.tutti.protocol.net.PinPlane.REMOTE) { tvRemoteLoop(devices.tv) } }
                launch { planeRestarts.run(app.beansontoast.tutti.protocol.net.PinPlane.REST) { tvRestLoop(devices.tv) } }
            }
        }
    }

    private suspend fun backoff(millis: Long, sinceEpoch: Int): Boolean {
        if (wakeEpoch.value != sinceEpoch) return true
        return withTimeoutOrNull(millis) { wakeEpoch.first { it != sinceEpoch } } != null
    }

    /**
     * The local-network permission was granted (the request dialog was answered, or the quick
     * surfaces hand the app the grant): forget the missing state and rerun the sessions at once,
     * so the links come back without waiting out a backoff.
     */
    fun onLanPermissionGranted() {
        if (lan.missing()) return
        if (lanMissing.value) {
            lanMissing.value = false
            restart.update { it + 1 }
        }
    }

    private suspend fun barLoop(bar: BarDevice?) {
        if (bar == null) {
            links.update { it.copy(bar = Link.ABSENT) }
            return
        }
        var wait = MIN_BACKOFF_MS
        var failures = 0
        if (barSilentHost != null && barSilentHost != bar.host) {
            barSilentHost = null
            barSilentUntilMs = 0L
        }
        try {
            while (scope.isActive) {
                val retryBefore = barRetryEpoch.value
                val silentWait = if (barSilentHost == bar.host) barSilentUntilMs - SystemClock.elapsedRealtime() else 0L
                if (silentWait > 0L) {
                    links.update { it.copy(bar = Link.UNREACHABLE) }
                    withTimeoutOrNull(silentWait) { barRetryEpoch.first { it != retryBefore } }
                    continue
                }
                val attemptEpoch = wakeEpoch.value
                val attemptRetry = barRetryEpoch.value
                // No local-network permission, no socket: say it and keep ticking slowly, so a
                // grant comes back into the loop at once (onLanPermissionGranted wakes it).
                if (lan.missing()) lanMissing.value = true
                links.update { it.copy(bar = Link.CONNECTING) }
                linkTimings.started(app.beansontoast.tutti.protocol.diagnostic.TimedLink.BAR, SystemClock.elapsedRealtime())
                var silent = false
                val connected = try {
                    theatre.connect(bar.host, verifyFirst = true)
                    true
                } catch (e: CancellationException) {
                    throw e
                } catch (e: LocalNetworkPermissionMissing) {
                    lanMissing.value = true
                    linkNotes.update { it.copy(bar = failureDetail("soundbar: connect (TCP 33336)", outcome = "the local network permission is missing", error = e)) }
                    false
                } catch (e: app.beansontoast.tutti.protocol.theatre.BarSilentException) {
                    silent = true
                    if (barRetryEpoch.value == attemptRetry) {
                        barSilentHost = bar.host
                        barSilentUntilMs = SystemClock.elapsedRealtime() + SILENT_BAR_RETRY_MS
                    }
                    linkNotes.update {
                        it.copy(
                            bar = failureDetail(
                                "soundbar: handshake (TCP 33336)",
                                outcome = "port 33336 opened, then the bar sent nothing (check External control or unplug the bar for 10 s)",
                                error = e,
                            ),
                        )
                    }
                    false
                } catch (e: Exception) {
                    linkNotes.update { it.copy(bar = failureDetail("soundbar: connect (TCP 33336)", outcome = "unreachable", error = e, lanHost = bar.host)) }
                    false
                }
                if (connected) {
                    barSilentHost = null
                    barSilentUntilMs = 0L
                    linkTimings.ready(app.beansontoast.tutti.protocol.diagnostic.TimedLink.BAR, SystemClock.elapsedRealtime())
                    links.update { it.copy(bar = Link.ONLINE) }
                    linkNotes.update { it.copy(bar = null) }
                    barOffer.value = null
                    failures = 0
                    wait = MIN_BACKOFF_MS
                    lanMissing.value = false
                    coroutineScope {
                        val probe = launch { voiceZoom.value = theatre.probe(TheatreFeature.VOICE_ZOOM) }
                        val model = launch {
                            theatre.state.map { it.confirmed[TheatreFeature.MODEL.key] }.filterNotNull().collect { barModel = it }
                        }
                        val poll = launch {
                            // DRC and Auto Volume never notify; polling also proves the link is alive:
                            // a bar that died without closing the socket answers nothing (SilenceWatch).
                            var polls = 0
                            val watch = SilenceWatch()
                            while (isActive) {
                                delay(POLL_BAR_MS)
                                val before = theatre.heard
                                theatre.get(TheatreFeature.DRC)
                                theatre.get(TheatreFeature.AUTO_VOLUME)
                                theatre.get(TheatreFeature.POWER)
                                if (watch.afterPoll(before, theatre.heard)) {
                                    linkNotes.update { it.copy(bar = failureDetail("soundbar: poll", outcome = "two polls in a row went unanswered")) }
                                    theatre.disconnect()
                                    break
                                }
                                // Every third poll, ask again (paced) for what the bar has neither
                                // reported nor refused: a missed answer is not a missing feature.
                                if (++polls % REASK_EVERY_POLLS == 0) theatre.refreshMissing()
                            }
                        }
                        theatre.state.first { !it.connected }
                        probe.cancel()
                        model.cancel()
                        poll.cancel()
                    }
                    linkNotes.update { it.copy(bar = failureDetail("soundbar: session", outcome = "connected, then the bar closed the link or stopped answering")) }
                } else if (!silent) {
                    failures++
                }
                links.update { it.copy(bar = Link.UNREACHABLE) }
                if (silent) {
                    // The bar's IP is right and port 33336 opened, so Rediscovery cannot help and
                    // knocking on every foreground resume only adds churn: top of loop waits out
                    // [barSilentUntilMs] (surviving stopIfIdle/restart) unless retryBar() clears it.
                    wait = MIN_BACKOFF_MS
                    continue
                }
                val now = SystemClock.elapsedRealtime()
                if (Rediscovery.due(failures, barBrowsedAt, now)) {
                    barBrowsedAt = now
                    lookForBar(bar)
                }
                val woken = backoff(wait, attemptEpoch)
                wait = if (woken) MIN_BACKOFF_MS else (wait * 2).coerceAtMost(MAX_BACKOFF_MS)
            }
        } finally {
            theatre.disconnect()
            links.update { it.copy(bar = it.bar.stopped()) }
        }
    }

    private suspend fun tvRemoteLoop(device: TvDevice?) {
        if (device == null) {
            links.update { it.copy(tv = Link.ABSENT) }
            return
        }
        val storedPin = secure.tvRemotePin()
        if (storedPin == null) {
            links.update { it.copy(tv = Link.NEEDS_PAIRING) }
            linkNotes.update { it.copy(tv = failureDetail("tv remote: connect (TLS 6466)", outcome = "no pairing stored on this phone: pair the TV")) }
            return
        }
        // A normal reconnect must never mint an identity: the TV binds pairing to the client
        // certificate. If a key migration or damaged storage lost that identity, only the explicit
        // pairing flow may create its replacement; otherwise we would present an unpaired certificate
        // while still claiming that pairing is stored.
        val identity = try {
            identities.existing()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // The Keystore can fail (locked, wiped, a vendor bug): the remote is down, not the app.
            links.update { it.copy(tv = Link.UNREACHABLE) }
            linkNotes.update { it.copy(tv = failureDetail("tv remote: client identity (Keystore)", outcome = "could not load", error = e)) }
            return
        }
        if (identity == null) {
            links.update { it.copy(tv = Link.NEEDS_PAIRING) }
            linkNotes.update {
                it.copy(tv = failureDetail("tv remote: client identity (Keystore)", outcome = "pairing pin exists but client identity is missing: pair the TV"))
            }
            return
        }
        // No local-network permission, no TLS to the TV: say it and wait for the grant
        // ([onLanPermissionGranted] reruns the sessions), as the pairing checks above do.
        if (lan.missing()) {
            lanMissing.value = true
            links.update { it.copy(tv = Link.UNREACHABLE) }
            linkNotes.update { it.copy(tv = failureDetail("tv remote: connect (TLS 6466)", outcome = "the local network permission is missing")) }
            return
        }
        // The newest trusted certificate first; a TV that answers with the other trusted one is followed ([TrustedPins.follow]).
        var pin: app.beansontoast.tutti.protocol.net.CertificatePin = storedPin
        remoteHost = device.host
        atv.seedImeStyle(loadImeStyle(device.host))
        var wait = MIN_BACKOFF_MS
        var handshakeFailures = 0
        var unreachable = 0
        // How long the last session stayed up, for ReconnectPace; null after a failed attempt.
        var lasted: Long? = null
        try {
            while (scope.isActive) {
                val attemptEpoch = wakeEpoch.value
                var followed: app.beansontoast.tutti.protocol.net.CertificatePin? = null
                // Once the TV has refused our certificate twice, it keeps reading "pair again" between tries.
                if (!HandshakeRule.needsPairing(handshakeFailures)) links.update { it.copy(tv = TvLinkRule.whileTrying(unreachable)) }
                linkTimings.started(app.beansontoast.tutti.protocol.diagnostic.TimedLink.REMOTE, SystemClock.elapsedRealtime())
                val outcome = try {
                    atv.connect(device.host, identity, pin)
                    val settled = withTimeoutOrNull(READY_TIMEOUT_MS) {
                        combine(atv.state, atv.connected) { s, c -> s.ready || !c }.first { it }
                    }
                    if (settled != null && atv.state.value.ready) {
                        Link.ONLINE
                    } else {
                        // TLS 1.3: a refused client certificate arrives as an alert on the first read,
                        // after connect() returned. It counts towards "pair again" like a handshake one.
                        val readError = atv.failure
                        handshakeFailures = HandshakeRule.afterNotReady(handshakeFailures, readError)
                        readError?.let { tvLastConnect = ErrorClass.of(it) }
                        linkNotes.update {
                            it.copy(
                                tv = failureDetail(
                                    "tv remote: connect (TLS 6466)",
                                    outcome = "connected, not ready after $READY_TIMEOUT_MS ms; handshake failures in a row: $handshakeFailures",
                                    error = readError,
                                ),
                            )
                        }
                        if (HandshakeRule.needsPairing(handshakeFailures)) Link.NEEDS_PAIRING else Link.UNREACHABLE
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: LocalNetworkPermissionMissing) {
                    lanMissing.value = true
                    linkNotes.update { it.copy(tv = failureDetail("tv remote: connect (TLS 6466)", outcome = "the local network permission is missing", error = e)) }
                    Link.UNREACHABLE
                } catch (e: Exception) {
                    tvLastConnect = ErrorClass.of(e)
                    linkNotes.update { it.copy(tv = failureDetail("tv remote: connect (TLS 6466)", outcome = "handshake failures in a row: $handshakeFailures", error = e, lanHost = device.host)) }
                    if (e.hasCause<PinMismatchException>()) {
                        val seen = e.causeOf<PinMismatchException>()?.seen
                        followed = seen?.let { onPinMismatch(app.beansontoast.tutti.protocol.net.PinPlane.REMOTE, device.host, it) }
                        if (followed != null) Link.UNREACHABLE else Link.NEEDS_PAIRING
                    } else {
                        // Only the TV refusing our certificate counts towards "pair again"; a reset,
                        // timeout or closed port is the network, and clears the count.
                        handshakeFailures = HandshakeRule.next(handshakeFailures, e)
                        if (HandshakeRule.needsPairing(handshakeFailures)) Link.NEEDS_PAIRING else Link.UNREACHABLE
                    }
                }
                val other = followed
                if (other != null) {
                    // The TV answered with its other trusted certificate: use it first from now on, at once.
                    secure.setTvRemotePin(other)
                    pin = other
                    atv.disconnect()
                    continue
                }
                if (outcome == Link.NEEDS_PAIRING) {
                    atv.disconnect()
                    links.update { it.copy(tv = Link.NEEDS_PAIRING) }
                    if (!HandshakeRule.needsPairing(handshakeFailures)) return
                    // Refused certificates may be a TV still waking its TLS stack: keep trying, slowly.
                    backoff(HandshakeRule.RETRY_MS, attemptEpoch)
                    continue
                }
                if (outcome == Link.ONLINE) {
                    linkTimings.ready(app.beansontoast.tutti.protocol.diagnostic.TimedLink.REMOTE, SystemClock.elapsedRealtime())
                    // Which key a working session saw, so a later mismatch can tell a reissued certificate from a new key.
                    atv.peerCertificate?.let { secure.setLastRemoteKeyLabel(app.beansontoast.tutti.protocol.net.pinLabel(PublicKeyPin.of(it).sha256Hex)) }
                    handshakeFailures = 0
                    unreachable = 0
                    tvLastConnect = null
                    wait = MIN_BACKOFF_MS
                    lanMissing.value = false
                    links.update { it.copy(tv = Link.ONLINE) }
                    linkNotes.update { it.copy(tv = null) }
                    val upAt = SystemClock.elapsedRealtime()
                    atv.state.first { !it.ready }
                    lasted = SystemClock.elapsedRealtime() - upAt
                    linkNotes.update { it.copy(tv = failureDetail("tv remote: session", outcome = "connected, then the link dropped")) }
                } else {
                    lasted = null
                    unreachable++
                }
                atv.disconnect()
                links.update { it.copy(tv = Link.UNREACHABLE) }
                val now = SystemClock.elapsedRealtime()
                // A new address restarts every session (the stored host changed), this loop included.
                if (Rediscovery.due(unreachable, tvBrowsedAt, now)) {
                    tvBrowsedAt = now
                    lookForTv(device, identity, pin)
                }
                val pause = ReconnectPace.pause(lasted, wait)
                if (pause > 0) {
                    val woken = backoff(pause, attemptEpoch)
                    wait = if (woken) MIN_BACKOFF_MS else (wait * 2).coerceAtMost(MAX_BACKOFF_MS)
                }
            }
        } finally {
            atv.disconnect()
            links.update { it.copy(tv = it.tv.stopped()) }
        }
    }

    /**
     * The TV stopped answering at its stored address: browse `_androidtvremote2._tcp` once and move
     * to an address that presents the pinned Remote v2 certificate, or failing that the pinned REST
     * public key ([Rediscovery.tvConfirmed]). Nothing is sent but the TLS handshake and, for REST,
     * one unauthenticated getInterfaceInformation; a host that proves nothing is left alone.
     */
    private suspend fun lookForTv(device: TvDevice, identity: ClientIdentity, pin: app.beansontoast.tutti.protocol.net.CertificatePin) {
        val found = discovery.hosts(listOf(app.beansontoast.tutti.platform.discovery.TvDiscovery.SERVICE_TYPE), REDISCOVERY_WINDOW_MS)
        val others = listOfNotNull(store.devices.first().bar?.host)
        val candidates = Rediscovery.candidates(found, device.host, others)
        if (candidates.isEmpty()) return
        val restPin = secure.tvRestPin()
        for (host in candidates) {
            val remoteSeen = seenRemotePin(host, identity, pin)
            val restSeen = if (remoteSeen == null && restPin is PublicKeyPin) seenRestKey(host, restPin) else null
            if (!Rediscovery.tvConfirmed(remoteSeen, restSeen, pin, restPin)) continue
            Log.i(TAG, "tv found again at a new address by mDNS (${if (remoteSeen != null) "remote pin" else "rest key"})")
            tvMovedThisSession = true
            store.updateDevices { devices ->
                val current = devices.tv
                if (current == null || current.host != device.host) devices else devices.copy(tv = current.copy(host = host))
            }
            return
        }
    }

    /** The Remote v2 certificate [host] presents, if it is the pinned one (the connector refuses any other). */
    private suspend fun seenRemotePin(host: String, identity: ClientIdentity, pin: app.beansontoast.tutti.protocol.net.CertificatePin): app.beansontoast.tutti.protocol.net.CertificatePin? {
        val connection = try {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) { tls.connect(host, AtvRemote.PORT, identity, pin) } ?: return null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            return null
        }
        return try {
            app.beansontoast.tutti.protocol.net.CertificatePin.of(connection.peerCertificate)
        } finally {
            connection.close()
        }
    }

    /** The REST public key [host] presents over HTTPS when it is [pin]: one unauthenticated getInterfaceInformation. */
    private suspend fun seenRestKey(host: String, pin: PublicKeyPin): PublicKeyPin? {
        val transport = OkHttpBraviaTransport(host, pin, { }, lan::require)
        return try {
            withTimeoutOrNull(PROBE_TIMEOUT_MS) {
                transport.post(
                    BraviaService.SYSTEM.path,
                    app.beansontoast.tutti.protocol.bravia.JsonRpc.request("getInterfaceInformation", 1, emptyList(), "1.0"),
                    mapOf("Content-Type" to "application/json; charset=UTF-8"),
                )
                transport.observedPin
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }

    /**
     * The bar stopped answering at its stored address: browse what a bar may advertise, ask each
     * new private address its model on port 33336 (one read-only `get`), and offer the first that
     * answers as the same model. Never moves the bar: the user applies the offer
     * ([useBarAddressOffer]), since nothing on that port proves which bar it is.
     */
    private suspend fun lookForBar(bar: BarDevice) {
        val found = discovery.hosts(app.beansontoast.tutti.platform.discovery.TvDiscovery.BAR_SERVICE_TYPES, REDISCOVERY_WINDOW_MS / 2)
        val others = listOfNotNull(store.devices.first().tv?.host)
        for (host in Rediscovery.candidates(found, bar.host, others)) {
            val offer = Rediscovery.barOffer(host, BarProbe.model(tcp, host), barModel) ?: continue
            Log.i(TAG, "a soundbar answers at another address: offered, not applied")
            barOffer.value = offer
            return
        }
    }

    /** Applies the bar's [barAddressOffer]: the bar's stored address becomes the offered one, and its session restarts there. */
    fun useBarAddressOffer() {
        val offer = barOffer.value ?: return
        barOffer.value = null
        scope.launch {
            store.updateDevices { devices ->
                val current = devices.bar ?: return@updateDevices devices
                devices.copy(bar = current.copy(host = offer.host))
            }
        }
    }

    private suspend fun tvRestLoop(device: TvDevice?) {
        if (device == null) {
            bravia = null
            links.update { it.copy(rest = Link.ABSENT) }
            tv.value = TvState()
            return
        }
        if (psk == null && ipCookie == null) {
            // IP control needs the PSK or the code's cookie for everything past discovery, so
            // without one there is nothing to poll: retrying only repeated the same failure
            // (Erwann, 2026-10-24). TV settings explain how to set it up; setPsk and
            // submitTvCode restart this loop.
            bravia = null
            braviaTransport = null
            links.update { it.copy(rest = Link.ABSENT) }
            linkNotes.update { it.copy(rest = null) }
            return
        }
        // A new session (a new PSK or code restarts this loop) judges the key afresh.
        pskRefused = false
        tv.update { it.copy(pskRefused = false) }
        // No local-network permission, no REST: report that reason, not a generic transport error.
        // [onLanPermissionGranted] reruns the sessions once the permission is granted.
        if (lan.missing()) {
            lanMissing.value = true
            bravia = null
            braviaTransport = null
            links.update { it.copy(rest = Link.UNREACHABLE) }
            linkNotes.update { it.copy(rest = failureDetail("tv ip control", outcome = "the local network permission is missing")) }
            tv.update { it.copy(power = PowerStatus.UNKNOWN) }
            return
        }
        val transport = OkHttpBraviaTransport(device.host, secure.tvRestPin(), { secure.setTvRestPin(it) }, lan::require)
        // The cookie wins when both exist (BraviaClient sends one credential, never both).
        val client = BraviaClient(transport, cookie = { ipCookie?.value }, psk = { psk })
        braviaTransport = transport
        tvHostForIcons = device.host
        bravia = client
        try {
            restSession(client, device)
        } finally {
            transport.evictPool()
            // A stopped session has no TV to talk to and no power reading to stand on.
            if (bravia === client) {
                bravia = null
                braviaTransport = null
            }
            links.update { it.copy(rest = it.rest.stopped()) }
            tv.update { it.copy(power = PowerStatus.UNKNOWN) }
        }
    }

    private suspend fun restSession(client: BraviaClient, device: TvDevice) {
        var wait = MIN_BACKOFF_MS
        // Attempts in a row that found the TV out of reach (TvLinkRule.whileTrying).
        var unreachable = 0
        while (scope.isActive) {
            val attemptEpoch = wakeEpoch.value
            if (psk == null && !keepCookieFresh(client)) {
                // The TV refused the cookie, renewal included: only a new code helps, which restarts this loop.
                links.update { it.copy(rest = Link.UNAUTHORIZED) }
                tv.update { it.copy(power = PowerStatus.UNKNOWN) }
                linkNotes.update { it.copy(rest = failureDetail("tv ip control: code cookie", outcome = "expired or refused, and not renewed")) }
                backoff(MAX_BACKOFF_MS, attemptEpoch)
                continue
            }
            links.update { it.copy(rest = TvLinkRule.whileTrying(unreachable)) }
            linkTimings.started(app.beansontoast.tutti.protocol.diagnostic.TimedLink.REST, SystemClock.elapsedRealtime())
            when (val found = client.discover()) {
                is BraviaResult.Ok -> {
                    linkTimings.ready(app.beansontoast.tutti.protocol.diagnostic.TimedLink.REST, SystemClock.elapsedRealtime())
                    wait = MIN_BACKOFF_MS
                    unreachable = 0
                    lanMissing.value = false
                    links.update { it.copy(rest = Link.ONLINE) }
                    linkNotes.update { it.copy(rest = null) }
                    tv.update { it.copy(capabilities = found.value) }
                    // A reconnect may follow installs made meanwhile: ask for the app list again.
                    tvWasActive = false
                    learnMac(client, device.host)
                    // A missed poll is a blip until PollMisses says otherwise: only a transport miss
                    // is tolerated; a pin mismatch or a refused cookie ends the loop at once.
                    var misses = 0
                    while (scope.isActive) {
                        val started = SystemClock.elapsedRealtime()
                        val poll = refreshTv(client)
                        if (poll == Poll.STOP) break
                        misses = PollMisses.next(misses, answered = poll == Poll.ANSWERED)
                        if (PollMisses.unreachable(misses)) break
                        if (misses > 0) AppLog.events.record(EventLog.Kind.CONNECTION, "rest poll missed ($misses of ${PollMisses.TOLERATED} tolerated)")
                        if (psk == null && !keepCookieFresh(client)) break
                        awaitNextPoll(started)
                    }
                    links.update { it.copy(rest = Link.UNREACHABLE) }
                    tv.update { it.copy(power = PowerStatus.UNKNOWN) }
                    linkNotes.update { it.copy(rest = failureDetail("tv ip control: poll", outcome = "answered, then stopped answering getPowerStatus")) }
                }
                is BraviaResult.Failure -> {
                    if (found.error == BraviaError.PinMismatch) {
                        braviaTransport?.lastMismatch?.let { onPinMismatch(app.beansontoast.tutti.protocol.net.PinPlane.REST, device.host, it) }
                    }
                    val link = when (found.error) {
                        BraviaError.Unauthorized -> Link.UNAUTHORIZED
                        // Another certificate than the pinned one: the TV was reset, or someone is in between.
                        BraviaError.PinMismatch -> Link.NEEDS_PAIRING
                        else -> Link.UNREACHABLE
                    }
                    unreachable = if (link == Link.UNREACHABLE) unreachable + 1 else 0
                    // A permission revoked mid-session surfaces here as a transport error: own it.
                    if (link == Link.UNREACHABLE && lan.missing()) lanMissing.value = true
                    links.update { it.copy(rest = link) }
                    tv.update { it.copy(power = PowerStatus.UNKNOWN) }
                    linkNotes.update { it.copy(rest = failureDetail("tv ip control: discover (HTTPS/HTTP + PSK)", outcome = "$link: ${found.error}", lanHost = device.host)) }
                    // A wrong PSK will not fix itself: wait for a new one (restart) or a long while.
                    if (link == Link.UNAUTHORIZED || link == Link.NEEDS_PAIRING) wait = MAX_BACKOFF_MS
                }
            }
            val woken = backoff(wait, attemptEpoch)
            wait = if (woken) MIN_BACKOFF_MS else (wait * 2).coerceAtMost(MAX_BACKOFF_MS)
        }
    }

    /**
     * Before IP control is used with the code's cookie: renews it when due ([IpRegistration.needsRenewal])
     * or once the TV refused it ([IpCodeStatus.RENEW] pending a check). False only when the TV
     * refused the renewal too, so a new code is needed; a renewal that could not reach the TV keeps
     * the cookie for the next try. Renewal itself is unverified on a real TV ([IpRegistration]).
     */
    private suspend fun keepCookieFresh(client: BraviaClient, refused: Boolean = false): Boolean {
        val current = ipCookie ?: return true
        val now = System.currentTimeMillis()
        val awaiting = ipCode.value == IpCodeStatus.RENEW
        when (CookieRenewal.decide(current, awaitingCode = awaiting, refused = refused, nowMs = now, lastTriedAtMs = renewTriedAt)) {
            CookieRenewal.Step.Keep -> return true
            CookieRenewal.Step.NeedCode -> {
                if (!awaiting) ipCode.value = IpCodeStatus.RENEW
                return false
            }
            CookieRenewal.Step.Renew -> Unit
        }
        renewTriedAt = now
        return when (val renewed = client.renew(current, nowMs = now)) {
            is BraviaResult.Ok -> when (val outcome = renewed.value) {
                is Registration.Registered -> {
                    if (outcome.cookie != current) secure.setTvIpCookie(outcome.cookie)
                    ipCookie = outcome.cookie
                    ipCode.value = IpCodeStatus.SET
                    true
                }
                Registration.Refused, Registration.CodeShown -> {
                    ipCode.value = IpCodeStatus.RENEW
                    false
                }
            }
            is BraviaResult.Failure -> CookieRenewal.keepAfterUnreachable(current, refused, now)
        }
    }

    /** Keeps the TV's MAC for Wake-on-LAN: the interface that carries [host], else the system one. Never logged. */
    private suspend fun learnMac(client: BraviaClient, host: String) {
        val interfaces = client.networkSettings().getOrNull().orEmpty()
        val systemMac = if (interfaces.isEmpty()) client.systemInformation().getOrNull()?.mac else null
        val mac = WakeOnLan.macFor(host, interfaces.map { it.ipv4 to it.mac }, systemMac) ?: return
        if (store.devices.first().tv?.mac == mac) return
        store.updateDevices { devices ->
            val current = devices.tv
            if (current == null || current.host != host) devices else devices.copy(tv = current.copy(mac = mac))
        }
    }

    /** The TV was on at the last poll since REST (re)connected; read and written by the poll only. */
    @Volatile
    private var tvWasActive = false

    /**
     * Until the next poll: [TvPollRules.EVERY_MS] after [startedAt], sooner once Remote v2 reports
     * another foreground app ([TvPollRules.delayAfterChange]), or at once when nudged after a power command.
     */
    private suspend fun awaitNextPoll(startedAt: Long) {
        val remaining = startedAt + TvPollRules.EVERY_MS - SystemClock.elapsedRealtime()
        if (remaining <= 0) return
        val before = atv.state.value.currentApp
        val reason = withTimeoutOrNull(remaining) {
            merge(
                atv.state.map { it.currentApp }.drop(1).filter { it != before }.map { "app" },
                restPollNudge.map { "nudge" },
            ).first()
        }
        if (reason == "app") delay(TvPollRules.delayAfterChange(startedAt, SystemClock.elapsedRealtime()))
    }

    /** When the poll last read the input list (elapsedRealtime), for [TvPollRules.inputsDue]. */
    @Volatile
    private var inputsAskedAt: Long? = null

    /** When the poll last asked for the app list (elapsedRealtime), for [AppListRefresh]. */
    @Volatile
    private var appsAskedAt: Long? = null

    /**
     * The TV refuses the stored PSK on authenticated calls ([PskRules.refused]); reset when the
     * REST loop restarts. Read and written by the REST session only.
     */
    @Volatile
    private var pskRefused = false

    /** Folds an authenticated call's outcome into [pskRefused]. Never logs the key. */
    private fun judgePsk(result: BraviaResult<*>?) {
        val auth = when (result) {
            null -> PskRules.Auth.NOT_ASKED
            is BraviaResult.Ok -> PskRules.Auth.ACCEPTED
            is BraviaResult.Failure -> if (result.error == BraviaError.Unauthorized) PskRules.Auth.REFUSED else PskRules.Auth.OTHER
        }
        val refused = PskRules.refused(pskRefused, hasPsk = !psk.isNullOrEmpty(), hasCookie = ipCookie != null, auth = auth)
        if (refused == pskRefused) return
        pskRefused = refused
        // Beside the link, never instead of it: reads that need no key (picture, sound, inputs,
        // power) keep working, so the link stays online and only the key's own features step back.
        tv.update { it.copy(pskRefused = refused) }
    }

    /** How one poll went: answered, missed (no answer, worth another try), or a reason to stop. */
    private enum class Poll { ANSWERED, MISSED, STOP }

    /** [Poll.MISSED] when the TV did not answer; [Poll.STOP] on a pin mismatch or a refused cookie. */
    private suspend fun refreshTv(client: BraviaClient): Poll {
        val power = when (val result = client.powerStatus()) {
            is BraviaResult.Ok -> result.value
            is BraviaResult.Failure -> when {
                result.error is BraviaError.Transport -> return Poll.MISSED
                result.error == BraviaError.PinMismatch -> return Poll.STOP
                // A refused cookie: renew it once, or stop polling until a new code.
                result.error == BraviaError.Unauthorized && psk == null && ipCookie != null -> {
                    keepCookieFresh(client, refused = true)
                    return Poll.STOP
                }
                else -> PowerStatus.UNKNOWN
            }
        }
        val caps = client.capabilities
        val active = power == PowerStatus.ACTIVE
        // getPlayingContentInfo is a `private` method: without a PSK it can only be refused, so it is
        // not asked. It rides this poll (TvPollRules.EVERY_MS), never a loop of its own. A failed or empty
        // answer (what an app playing is expected to give) clears [TvState.playing], so the chip
        // falls back to the app name rather than keeping a stale channel.
        val playingResult = if (active && (!psk.isNullOrEmpty() || ipCookie != null)) client.playingContent() else null
        val playing = playingResult?.getOrNull()
        judgePsk(playingResult)
        val input = playing?.uri
        val pictureSetting = if (active && caps.supports(BraviaService.VIDEO, "getPictureQualitySettings")) {
            client.pictureSettings("pictureMode").getOrNull()?.firstOrNull { it.target == "pictureMode" }
        } else {
            null
        }
        val pictureMode = pictureSetting?.currentValue
        // Where the sound comes out decides what the volume drives, and his own remote can move it.
        val outputTurn = soundOutputTurn.get()
        val soundOutput = if (active) readSoundOutput(client) else null
        // A TV that doesn't name its output may still give it away: it refuses its speakers' level while the bar plays.
        val speakerAnswers = if (active && soundOutput == null) readSpeakerAnswers(client) else null
        val pictureModes = pictureSetting?.candidates?.filter { it.isAvailable }?.map { it.value }?.takeIf { it.isNotEmpty() }
        val current = tv.value
        val now = SystemClock.elapsedRealtime()
        // The input list rides this poll ([TvPollRules.inputsDue]): CEC names and what is plugged in
        // stay current. A failed or empty answer keeps the list we had.
        val askInputs = TvPollRules.inputsDue(active, current.inputs.isNotEmpty(), inputsAskedAt, now, inputChanged = input != null && input != current.input)
        val inputs = if (askInputs) {
            client.externalInputs().getOrNull()?.also { inputsAskedAt = now }?.takeIf { it.isNotEmpty() } ?: current.inputs
        } else {
            current.inputs
        }
        // The app list rides this poll too ([AppListRefresh]): until it is known, on every wake and
        // reconnect, and every AppListRefresh.EVERY_MS while on, so an app installed later shows up.
        val askApps = AppListRefresh.due(active, tvWasActive, current.apps.isNotEmpty(), appsAskedAt, now)
        tvWasActive = active
        val appsResult = if (askApps) client.applications().also { appsAskedAt = now } else null
        judgePsk(appsResult)
        val fetched = appsResult?.getOrNull()
        // A failed or empty answer keeps the list we had.
        val apps = fetched?.takeIf { it.isNotEmpty() } ?: current.apps
        tv.update { it.copy(power = power, input = input ?: it.input, playing = playing, pictureMode = pictureMode ?: it.pictureMode, pictureModes = pictureModes ?: it.pictureModes, inputs = inputs, apps = apps) }
        if (active && outputTurn == soundOutputTurn.get()) {
            tv.update { it.copy(speakerAnswers = speakerAnswers) }
            if (soundOutput != null) {
                learnRange(soundOutput)
                learnSoundOutput(soundOutput)
            }
        }
        if (apps != current.apps) {
            // New or changed apps go into the library, whose icon pass then fetches what is missing.
            scope.launch { rememberApps(apps) }
        } else if (active && apps.isNotEmpty()) {
            // Icons that failed are asked again on later polls, each on its own backoff ([IconBook]).
            scope.launch { fetchMissingIcons() }
        }
        return Poll.ANSWERED
    }

    // endregion

    // region state

    private fun build(s: Stored, l: Live, e: Extra, v: VolumeExtra): TuttiUiState {
        val snapshot = snapshotOf(l.tv, l.remote, l.bar, v.target, l.links.rest == Link.ONLINE)
        val active = e.activeSceneId
        val scenes = s.scenes.map { scene ->
            val run = e.progress[scene.id]
            val running = run?.fraction
            val failure = run?.failure
            if (scene.id != active) {
                SceneUi(scene, SceneStatus.IDLE, running, failure = failure)
            } else {
                when (val match = SceneEngine.match(scene, snapshot)) {
                    SceneMatch.Matches -> SceneUi(scene, SceneStatus.ACTIVE, running, failure = failure)
                    is SceneMatch.Modified -> SceneUi(scene, SceneStatus.MODIFIED, running, match.keys, failure)
                }
            }
        }
        val sceneCap = s.scenes.firstOrNull { it.id == active }?.settings?.get(SceneKey.VOLUME_CAP)?.let { (it as? SceneValue.Level)?.value }
        val wall = System.currentTimeMillis()
        val tonight = VolumeRules.tonightActive(s.prefs.tonightCap, wall)
        val cap = VolumeRules.cap(sceneCap, tonight, wall, MAX_VOLUME)
        val tvPowered = tvPoweredFrom(l.remote.powered, l.links.rest == Link.ONLINE, l.tv.power)
        // Live only: a bar that dropped has no power to report, whatever it said before.
        val barPowered = l.bar.liveOn(TheatreFeature.POWER)
        val powered = e.overrides.powered ?: when {
            tvPowered == true || barPowered == true -> true
            tvPowered == false || barPowered == false -> false
            else -> null
        }
        val barPlaysItself = barPowered == true && l.bar.connected && l.bar.value(TheatreFeature.INPUT) in SoundRoute.BAR_OWN_SOURCES
        val sound = SoundTruth.decide(soundSigns(l.tv, l.remote, l.links, s.prefs, tvPowered))
        val soundOnTv = SoundRoute.volumeOnTv(sound.output, s.devices.bar != null, s.devices.tv != null, tvPowered, barPlaysItself)
        val tvLevel = l.remote.volume?.takeIf { it.max > 0 }?.let { TvLevel((e.overrides.tvVolume ?: it.level).coerceIn(0, it.max), it.max, it.muted) }
        val volume = volumeShown(e.overrides.volume, l.bar.liveLevel(TheatreFeature.VOLUME), s.prefs.lastBarVolume, l.bar.connected)
        val guardState = VolumeGuardState(s.prefs.volumeGuard, guardLevel(s.prefs), v.guard.unlocked)
        return TuttiUiState(
            loaded = true,
            devices = s.devices,
            prefs = s.prefs,
            dock = s.dock,
            links = l.links,
            tv = l.tv,
            remote = l.remote,
            bar = l.bar,
            voiceZoomAvailable = l.voiceZoom,
            scenes = scenes,
            profiles = s.profiles,
            sound = sound,
            // With the TV off, only the bar can be playing.
            soundSure = tvPowered == false || (sound.sure && sound.other == null),
            soundOnTv = soundOnTv,
            tvLevel = tvLevel,
            volume = volume,
            volumeCap = cap,
            sceneVolumeCap = sceneCap,
            tonightCap = tonight,
            volumeGuardLine = VolumeRules.guardLine(guardState, volume, cap ?: MAX_VOLUME).takeIf { l.bar.connected },
            volumeLandmarks = VolumeRules.landmarks(s.prefs.volumePresets, guardState, tonight?.level),
            volumeAsk = v.guard.ask,
            volumeGuardNotice = v.guard.notice,
            sceneUndo = v.undo?.takeIf { !it.stale(SystemClock.elapsedRealtime(), active, powered) },
            powered = powered,
            waking = e.waking,
            pairing = e.pairing,
            cloud = e.cloud,
            launches = e.launches,
            lanPermissionMissing = e.lanMissing,
        )
    }

    private fun soundSigns(
        tv: TvState,
        remote: app.beansontoast.tutti.protocol.atv.RemoteState,
        links: Links,
        prefs: app.beansontoast.tutti.platform.data.AppPrefs,
        tvPowered: Boolean?,
    ) = SoundSigns(
        read = tv.soundOutput,
        readLive = links.rest == Link.ONLINE && tvPowered == true,
        hasRange = remote.volume?.let { it.max > 0 },
        speakerAnswers = tv.speakerAnswers.takeIf { links.rest == Link.ONLINE && tvPowered == true },
        chosen = prefs.tvSoundOutput,
        ranges = tv.soundRanges,
    )

    /** Where the sound comes out, every source beside the verdict, for the event log and the diagnostic. */
    fun soundLine(): String = soundLine(state.value)

    private fun soundLine(s: TuttiUiState): String {
        val signs = soundSigns(s.tv, s.remote, s.links, s.prefs, tvPoweredFrom(s.remote.powered, s.links.rest == Link.ONLINE, s.tv.power))
        val bar = when {
            s.devices.bar == null -> "no bar"
            !s.bar.connected -> "bar not connected"
            else -> "bar ${if (s.bar.liveOn(TheatreFeature.POWER) == false) "off" else "on"}, input ${s.bar.value(TheatreFeature.INPUT) ?: "unknown"}, " +
                "return channel ${s.bar.value(TheatreFeature.HDMI_ARC) ?: "unknown"}"
        }
        return SoundTruth.line(signs, s.sound, s.soundOnTv, bar)
    }

    private fun snapshotOf(
        tv: TvState,
        remote: app.beansontoast.tutti.protocol.atv.RemoteState,
        bar: TheatreState,
        target: String?,
        restOnline: Boolean,
    ): DeviceSnapshot {
        val tvPowered = tvPoweredFrom(remote.powered, restOnline, tv.power)
        return DeviceSnapshot.from(
            theatre = bar.takeIf { it.connected },
            tvInput = tv.input,
            currentApp = remote.currentApp,
            pictureMode = tv.pictureMode,
            tvPowered = tvPowered,
            // Only once the TV reported it (TV settings read it): there is no documented getter.
            tvAudioOutput = tv.settings.sound.firstOrNull { it.target == app.beansontoast.tutti.protocol.bravia.TvSetting.OUTPUT_TERMINAL }?.currentValue,
            target = target,
        )
    }

    private fun snapshot(): DeviceSnapshot = snapshotOf(tv.value, atv.state.value, theatre.state.value, remoteTarget.value, links.value.rest == Link.ONLINE)

    // endregion

    // region remote

    fun key(keyCode: Int) {
        // Bounded (KeyBacklog): a socket slow to drain drops keys rather than piling them up to
        // arrive after the finger has lifted.
        if (!keyBacklog.tryAcquire()) return
        if (keyCode in CAST_NUDGE_KEYS) castWatcher.refreshSoon(followUp = true)
        scope.launch {
            try {
                keyOrder.withLock { sendTvKey(keyCode, long = false) }
            } finally {
                keyBacklog.done()
            }
        }
    }

    /** Awaited single TV key for background automations ([app.beansontoast.tutti.auto.AutoPlayback]). */
    internal suspend fun sendKeyAwait(keyCode: Int): Boolean {
        if (keyCode in CAST_NUDGE_KEYS) castWatcher.refreshSoon(followUp = true)
        return keyOrder.withLock { sendTvKey(keyCode, long = false) }
    }

    private val keyBacklog = KeyBacklog()

    /** Keys go out one at a time, in the order they were pressed. */
    private val keyOrder = Mutex()

    /**
     * Implicit wake ([TvLinkRule.wakesTv]): wakes the TV through [power]'s own path (remote power
     * key, REST, Wake-on-LAN), then sends [keyCode] once the TV says it is on and its remote link
     * is ready, within [WAKE_KEY_MS]. This is a wake action the press asked for, the way a physical
     * remote's Home wakes the screen, not a key held through a blip: those are gone (Erwann,
     * 2026-11-07). A newer wake press wins. A wake that fails says so itself
     * ([TuttiEvent.WakeFailed]); a TV that answered but never came on drops the key, said.
     */
    fun wakeThenKey(keyCode: Int) {
        val mine = wakeKey.incrementAndGet()
        power(PowerTarget.TV, on = true)
        scope.launch {
            val on = withTimeoutOrNull(WAKE_KEY_MS) {
                // On by the remote link's word, else online REST's, and the remote link up to carry the key.
                combine(atv.state, tv, links) { remote, rest, link ->
                    remote.ready && tvPoweredFrom(remote.powered, link.rest == Link.ONLINE, rest.power) == true
                }.first { it }
            } != null
            if (mine != wakeKey.get()) return@launch
            if (!on) {
                // Something answered, so no WakeFailed will say it: say the key never went.
                if (atv.state.value.ready || (links.value.rest == Link.ONLINE && tv.value.power == PowerStatus.ACTIVE)) {
                    mutableEvents.tryEmit(TuttiEvent.KeyNotSent(KeyOutcome.EXPIRED))
                }
                return@launch
            }
            // The screen is still coming up: a Home sent in the same instant can be lost.
            delay(WAKE_KEY_SETTLE_MS)
            if (mine == wakeKey.get()) sendTvKey(keyCode, long = false)
        }
    }

    /** The apps seen before the one in front, newest first, for the Apps sheet's "Recent" row. */
    val recentApps: StateFlow<List<String>> = appHistory.map { it.others() }.distinctUntilChanged()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Long-press Back: back to the app before the one in front, through the optimistic launch
     * path ([launchApp], [LaunchQueue]), refused like any tap while the link is down. False when there is none yet.
     */
    fun launchPreviousApp(): Boolean {
        val target = appHistory.value.back() ?: return false
        // Back means a screen already showing, as for the key: it never wakes the TV.
        launchApp(target, wake = false)
        return true
    }

    /** Long-press Select is reserved for the TV: a held key, for [KeyHold.MIN_HOLD_MS] (TalkBack, pins). */
    fun longPress(keyCode: Int) {
        scope.launch { sendTvKey(keyCode, long = true) }
    }

    /**
     * A key held by a finger (OK or an arrow held on the pad): down on the TV now (START_LONG), up
     * on [releaseKey] (END_LONG), never before [minHoldMs] ([KeyHold.MIN_HOLD_MS] for OK, so the
     * TV sees a long press; 0 for an arrow, which must stop when the finger does). The hold lasts
     * while [renewHold] keeps coming: it comes up by itself [leaseMs] after the last renewal (a
     * release lost on the phone), never while the finger is still there and renewing.
     * Hold and release run in the order they were made, so a quick hold-and-lift never lifts first.
     * One key is held at a time: a new hold lifts the old one first.
     * A hold the link can't carry is dropped and said, as a long press is ([TvLinkRule.whileDown]).
     */
    fun holdKey(keyCode: Int, minHoldMs: Long = KeyHold.MIN_HOLD_MS, leaseMs: Long = KeyHold.MAX_HOLD_MS) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { holdOrder.withLock { holdNow(keyCode, minHoldMs, leaseMs) } }
    }

    /** The finger that holds the key is still there: re-arm its lease. Nothing goes to the TV. */
    fun renewHold() {
        holding?.lease?.renew(SystemClock.uptimeMillis())
    }

    /** The finger left: the held key comes up. Nothing when nothing is held. */
    fun releaseKey() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { holdOrder.withLock { releaseNow() } }
    }

    private val holdOrder = Mutex()

    @Volatile
    private var holding: HeldTvKey? = null
    private var holdCap: Job? = null

    private class HeldTvKey(val keyCode: Int, val since: Long, val minHoldMs: Long, val lease: HoldLease)

    private suspend fun holdNow(keyCode: Int, minHoldMs: Long, leaseMs: Long) {
        handOn(keyCode)
        releaseNow()
        if (atv.state.value.ready && atv.holdKey(keyCode)) {
            val now = SystemClock.uptimeMillis()
            val held = HeldTvKey(keyCode, now, minHoldMs, HoldLease(leaseMs, now))
            holding = held
            AppLog.events.record(EventLog.Kind.KEY, "hold $keyCode")
            holdCap = scope.launch {
                // Sleeps until the lease runs out; each renewal pushes it further.
                while (true) {
                    val wait = held.lease.remaining(SystemClock.uptimeMillis())
                    if (wait <= 0L) break
                    delay(wait)
                }
                // Not cancelled by the release it makes: it is the cap job itself.
                holdOrder.withLock {
                    if (holding === held) {
                        holdCap = null
                        releaseNow()
                    }
                }
            }
            return
        }
        val current = links.value
        AppLog.events.record(EventLog.Kind.KEY, "hold $keyCode not sent: remote ${current.tv}")
        mutableEvents.tryEmit(TuttiEvent.KeyNotSent(TvLinkRule.whileDown(current.tv, current.tvShown)))
    }

    private suspend fun releaseNow() {
        val held = holding ?: return
        holding = null
        holdCap?.cancel()
        holdCap = null
        delay(KeyHold.releaseDelay(held.since, SystemClock.uptimeMillis(), held.minHoldMs))
        val sent = atv.releaseKey(held.keyCode)
        AppLog.events.record(EventLog.Kind.KEY, "release ${held.keyCode} after ${SystemClock.uptimeMillis() - held.since} ms, sent $sent")
    }

    /** Bumped by every [wakeThenKey], so only the newest key waiting on a wake is sent. */
    private val wakeKey = java.util.concurrent.atomic.AtomicInteger()

    /**
     * Sends a TV key now or not at all (Erwann, 2026-11-07: « soit c'est connecté et ça marche,
     * soit c'est pas connecté et ça fait rien »). With the remote link down the key is dropped,
     * never held for the link to come back, and [TvLinkRule.whileDown] says why
     * ([TuttiEvent.KeyNotSent]).
     */
    /** A key that moves what the TV shows: a resume in progress leaves the TV to him. Volume moves nothing. */
    private fun handOn(keyCode: Int) {
        if (keyCode != V2Key.VOLUME_UP && keyCode != V2Key.VOLUME_DOWN && keyCode != V2Key.VOLUME_MUTE) handsOn.update { it + 1 }
    }

    private suspend fun sendTvKey(keyCode: Int, long: Boolean): Boolean {
        handOn(keyCode)
        if (atv.state.value.ready && (if (long) atv.longPress(keyCode) else atv.sendKey(keyCode))) return true
        val current = links.value
        mutableEvents.tryEmit(TuttiEvent.KeyNotSent(TvLinkRule.whileDown(current.tv, current.tvShown)))
        return false
    }

    /** Replaces the TV field's text (each keystroke, live). */
    /** Returns what the TV can't take: characters with no key, when the TV's box only takes key presses. */
    fun text(text: String): List<Char> = atv.type(text)

    /** Leaving the keyboard: text still held by the debounce goes to the TV now. */
    fun flushText() = atv.flushTyping()

    /** Clears a stale remembered TV text field when the user navigates away on the remote. */
    fun dismissTextField() = atv.dismissField()

    // region voice

    private val mic = VoiceCapture(context)
    private var micJob: Job? = null

    /** Hold-to-talk to the TV's assistant. The mic is open only while [VoiceState.capturing]. */
    val voice: StateFlow<VoiceState> get() = atv.voice
    val voiceEvents: SharedFlow<VoiceEvent> get() = atv.voiceEvents

    fun micGranted(): Boolean = mic.granted()

    /** Press: the mic opens at once, before the TV answers, so the first words are kept. */
    fun startVoice() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { voiceOrder.withLock { startVoiceNow() } }
    }

    /** Press, release and cancel run in the order they were made: a quick tap never finishes before it started. */
    private val voiceOrder = Mutex()

    private suspend fun startVoiceNow() {
        run {
            atv.startVoice()
            if (!atv.voice.value.capturing) return
            micJob?.cancel()
            micJob = scope.launch {
                try {
                    mic.stream().collect { atv.voiceAudio(it) }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    atv.cancelVoice()
                    mutableEvents.tryEmit(TuttiEvent.MicUnavailable(failureDetail("voice: stream the phone's mic", error = e)))
                }
            }
        }
    }

    /** Release over the button: what was said goes to the TV. */
    fun finishVoice() {
        scope.launch(start = CoroutineStart.UNDISPATCHED) { voiceOrder.withLock { atv.finishVoice() } }
    }

    /** Slide off, background, or leaving the screen. */
    fun cancelVoice() {
        micJob?.cancel()
        scope.launch(start = CoroutineStart.UNDISPATCHED) { voiceOrder.withLock { atv.cancelVoice() } }
    }

    fun clearVoiceFailure() = atv.clearVoiceFailure()

    // endregion

    /**
     * Opens an app, optimistically (Erwann, 2026-10-25: "faut un click optimiste"). The remote
     * shows the app at once ([TuttiUiState.launches]); the launch goes out now when a route can, or
     * is refused with the words a key gets ([TvLinkRule.whileDown]), never held for the link
     * (Erwann, 2026-11-07). A repeat tap of the app in flight sends
     * nothing; a different app replaces it. Runs in the controller's scope, so leaving the sheet
     * never cancels a launch half way. With [wake], a tap while the TV sleeps turns it on first
     * and opens the app once it is ([TvLinkRule.launchWakes], [wakeForLaunch]); only a hand on a
     * tile, a dock slot or a shortcut asks for that, never anything running on its own.
     */
    fun launchApp(packageName: String, wake: Boolean = true): Long? = launchApp(packageName, destination = null, wake = wake)

    /**
     * [launchApp] to a place inside the app ([app.beansontoast.tutti.protocol.apps.AppDestinations]): the
     * destination link goes first, the app's ordinary routes after it, and the link again once
     * the app is up if it took a fallback to open it. A null [destination] is the app's home.
     */
    fun launchApp(packageName: String, destination: String?, wake: Boolean = true): Long? {
        pendingResumes.remove(packageName)
        if (destination == null) pendingDestinations.remove(packageName) else pendingDestinations[packageName] = destination
        val (id, effects) = tapLaunch(packageName, await = false, wake = wake)
        handleLaunch(effects)
        return id
    }

    /** [launchApp], awaiting the outcome: true once the launch went out (confirmed, or sent unobserved). */
    private suspend fun requestLaunch(packageName: String, destination: String? = null): Boolean {
        pendingResumes.remove(packageName)
        if (destination == null) pendingDestinations.remove(packageName) else pendingDestinations[packageName] = destination
        val (id, effects) = tapLaunch(packageName, await = true, wake = true)
        handleLaunch(effects)
        return id?.let { launchWaiters[it]?.await() } ?: false
    }

    /**
     * One tap through [LaunchQueue.tap], synchronous so the book has changed before the caller
     * looks. Returns the launch the tap started or joined (null when refused), and the effects.
     */
    private fun tapLaunch(packageName: String, await: Boolean, wake: Boolean): Pair<Long?, List<LaunchEffect>> {
        val link = launchReadiness(packageName, wake)
        var id: Long? = null
        val effects = launchStep { book ->
            LaunchQueue.tap(book, packageName, link, SystemClock.elapsedRealtime()).also { step ->
                id = step.book.inFlightFor(packageName)
                // Inside the step, so a launch that settles right after can't finish before its waiter exists.
                if (await) id?.let { launchWaiters.getOrPut(it) { CompletableDeferred() } }
            }
        }
        return id to effects
    }

    /**
     * The destination of the latest tap per app, read when its launch is sent. Kept beside
     * [LaunchQueue] rather than in it: the queue decides when a launch goes, not where it lands,
     * and a newer tap of the same app replaces both.
     */
    private val pendingDestinations = java.util.concurrent.ConcurrentHashMap<String, String>()

    /** Callers awaiting a launch's end ([requestLaunch]), by launch id. */
    private val launchWaiters = java.util.concurrent.ConcurrentHashMap<Long, CompletableDeferred<Boolean>>()

    /** The job sending each launch, by id, so a newer tap can stop the one it replaced. */
    private val launchJobs = java.util.concurrent.ConcurrentHashMap<Long, Job>()

    /** The one wake a launch waits on ([LaunchEffect.Wake]); a newer app tapped meanwhile waits on the same one. */
    @Volatile private var launchWake: Job? = null

    /** Applies one [LaunchQueue] step atomically and returns what the caller must do. */
    private fun launchStep(transition: (LaunchBook) -> LaunchStep): List<LaunchEffect> {
        var effects: List<LaunchEffect> = emptyList()
        launches.update { book ->
            val step = transition(book)
            effects = step.effects
            step.book
        }
        return effects
    }

    private fun handleLaunch(effects: List<LaunchEffect>) {
        for (effect in effects) {
            when (effect) {
                is LaunchEffect.Send -> launchJobs[effect.id] = scope.launch {
                    val resume = pendingResumes.remove(effect.packageName)
                    val result = if (resume != null) returnTo(effect.packageName, resume) else launchWithResult(effect.packageName)
                    // A resume's failure carries its own trace, which names nothing that was on.
                    val detail = if (resume != null) lastLaunchTrace.orEmpty() else Redact.text(result.trace())
                    launchJobs.remove(effect.id)
                    handleLaunch(launchStep { LaunchQueue.settled(it, effect.id, result.verdict, SystemClock.elapsedRealtime(), detail) })
                }
                is LaunchEffect.Wake -> {
                    mutableEvents.tryEmit(TuttiEvent.AppLaunchWaking(appLabel(effect.packageName)))
                    if (effect.start) {
                        launchWake?.cancel()
                        launchWake = scope.launch { wakeForLaunch(effect.until) }
                    }
                }
                is LaunchEffect.Superseded -> launchJobs.remove(effect.id)?.cancel()
                is LaunchEffect.Done -> {
                    launchWaiters.remove(effect.id)?.complete(effect.ok)
                    if (effect.ok) scheduleLaunchTick()
                }
                is LaunchEffect.Failed -> mutableEvents.tryEmit(
                    TuttiEvent.AppNotOpened(appLabel(effect.failure.packageName), effect.failure.detail, effect.failure.asleep),
                )
                is LaunchEffect.Refused -> {
                    val current = links.value
                    mutableEvents.tryEmit(TuttiEvent.KeyNotSent(TvLinkRule.whileDown(current.tv, current.tvShown)))
                }
                is LaunchEffect.Repeat -> Unit
            }
        }
    }

    /**
     * Turns the TV on for a launch tapped while it slept, then lets the launch go once the TV says
     * it is on and a route can carry it. The TV alone, as the short press on Power: the bar follows
     * it over HDMI-CEC by its own link setting ([shortPress]). A wake that fails is dropped, never
     * sent into the void; when the wake already said why ([TuttiEvent.WakeFailed], with its Remote
     * start help), the launch's own failure stays on its tile rather than a second message.
     */
    private suspend fun wakeForLaunch(until: Long) {
        val wake = startPower(PowerTarget.TV, on = true)
        val window = (until - SystemClock.elapsedRealtime()).coerceAtLeast(0)
        val on = withTimeoutOrNull(window) {
            combine(atv.state, tv, links) { remote, rest, link ->
                val powered = tvPoweredFrom(remote.powered, link.rest == Link.ONLINE, rest.power) == true
                powered && (remote.ready || (bravia != null && link.rest == Link.ONLINE && !pskRefused))
            }.first { it }
        } != null
        if (on) {
            // The screen is still coming up: a launch sent in the same instant can lose to the TV's home.
            delay(WAKE_KEY_SETTLE_MS)
            handleLaunch(launchStep(LaunchQueue::awake))
            return
        }
        val said = wake?.let { withTimeoutOrNull(POWER_KNOWN_MS) { it.await() } } != null
        val effects = launchStep(LaunchQueue::notWoken)
        handleLaunch(if (said) effects.filterNot { it is LaunchEffect.Failed } else effects)
    }

    /** Lets an unconfirmed launch's app leave the screen once its grace is over. */
    private fun scheduleLaunchTick() {
        scope.launch {
            delay(LaunchQueue.SENT_GRACE_MS)
            launchStep { LaunchQueue.tick(it, SystemClock.elapsedRealtime()) }
        }
    }

    /** Forgets the last failed launch once its tile has shown it. */
    fun clearLaunchFailure() = launches.update(LaunchQueue::clearFailure)

    /**
     * Whether a launch can go now: the remote link ready, or IP control up with a uri the TV
     * listed. Else it is refused ([TvLinkRule.whileDown]), never held for the link (Erwann, 2026-11-07).
     * With [wake], a TV asleep or mid-wake is awaited first ([TvLinkRule.launchWakes], [TvPowerGuard]):
     * one known in standby even while its links answer, since an app sent to it opens on a dark
     * screen or not at all, and one already turning on must wait for wake instead of firing early.
     */
    private fun launchReadiness(packageName: String, wake: Boolean): LaunchLink {
        val shown = links.value
        val powered = tvPoweredNow()
        val turningOn = waking.value || TvPowerGuard.isTurningOn(tvPowerGuard.value, SystemClock.elapsedRealtime())
        if (wake && turningOn && powered != true) return LaunchLink.ASLEEP
        val wakes = wake && TvLinkRule.launchWakes(state.value.devices.tv != null, powered, shown.tv, shown.tvShown)
        if (wakes && powered == false) return LaunchLink.ASLEEP
        if (atv.state.value.ready) return LaunchLink.READY
        // IP control can launch without the remote link, with a uri the TV listed (now or before).
        val listed = tv.value.apps.any { AppLibrary.lists(it.uri, packageName) } ||
            state.value.apps.any { it.packageName == packageName && it.tvUri != null }
        // setActiveApp needs the key: a refused one leaves launches to the remote link.
        if (bravia != null && links.value.rest == Link.ONLINE && !pskRefused && listed) return LaunchLink.READY
        return if (wakes) LaunchLink.ASLEEP else LaunchLink.DOWN
    }

    private suspend fun restUriFor(packageName: String): String? =
        tv.value.apps.firstOrNull { AppLibrary.lists(it.uri, packageName) }?.uri
            ?: store.apps.first().firstOrNull { it.packageName == packageName }?.tvUri

    /** An app's name for the words on screen: what the TV listed, else the catalogue's, else the package. */
    private fun appLabel(packageName: String): String =
        state.value.apps.firstOrNull { it.packageName == packageName }?.name
            ?: app.beansontoast.tutti.protocol.atv.AppCatalog.byPackage(packageName)?.name
            ?: packageName

    /** The last launch's redacted trace, for the developer diagnostic. */
    @Volatile var lastLaunchTrace: String? = null
        private set(value) {
            field = value
            if (value != null) AppLog.events.record(EventLog.Kind.LAUNCH, value)
        }

    /** The last typing frames on the TV's remote link (counters and lengths, never the text). */
    val imeWireLines: List<String> get() = atv.imeWire.lines()

    /** A scene's launch: straight to the routes, since the scene has woken the TV and shows its own progress. */
    private suspend fun launchDirect(packageName: String): Boolean = launchWithResult(packageName).ok

    /**
     * Through IP control when it answers and the TV ever listed the app, then each app link the
     * catalogue knows, watching the remote link's foreground app between them ([AppLauncher]).
     */
    private suspend fun launchWithResult(packageName: String): LaunchResult {
        val destination = pendingDestinations.remove(packageName)
        val result = launchRoutes(packageName) { online, uri -> LaunchPlan.toDestination(packageName, destination, online, uri) }
        lastLaunchTrace = Redact.text(result.trace())
        return result
    }

    /**
     * [plan]'s routes, given whether IP control is up and the uri the TV listed. [fresh] believes
     * only what the TV said on this connection: right after a wake, the app in front before the
     * switch-off is still remembered, and would confirm a launch that never landed.
     */
    private suspend fun launchRoutes(
        packageName: String,
        fresh: Boolean = false,
        plan: (restOnline: Boolean, restUri: String?) -> app.beansontoast.tutti.protocol.apps.DestinationPlan,
    ): LaunchResult {
        // IP control set up but not up this instant (a session just started or resumed, a poll
        // missed, the loop in backoff) used to read "offline" and lose the one route that opens any
        // installed app (Erwann's Nuvio trace, 2026-11-09). Hold briefly for it, kicking the loop
        // out of its backoff, and say in the trace that we did.
        val restWait = if (LaunchPlan.waitsForRest(ipControlNow())) awaitRest() else null
        val ip = ipControlNow()
        val client = bravia.takeIf { ip == IpControl.ONLINE }
        val restOnline = client != null
        val restUri = if (!restOnline) null else restUriFor(packageName)
        val restSkipped = LaunchPlan.restSkip(if (ip == IpControl.ONLINE && client == null) IpControl.CONNECTING else ip, restUri)
        val launcher = AppLauncher(
            send = { route ->
                when (route) {
                    is LaunchRoute.Rest -> client?.setActiveApp(route.uri) is BraviaResult.Ok
                    is LaunchRoute.AppLink -> atv.launch(route.link)
                }
            },
            foreground = atv.state.map { if (fresh) frontNow() else it.currentApp },
            // app_info arrives over the remote link only; without it nothing can be confirmed.
            canObserve = { atv.state.value.ready && (!fresh || atv.state.value.appHeard) },
        )
        return launcher.launch(packageName, plan(restOnline, restUri), restSkipped).copy(restWait = restWait)
    }

    /** Where IP control stands for a launch ([LaunchPlan.restSkip]); a verdict outranks the raw link. */
    private fun ipControlNow(): IpControl {
        val rest = links.value.rest
        return when {
            rest == Link.ABSENT -> IpControl.NOT_SET_UP
            pskRefused || rest == Link.UNAUTHORIZED -> IpControl.KEY_REFUSED
            rest == Link.NEEDS_PAIRING -> IpControl.CERTIFICATE_CHANGED
            lanMissing.value -> IpControl.NO_LAN_PERMISSION
            rest == Link.ONLINE && bravia != null -> IpControl.ONLINE
            rest == Link.UNREACHABLE -> IpControl.NOT_ANSWERING
            else -> IpControl.CONNECTING
        }
    }

    /**
     * Holds a launch up to [LaunchPlan.REST_WAIT_MS] for a set-up IP control to come up, waking
     * its loop out of backoff now and again meanwhile (as [wakeAndPower] does). Stops early on
     * any verdict that waiting won't change.
     */
    private suspend fun awaitRest(): RestWait {
        val started = SystemClock.elapsedRealtime()
        val cameUp = coroutineScope {
            val kick = launch {
                while (isActive) {
                    signalWake("kick: waiting for ip control")
                    delay(REST_KICK_MS)
                }
            }
            val settled = withTimeoutOrNull(LaunchPlan.REST_WAIT_MS) {
                links.map { ipControlNow() }.first { !LaunchPlan.waitsForRest(it) }
            }
            kick.cancel()
            settled == IpControl.ONLINE
        }
        return RestWait(SystemClock.elapsedRealtime() - started, cameUp)
    }

    /**
     * Developer probe (Technical details): one app link through the remote link, then what the TV
     * reported in front ([app.beansontoast.tutti.protocol.apps.LinkProbe]). The link is never logged and
     * never joins [lastLaunchTrace]; the caller holds the result for the screen only.
     */
    suspend fun probeLink(link: String): app.beansontoast.tutti.protocol.apps.LinkProbeResult =
        app.beansontoast.tutti.protocol.apps.LinkProbe.probe(
            link = link.trim(),
            send = { atv.launch(it) },
            foreground = atv.state.map { it.currentApp },
            canObserve = { atv.state.value.ready },
        ).also { AppLog.events.record(EventLog.Kind.LINK, "probe (${linkScheme(link)}): ${it.outcome}, ${it.before} -> ${it.after}") }

    /** Opens a per-app command ([app.beansontoast.tutti.protocol.apps.AppShortcut]) as an app link; never logged. */
    fun openAppLink(link: String) {
        scope.launch {
            val sent = atv.launch(link)
            AppLog.events.record(EventLog.Kind.LINK, "sent (${linkScheme(link)}): $sent")
        }
    }

    /** What the event log says of an app link: its scheme only, since the rest can carry anything. */
    private fun linkScheme(link: String): String =
        link.trim().substringBefore(':', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 16 && it.all(Char::isLetterOrDigit) } ?: "?"

    /**
     * Every value the event log scrubs by name, read on each line: hosts, the TV's MAC, the PSK,
     * the IP-control cookie, the names given to the TV, the bar and the phone.
     */
    private fun knownSecrets(): List<String> {
        val devices = state.value.devices
        return listOfNotNull(
            devices.tv?.host, devices.tv?.mac, devices.tv?.name, devices.bar?.host, devices.bar?.name, psk, ipCookie?.value,
        ) + AppLog.phoneNames(context)
    }

    /** Keeps what the TV listed, then fetches the icons not cached yet. */
    private suspend fun rememberApps(fresh: List<TvApp>) {
        store.updateApps { AppLibrary.remember(it, fresh) }
        fetchMissingIcons()
    }

    /**
     * Fetches every listed icon not cached yet and due by [IconBook], one at a time, through
     * the transport current at each fetch (a reconnect mid-loop must not fail the rest). One
     * pass at a time; every outcome is kept for the diagnostic report.
     */
    private suspend fun fetchMissingIcons() {
        if (!iconPass.tryLock()) return
        try {
            val dir = iconDir.apply { mkdirs() }
            for (app in store.apps.first()) {
                val transport = braviaTransport ?: return
                val host = tvHostForIcons ?: return
                val name = iconFileName(app.packageName) ?: continue
                val now = System.currentTimeMillis()
                if (icons.value.containsKey(name)) {
                    if (iconBook.value.entries[app.packageName]?.last?.outcome != IconOutcome.CACHED) {
                        iconBook.update { it.record(app.packageName, app.iconUrl, "cache", IconAttempt(IconOutcome.CACHED), now) }
                    }
                    continue
                }
                if (!iconBook.value.due(app.packageName, app.iconUrl, now)) continue
                val attempt = when (val plan = AppIcons.plan(app.iconUrl, host)) {
                    is AppIcons.Plan.Skip -> plan.outcome.let { IconAttempt(it) } to plan.shape
                    is AppIcons.Plan.Fetch -> when (val got = transport.fetchIcon(plan.url, psk, cookie = ipCookie?.value)) {
                        is OkHttpBraviaTransport.IconFetch.Failed -> got.attempt to plan.shape
                        is OkHttpBraviaTransport.IconFetch.Image -> {
                            // A full disk or a vanished cache dir is a missing icon, never a crash.
                            val path = withContextIO {
                                runCatching {
                                    val part = File(dir, "$name.part")
                                    part.writeBytes(got.bytes)
                                    val target = File(dir, name)
                                    if (part.renameTo(target)) target.path else null
                                }.getOrNull()
                            }
                            if (path != null) icons.update { it + (name to path) }
                            (if (path != null) IconAttempt(IconOutcome.CACHED) else IconAttempt(IconOutcome.NETWORK, "cache write")) to plan.shape
                        }
                    }
                }
                iconBook.update { it.record(app.packageName, app.iconUrl, attempt.second, attempt.first, System.currentTimeMillis()) }
            }
        } finally {
            iconPass.unlock()
        }
    }

    /** Per-app icon outcomes this session, for the diagnostic report: package names and URL shapes, never a host. */
    fun iconReport(shown: (String) -> String? = { null }): List<String> = iconBook.value.report(shown).map { Redact.text(it) }

    private suspend fun <T> withContextIO(block: () -> T): T = kotlinx.coroutines.withContext(Dispatchers.IO) { block() }

    /**
     * Closes every app on the TV through IP control (`appControl.terminateApps`, PSK set): Sony
     * offers no way to close one app by name. The now-showing card's long press asks first.
     */
    fun closeTvApps() {
        val client = bravia
        if (client == null || links.value.rest != Link.ONLINE) {
            mutableEvents.tryEmit(TuttiEvent.ActionFailed("terminateApps: IP control not online"))
            return
        }
        scope.launch {
            val result = client.terminateApps()
            if (result !is BraviaResult.Ok) mutableEvents.tryEmit(TuttiEvent.ActionFailed(Redact.text("terminateApps: $result")))
        }
    }

    /**
     * The TV's own apps screen, over the remote link. KEYCODE_ALL_APPS alone did nothing on the
     * XR80 (dev.71), and neither did the intent links after it (2026-10-26), so [AppsScreenOpener]
     * tries first, with IP control on, the TV's own IRCC key for it when its list names one
     * ([AppsScreen.irccRoute]), then the Remote v2 routes. It watches the foreground app; [TuttiEvent.AppsScreen] says
     * what it saw. With the link down it is dropped like any key ([TvLinkRule.whileDown]) and says so.
     */
    /** The apps-screen IRCC key a REST client's list gave, when TV settings had not loaded it ([openAllApps]). */
    @Volatile private var appsScreenIrcc: Pair<BraviaClient, AppsScreenRoute.Ircc?>? = null

    fun openAllApps() {
        scope.launch {
            if (!atv.state.value.ready) {
                val current = links.value
                mutableEvents.tryEmit(TuttiEvent.KeyNotSent(TvLinkRule.whileDown(current.tv, current.tvShown)))
                return@launch
            }
            val client = bravia
            val restOnline = client != null && links.value.rest == Link.ONLINE
            val ircc = if (client != null && restOnline && client.capabilities.supports(BraviaService.SYSTEM, "getRemoteControllerInfo")) {
                // The TV's own key list, as TV settings read it; when not loaded yet, asked once per
                // REST client and remembered, so a second press doesn't pay the round trip again.
                val known = tv.value.settings.ircc
                if (known.isNotEmpty()) {
                    AppsScreen.irccRoute(known)
                } else {
                    appsScreenIrcc?.takeIf { it.first === client }?.second
                        ?: client.remoteControllerInfo().getOrNull()?.let { codes ->
                            AppsScreen.irccRoute(codes).also { appsScreenIrcc = client to it }
                        }
                }
            } else {
                null
            }
            val opener = AppsScreenOpener(
                send = { route ->
                    when (route) {
                        is AppsScreenRoute.Link -> atv.launch(route.link)
                        is AppsScreenRoute.Key -> atv.sendKey(route.keyCode)
                        is AppsScreenRoute.Ircc -> client?.sendIrcc(route.code) is BraviaResult.Ok
                    }
                },
                foreground = atv.state.map { it.currentApp },
                current = { atv.state.value.currentApp },
            )
            val result = opener.open(AppsScreen.routes(ircc))
            lastLaunchTrace = Redact.text(result.trace())
            mutableEvents.tryEmit(TuttiEvent.AppsScreen(result.verdict))
        }
    }

    /**
     * Wakes the TV when it isn't known to be on (the scene's own wake, bar included), then switches
     * to [uri]. True once the TV took the input.
     */
    suspend fun showOnTv(uri: String): Boolean {
        val powered = tvPoweredNow()
        if (powered != true) actuator.perform(SceneStep.WakeUp)
        val ok = actuator.perform(SceneStep.TvInput(uri))
        if (ok) tv.update { it.copy(input = uri) } else actionFailed("show computer on the tv: $uri", outcomeOf(null))
        return ok
    }

    fun switchInput(uri: String) {
        handsOn.update { it + 1 }
        scope.launch {
            tv.update { it.copy(input = uri) }
            bravia?.setPlayContent(uri).let { if (it !is BraviaResult.Ok) actionFailed("switch input to $uri", outcomeOf(it)) }
        }
    }

    /**
     * The short press on Power: the TV alone, or the bar when there is no TV ([shortPress]). In
     * reach, the command goes at once, optimistic for a few seconds, then the TV's own reports
     * win. Turning on a TV out of reach (in standby) wakes it instead: the sessions retry now
     * rather than at the end of their backoff, the TV gets a Wake-on-LAN packet when its MAC is
     * known, [TuttiUiState.waking] shows, and the command follows once it answers, or
     * [TuttiEvent.WakeFailed] if it never does.
     */
    fun power() {
        val s = state.value
        val tvPowered = tvPoweredNow()
        val barPowered = s.bar.isOn(TheatreFeature.POWER).takeIf { s.links.bar == Link.ONLINE }
        val (target, on) = shortPress(s.devices.tv != null, tvPowered, barPowered)
        power(target, on)
    }

    /**
     * Power for one device or both (the long press on Power, and the card's "Turn on the TV"),
     * through the same wake machinery as [power()]: [powerPlan] decides, per device, whether the
     * command goes now, waits on a wake, or has nothing to do. A wake tries only the devices the
     * target names, so [TuttiEvent.WakeFailed] blames only a device that was asked to wake.
     */
    fun power(target: PowerTarget, on: Boolean) {
        startPower(target, on)
    }

    /** The TV's power as the remote shows it: the remote link's word, else online IP control's; null when neither knows. */
    private fun tvPoweredNow(): Boolean? {
        val s = state.value
        return tvPoweredFrom(s.remote.powered, s.links.rest == Link.ONLINE, s.tv.power)
    }

    /** [power], returning the wake when one started or is already in flight: it ends with the failure it reported, or null. */
    private fun startPower(target: PowerTarget, on: Boolean): Deferred<WakeAttempt.Cause?>? {
        if (waking.value) {
            if (on) return activeWake
            wakeJob?.cancel()
            wakeJob = null
            activeWake = null
            waking.value = false
        }
        val current = state.value
        val tvDevice = current.devices.tv
        val plan = powerPlan(
            target = target,
            on = on,
            tvConfigured = tvDevice != null,
            tvReachable = tvDevice != null && tvReachable(),
            barConfigured = current.devices.bar != null,
            barReachable = current.devices.bar != null && theatre.state.value.connected,
        )
        plan.overridePowered?.let { powered -> setOverride { it.copy(powered = powered) } }
        if (plan.sendTv) scope.launch { sendTvPower(on) }
        if (plan.sendBar) scope.launch { theatre.setToggle(TheatreFeature.POWER, on) }
        if (!plan.waking) return null
        waking.value = true
        // A plain launch, so a crash still reaches the scope's handler; the deferred only carries the outcome.
        val outcome = CompletableDeferred<WakeAttempt.Cause?>()
        activeWake = outcome
        val job = scope.launch {
            retain()
            try {
                outcome.complete(wakeAndPower(tvDevice?.takeIf { plan.wakeTv }, plan.wakeBar))
            } finally {
                release()
                if (activeWake === outcome) {
                    activeWake = null
                    waking.value = false
                }
                outcome.complete(null)
            }
        }
        wakeJob = job
        return outcome
    }

    /**
     * Switches [target] off and awaits delivery on each configured, reachable device (up to
     * [timeoutMs]), for background callers ([app.beansontoast.tutti.sleep.SleepTimerService], quick controls)
     * that must not release their session hold before the command leaves the socket.
     */
    internal suspend fun powerOffAndAwait(target: PowerTarget, timeoutMs: Long = 5_000L): Boolean {
        if (waking.value) {
            wakeJob?.cancel()
            wakeJob = null
            activeWake = null
            waking.value = false
        }
        val current = state.value
        val plan = powerPlan(
            target = target,
            on = false,
            tvConfigured = current.devices.tv != null,
            tvReachable = current.devices.tv != null && tvReachable(),
            barConfigured = current.devices.bar != null,
            barReachable = current.devices.bar != null && theatre.state.value.connected,
        )
        plan.overridePowered?.let { powered -> setOverride { it.copy(powered = powered) } }
        if (!plan.sendTv && !plan.sendBar) return false
        return withTimeoutOrNull(timeoutMs) {
            coroutineScope {
                val tvResult = if (plan.sendTv) async { sendTvPower(false) } else null
                val barResult = if (plan.sendBar) async {
                    theatre.setToggle(TheatreFeature.POWER, false)
                    true
                } else null
                val tvOk = tvResult?.await() ?: true
                val barOk = barResult?.await() ?: true
                tvOk && barOk
            }
        } ?: false
    }

    private fun tvReachable(): Boolean = atv.state.value.ready || (bravia != null && links.value.rest == Link.ONLINE && !pskRefused)

    private suspend fun wakeAndPower(tvDevice: TvDevice?, bar: Boolean): WakeAttempt.Cause? {
        val mac = tvDevice?.mac
        val sent = AtomicInteger(0)
        // An explicit Power on is a manual ask: let a silent bar try once immediately (not on every 1.5 s kick).
        if (bar) retryBar()
        val (tvReach, barReach) = coroutineScope {
            val kick = launch {
                // The sessions may sit in backoff for up to MAX_BACKOFF_MS: retry now, and again while waiting.
                while (isActive) {
                    signalWake("kick: waiting for a power wake")
                    delay(WAKE_RETRY_MS)
                }
            }
            val packets = if (tvDevice != null && mac != null) {
                launch {
                    repeat(WOL_SENDS) { i ->
                        if (i > 0) delay(WOL_RESEND_MS)
                        if (wakeOnLan.send(tvDevice.host, mac)) sent.incrementAndGet()
                    }
                }
            } else {
                null
            }
            val tvJob = async {
                if (tvDevice == null) return@async WakeAttempt.Reach.NOT_CONFIGURED
                val asked = SystemClock.elapsedRealtime()
                val reached = withTimeoutOrNull(WAKE_TIMEOUT_MS) {
                    combine(atv.state, links) { _, _ -> tvReachable() }.first { it }
                } != null
                if (reached) {
                    logConnection("wake: tv answered after ${SystemClock.elapsedRealtime() - asked} ms, says ${atv.state.value.powered?.let { if (it) "on" else "off" } ?: "nothing yet"}")
                    setOverride { it.copy(powered = true) }
                    if (!tvPowerAfterWake(packetsSent = packets != null)) actionFailed("power: switch the tv on after waking it", "tv answered, power-on not confirmed")
                }
                if (reached) WakeAttempt.Reach.ANSWERED else WakeAttempt.Reach.SILENT
            }
            val barJob = async {
                if (!bar) return@async WakeAttempt.Reach.NOT_CONFIGURED
                // The bar often wakes with the TV over HDMI-CEC; it gets the command either way.
                val reached = withTimeoutOrNull(WAKE_TIMEOUT_MS) { theatre.state.first { it.connected } } != null
                if (reached) {
                    setOverride { it.copy(powered = true) }
                    theatre.setToggle(TheatreFeature.POWER, true)
                }
                if (reached) WakeAttempt.Reach.ANSWERED else WakeAttempt.Reach.SILENT
            }
            val result = tvJob.await() to barJob.await()
            kick.cancel()
            packets?.cancel()
            result
        }
        val attempt = WakeAttempt(
            tv = tvReach,
            bar = barReach,
            macKnown = mac != null,
            packetsSent = sent.get(),
            timeoutMs = WAKE_TIMEOUT_MS,
            tvLastConnect = tvLastConnect,
        )
        val cause = attempt.cause ?: return null
        mutableEvents.tryEmit(TuttiEvent.WakeFailed(cause, failureDetail("power: wake the devices", outcome = attempt.outcome())))
        return cause
    }

    /**
     * The TV just came back: it states its power right after the handshake, so wait for that
     * rather than send a blind Power key. If it never says and a magic packet went out, the
     * packet already switched it on, and a blind toggle would switch it off again: arm
     * [TvPowerGuard] so an app tap right after still waits for the wake instead of toggling off.
     */
    private suspend fun tvPowerAfterWake(packetsSent: Boolean): Boolean {
        val known = withTimeoutOrNull(POWER_KNOWN_MS) {
            combine(atv.state, links) { remote, link -> remote.powered != null || (link.rest == Link.ONLINE && !pskRefused) }.first { it }
        } != null
        if (!known && packetsSent) {
            tvPowerGuard.update { TvPowerGuard.arm(it, wantOn = true, nowMs = SystemClock.elapsedRealtime()) }
            return true
        }
        // The remote link can answer "off" while the packet is already lighting the screen, and its
        // Power key is a toggle that would put the TV back to sleep: give the TV a moment to say it
        // is on, or IP control a moment to come up, whose command only ever switches on.
        if (packetsSent && tvPoweredNow() != true) {
            withTimeoutOrNull(WAKE_LIT_MS) {
                combine(atv.state, links) { remote, link -> remote.powered == true || (link.rest == Link.ONLINE && !pskRefused) }.first { it }
            }
        }
        return sendTvPower(true)
    }

    /**
     * Serialised, idempotent TV power command guarded by [TvPowerGuard].
     * Prefers BRAVIA IP control's explicit `setPower(on)` when online and authorised (never a
     * blind toggle), falling back to Remote v2's `KEYCODE_POWER` only when needed.
     */
    private suspend fun sendTvPower(on: Boolean): Boolean = tvPowerLock.withLock {
        val now = SystemClock.elapsedRealtime()
        val reported = tvPoweredNow()
        val step = TvPowerGuard.request(tvPowerGuard.value, wantOn = on, reported = reported, nowMs = now)
        tvPowerGuard.value = step.state
        if (step.decision == TvPowerDecision.SUPPRESS) return@withLock true
        val sent = performTvPower(on)
        if (sent) {
            restPollNudge.tryEmit(Unit)
        } else {
            tvPowerGuard.update { TvPowerGuard.sendFailed(it, failedWantOn = on, attemptSinceMs = now) }
        }
        sent
    }

    private suspend fun performTvPower(on: Boolean): Boolean {
        val client = bravia
        if (client != null && links.value.rest == Link.ONLINE && !pskRefused) {
            val result = client.setPower(on)
            judgePsk(result)
            if (result is BraviaResult.Ok) return true
        }
        val remote = atv.state.value
        if (!remote.ready) return false
        if (remote.powered == on) return true
        return atv.sendKey(V2Key.POWER)
    }

    /** The last level the bar reported or was asked for, so the rail keeps it (see [volumeShown]). */
    @Volatile
    private var lastVolume: Int? = null

    /**
     * The volume the UI shows (Erwann, 2026-10-24: "je veux que le niveau de volume reste affiché"):
     * the fresh level ([current], an override or the bar's report) when there is one, else, while the
     * bar is connected, the last one, so the rail's level and number never drop to nothing when an
     * override expires before the bar has echoed the level. Unreachable: null.
     */
    private fun volumeShown(override: Int?, reported: Int?, stored: Int?, connected: Boolean): Int? {
        if (reported != null && reported != stored) persistVolume(reported)
        val current = override ?: reported
        if (current != null) lastVolume = current
        // Never reported this session: the level from the last one, even if the bar moved since.
        return current ?: (lastVolume ?: stored).takeIf { connected }
    }

    @Volatile
    private var persistVolumeJob: Job? = null

    /** Keeps the bar's reported level for the next session, at most once a second. */
    private fun persistVolume(level: Int) {
        persistVolumeJob?.cancel()
        persistVolumeJob = scope.launch {
            delay(PERSIST_VOLUME_MS)
            store.updatePrefs { it.copy(lastBarVolume = level) }
        }
    }

    private fun setOverride(transform: (Overrides) -> Overrides) {
        overrides.update(transform)
        overrideJob?.cancel()
        overrideJob = scope.launch {
            delay(OVERRIDE_MS)
            overrides.value = Overrides()
        }
    }

    /** Hardware keyboard while the remote is in front. Returns true when consumed. */
    fun hardwareKey(keyCode: Int, typing: Boolean): Boolean = when (val action = KeyMap.hardwareKeyboard(keyCode, typing)) {
        is HardwareKey.Send -> {
            if (action.keyCode == V2Key.VOLUME_UP || action.keyCode == V2Key.VOLUME_DOWN) {
                volumeStep(if (action.keyCode == V2Key.VOLUME_UP) 1 else -1)
            } else if (action.keyCode == V2Key.VOLUME_MUTE) {
                toggleMute()
            } else {
                key(action.keyCode)
            }
            true
        }
        HardwareKey.Text -> false
        HardwareKey.Ignore -> false
    }

    // endregion

    // region bar

    /** Absolute volume from the app: see [setVolume] with a source. */
    fun setVolume(level: Int) = setVolume(level, VolumeSource.APP)

    /** Absolute volume of whatever plays: the TV while the sound comes out of its speakers, else the bar ([setBarVolume]). */
    fun setVolume(level: Int, source: VolumeSource) {
        val s = state.value
        if (!s.soundOnTv) return setBarVolume(level, source)
        // No level reported, no scale to place this one on.
        val max = s.tvLevel?.max ?: return
        sendTvVolume(level.coerceIn(0, max), max)
    }

    private fun sendTvVolume(level: Int, max: Int) {
        if (level == 0 || level == max) mutableEvents.tryEmit(TuttiEvent.VolumeLimit())
        setOverride { it.copy(tvVolume = level) }
        tvVolumeTarget.trySend(level)
    }

    /**
     * Absolute soundbar volume, clamped to the ceiling (the active scene's cap and the cap for
     * tonight, the lower wins) and stopped at the high-volume guard ([VolumeRules.decide]): from the
     * app it asks ([TuttiUiState.volumeAsk]), elsewhere it says going above needs the app. Sent at
     * most every 60 ms, latest wins.
     */
    fun setBarVolume(level: Int, source: VolumeSource) {
        val s = state.value
        val ceiling = s.volumeCap ?: MAX_VOLUME
        // The newest level asked for, not the state's, which may lag a burst of presses by a frame.
        val current = overrides.value.volume ?: s.volume
        val line = guardLevel(s.prefs)
        val armed = VolumeGuardState(s.prefs.volumeGuard, line, guard.value.unlocked)
        when (val decision = VolumeRules.decide(current, level, ceiling, armed, source)) {
            is VolumeDecision.Send -> sendVolume(decision.level, ceiling, line)
            is VolumeDecision.Held -> {
                // The guard is a wall too: the bump, and the level stops exactly on it.
                mutableEvents.tryEmit(TuttiEvent.VolumeLimit())
                decision.send?.let { sendVolume(it, ceiling, line, bump = false) }
                if (decision.ask) {
                    guard.update { it.copy(ask = VolumeAsk(decision.threshold, decision.wanted)) }
                } else {
                    // The quick surfaces read the notice and say going above needs the app.
                    guard.update { it.copy(notice = true) }
                }
            }
        }
    }

    private fun sendVolume(clamped: Int, ceiling: Int, line: Int, bump: Boolean = true) {
        if (bump && (clamped == 0 || clamped == ceiling)) mutableEvents.tryEmit(TuttiEvent.VolumeLimit())
        // Below the line again: the guard re-arms at once, before a lagging state could let a step through.
        if (clamped < line) guard.update { if (it.unlocked || it.notice) it.copy(unlocked = false, notice = false) else it }
        setOverride { it.copy(volume = clamped) }
        volumeTarget.trySend(clamped)
    }

    /** "Go above": the guard opens until the level is below its line again, and the asked level goes. */
    fun confirmLoud() {
        val ask = guard.value.ask ?: return
        guard.update { it.copy(unlocked = true, ask = null, notice = false) }
        setBarVolume(ask.wanted, VolumeSource.APP)
    }

    /** "Stay": the level stays on the line. */
    fun stayBelowGuard() {
        guard.update { it.copy(ask = null) }
    }

    fun volumeStep(delta: Int) = volumeStep(delta, VolumeSource.APP)

    fun volumeStep(delta: Int, source: VolumeSource) {
        if (state.value.soundOnTv) {
            stepTv(delta)
            return
        }
        if (!theatre.state.value.connected) {
            stepViaTvCec(delta)
            return
        }
        // The bar hasn't reported its level this session: ask for it, and step from the level
        // shown meanwhile (possibly last session's) or fall back to TV CEC rather than doing nothing.
        if (theatre.state.value.level(TheatreFeature.VOLUME) == null) scope.launch { theatre.get(TheatreFeature.VOLUME) }
        val current = overrides.value.volume ?: state.value.volume
        if (current == null) {
            stepViaTvCec(delta)
            return
        }
        setBarVolume(current + delta, source)
    }

    /**
     * Steps the TV's own speakers, by its volume keys: they follow the TV's output, so they are
     * right even if it was moved back to the bar a moment ago. For that same reason the bar's cap
     * still holds ([stepViaTvCec]) until the TV itself shows the sound is its own.
     */
    private fun stepTv(delta: Int) {
        val s = state.value
        val level = s.tvLevel
        if (delta == 0 || refusedTvVolume()) return
        if (!s.soundOnTvCertain) return stepViaTvCec(delta)
        if (level != null) {
            val from = overrides.value.tvVolume ?: level.level
            val next = SoundRoute.tvStep(from, delta, level.max)
            if (next == null || next == 0 || next == level.max) mutableEvents.tryEmit(TuttiEvent.VolumeLimit())
            if (next == null) return
            setOverride { it.copy(tvVolume = next) }
        }
        val count = kotlin.math.abs(delta).coerceAtMost(MAX_TV_VOLUME_STEPS)
        scope.launch {
            if (atv.state.value.ready) {
                repeat(count) { atv.sendKey(if (delta > 0) V2Key.VOLUME_UP else V2Key.VOLUME_DOWN) }
            } else {
                val result = bravia?.stepSpeakerVolume(if (delta > 0) count else -count)
                if (result !is BraviaResult.Ok) actionFailed("tv volume: step", outcomeOf(result), keyRefused = result?.refusedKey() == true)
            }
        }
    }

    /** No way to the TV for its volume: said as for any of its keys, and true. */
    private fun refusedTvVolume(): Boolean {
        val current = links.value
        if (atv.state.value.ready || (bravia != null && current.rest == Link.ONLINE)) return false
        mutableEvents.tryEmit(TuttiEvent.KeyNotSent(TvLinkRule.whileDown(current.tv, current.tvShown)))
        return true
    }

    private fun stepViaTvCec(delta: Int) {
        if (!atv.state.value.ready || delta == 0) return
        if (!VolumeRules.cecStepAllowed(delta, state.value.volumeCap)) {
            mutableEvents.tryEmit(TuttiEvent.VolumeLimit(cecCapBlocked = true))
            return
        }
        val code = if (delta > 0) V2Key.VOLUME_UP else V2Key.VOLUME_DOWN
        val count = kotlin.math.abs(delta).coerceAtMost(MAX_TV_VOLUME_STEPS)
        scope.launch { repeat(count) { atv.sendKey(code) } }
    }

    /** The high-volume guard's settings (Settings › Remote & dock). */
    /**
     * Where the guard's line is now: the day's level, or two thirds of it while a night window is
     * open on this phone (sound that follows the hour; [app.beansontoast.tutti.protocol.auto.NightHours.guardLine]).
     */
    private fun guardLevel(prefs: AppPrefs): Int = VolumeRules.threshold(
        if (prefs.nightSession != null) app.beansontoast.tutti.protocol.auto.NightHours.guardLine(prefs.volumeGuardLevel) else prefs.volumeGuardLevel,
    )

    fun setVolumeGuard(enabled: Boolean, level: Int) {
        scope.launch { store.updatePrefs { it.copy(volumeGuard = enabled, volumeGuardLevel = VolumeRules.threshold(level)) } }
    }

    /**
     * A cap for tonight at [level] until [until] (wall clock): enforced like a scene's cap, the lower
     * wins. A louder bar comes down to it at once.
     */
    fun setTonightCap(level: Int, until: Long) {
        val cap = app.beansontoast.tutti.platform.data.TonightCap(level.coerceIn(0, MAX_VOLUME), until)
        scope.launch { store.updatePrefs { it.copy(tonightCap = cap) } }
        val current = overrides.value.volume ?: state.value.volume
        if (current != null && current > cap.level && theatre.state.value.connected) {
            setOverride { it.copy(volume = cap.level) }
            volumeTarget.trySend(cap.level)
        }
    }

    fun clearTonightCap() {
        scope.launch { store.updatePrefs { it.copy(tonightCap = null) } }
    }

    /** A saved level in the volume sheet: [level] in [slot], or null to empty it. */
    fun saveVolumePreset(slot: Int, level: Int?) {
        scope.launch { store.updatePrefs { it.copy(volumePresets = VolumeRules.withPreset(it.volumePresets, slot, level)) } }
    }

    fun toggleMute() {
        val s = state.value
        if (s.soundOnTv) {
            if (refusedTvVolume()) return
            scope.launch {
                if (atv.state.value.ready) {
                    atv.sendKey(V2Key.VOLUME_MUTE)
                } else {
                    val result = bravia?.setMute(!s.muted)
                    if (result !is BraviaResult.Ok) actionFailed("tv volume: mute", outcomeOf(result), keyRefused = result?.refusedKey() == true)
                }
            }
            return
        }
        if (theatre.state.value.connected) {
            scope.launch { theatre.setToggle(TheatreFeature.MUTE, !state.value.muted) }
        } else if (atv.state.value.ready) {
            scope.launch { atv.sendKey(V2Key.VOLUME_MUTE) }
        }
    }

    /**
     * Flips a bar toggle ([TheatreState.toggleTarget]): unreported but connected turns it on; an
     * unreachable bar sends nothing and returns false, so the caller bumps as the Sound tile does.
     */
    fun toggleBar(feature: TheatreFeature): Boolean {
        val on = theatre.state.value.toggleTarget(feature) ?: return false
        scope.launch { theatre.setToggle(feature, on) }
        return true
    }

    fun setBarToggle(feature: TheatreFeature, on: Boolean) {
        scope.launch { theatre.setToggle(feature, on) }
    }

    fun setBarLevel(feature: TheatreFeature, level: Int) {
        scope.launch { theatre.setLevel(feature, level) }
    }

    fun setBarChoice(feature: TheatreFeature, value: String) {
        if (feature.kind !is FeatureKind.Choice) return
        scope.launch { theatre.set(feature, value) }
    }

    /** Bluetooth pairing mode on the bar (observed sequence, unverified on the Bar 9). */
    fun startBarPairing() {
        scope.launch { theatre.startBluetoothPairing() }
    }

    /** His own name for bar input [value] (null: back to the bar's), shown only in tutti. */
    fun renameBarInput(value: String, name: String?) {
        scope.launch { store.updatePrefs { it.copy(barInputNames = if (name == null) it.barInputNames - value else it.barInputNames + (value to name)) } }
    }

    /** Takes bar input [value] out of the Son sheet's row, or puts it back. */
    fun setBarInputHidden(value: String, hidden: Boolean) {
        scope.launch { store.updatePrefs { it.copy(hiddenBarInputs = if (hidden) it.hiddenBarInputs + value else it.hiddenBarInputs - value) } }
    }

    /**
     * True when the one-time hint for gesture [id] may show now, and records it as shown: once
     * ever, never two the same day (discoverability rule 3, [app.beansontoast.tutti.ui.common.GestureHints]).
     */
    fun takeHint(id: String): Boolean {
        val today = java.time.LocalDate.now().toEpochDay()
        if (!app.beansontoast.tutti.ui.common.GestureHints.mayShow(state.value.prefs.hints, id, today)) return false
        scope.launch { store.updatePrefs { it.copy(hints = app.beansontoast.tutti.ui.common.GestureHints.shown(it.hints, id, today)) } }
        return true
    }

    private val keyboardAsk = MutableStateFlow(false)

    /** A launcher shortcut asked for the keyboard view; the remote opens it and calls [keyboardAnswered]. */
    val keyboardAsked: StateFlow<Boolean> = keyboardAsk

    fun askKeyboard() {
        keyboardAsk.value = true
    }

    fun keyboardAnswered() {
        keyboardAsk.value = false
    }

    /** The last exchanges on the bar's TCP 33336, scrubbed, for the diagnostic report. */
    val barWire: List<String> get() = theatre.wire.lines()

    fun refreshBar() {
        retryBar()
        scope.launch { theatre.refreshAll() }
    }

    /** Retries a silent soundbar TCP 33336 link immediately instead of waiting out [SILENT_BAR_RETRY_MS]. */
    fun retryBar() {
        barSilentHost = null
        barSilentUntilMs = 0L
        barRetryEpoch.update { it + 1 }
    }

    /**
     * Technical details opened: the bar's detail readouts on 33336 (paced, queued behind any
     * refresh), one read-only `http_get` on 54545, and the TV's supported functions over REST
     * when IP control is up. Each runs once per opening; nothing here is polled.
     */
    fun loadTechnical() {
        loadPinMismatches()
        scope.launch { theatre.refreshDetails() }
        val bar = state.value.devices.bar
        if (bar != null) {
            scope.launch {
                technical.update { it.copy(barHttpFetch = Fetch.LOADING) }
                var fetch = Fetch.DONE
                val readouts = try {
                    BarHttpClient(OkHttpBarHttpTransport(bar.host, lan::require)).readouts().also {
                        if (it == null) fetch = Fetch.UNSUPPORTED
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: BarHttpUnavailable) {
                    fetch = Fetch.UNSUPPORTED
                    null
                } catch (e: Exception) {
                    fetch = Fetch.FAILED
                    null
                }
                technical.update {
                    if (readouts != null) {
                        it.copy(barHttp = readouts, barHttpFetch = Fetch.DONE)
                    } else {
                        it.copy(barHttp = null, barHttpFetch = fetch)
                    }
                }
            }
        }
        val client = bravia
        if (client != null && links.value.rest == Link.ONLINE) {
            scope.launch {
                technical.update { it.copy(tvFunctionsFetch = Fetch.LOADING) }
                val result = client.supportedFunctions()
                technical.update {
                    when {
                        result is BraviaResult.Ok -> it.copy(tvFunctions = result.value, tvFunctionsFetch = Fetch.DONE)
                        result is BraviaResult.Failure &&
                            (result.error is BraviaError.Unsupported || (result.error as? BraviaError.Rpc)?.isUnsupported == true) ->
                            it.copy(tvFunctionsFetch = Fetch.UNSUPPORTED)
                        else -> it.copy(tvFunctionsFetch = Fetch.FAILED)
                    }
                }
            }
        }
    }

    // endregion

    // region scenes

    fun applyScene(sceneId: String, fromAppProfile: Boolean = false) {
        val raw = state.value.scenes.firstOrNull { it.scene.id == sceneId }?.scene ?: return
        val scene = if (fromAppProfile) AppProfiles.forAutoApply(raw) else raw
        val before = snapshot()
        // One level of undo, taken before anything moves; a newer scene replaces it.
        sceneUndo.value = SceneUndo.capture(scene, before, activeSceneId.value, SystemClock.elapsedRealtime())
        scheduleUndoExpiry()
        activeSceneId.value = sceneId
        val steps = SceneEngine.plan(scene, before)
        sceneJob?.cancel()
        sceneJob = scope.launch {
            var failed = emptyList<SceneStep>()
            var finished = false
            try {
                SceneRunner(actuator).run(steps).collect { p ->
                    failed = p.failed
                    progress.update { it + (sceneId to SceneRun(p.fraction)) }
                }
                finished = true
            } finally {
                // A failed run keeps its count on the card and pill until the scene is applied again;
                // a cancelled one (another scene took over) clears, so no fill is left stuck half-way.
                progress.update {
                    if (!finished || failed.isEmpty()) it - sceneId else it + (sceneId to SceneRun(null, SceneFailure(failed.size, steps.size)))
                }
            }
            val detail = if (failed.isEmpty()) {
                null
            } else {
                failureDetail("scene: apply", outcome = "${failed.size} of ${steps.size} steps failed", steps = failed.map { "failed $it" })
            }
            val undoable = sceneUndo.value?.sceneId == sceneId && activeSceneId.value == sceneId
            mutableEvents.emit(TuttiEvent.SceneFinished(sceneId, failed.size, detail, undoable))
        }
    }

    private var undoExpiryJob: Job? = null

    private fun scheduleUndoExpiry() {
        val undo = sceneUndo.value ?: return
        undoExpiryJob?.cancel()
        undoExpiryJob = scope.launch {
            delay(SceneUndo.WINDOW_MS)
            sceneUndo.compareAndSet(undo, null)
        }
    }

    /**
     * Puts back what the last scene changed ([SceneUndo]), and the scene that was active before it.
     * One level: the undo is spent. A run still going is stopped first. Restoring is a scene run of
     * its own (the ceiling applies, the volume guard doesn't: it returns to a level he had).
     */
    fun undoLastScene(): Boolean {
        val undo = state.value.sceneUndo ?: return false
        sceneUndo.value = null
        undoExpiryJob?.cancel()
        sceneJob?.cancel()
        val name = state.value.scenes.firstOrNull { it.scene.id == undo.sceneId }?.scene?.name
        activeSceneId.value = undo.previousSceneId
        val steps = undo.plan(snapshot())
        sceneJob = scope.launch {
            var failed = emptyList<SceneStep>()
            SceneRunner(actuator).run(steps).collect { failed = it.failed }
            val detail = if (failed.isEmpty()) null else failureDetail("scene: undo", outcome = "${failed.size} of ${steps.size} steps failed", steps = failed.map { "failed $it" })
            mutableEvents.emit(TuttiEvent.SceneUndone(name, failed.size, detail))
        }
        return true
    }

    /** "Capturer l'état actuel": every known value, each one a removable chip. */
    fun captureCurrent(): Map<SceneKey, SceneValue> = SceneEngine.capture(snapshot())

    fun saveScene(scene: Scene) {
        scope.launch {
            store.updateScenes { scenes ->
                if (scenes.any { it.id == scene.id }) scenes.map { if (it.id == scene.id) scene else it } else scenes + scene
            }
        }
    }

    fun deleteScene(sceneId: String) {
        if (activeSceneId.value == sceneId) activeSceneId.value = null
        scope.launch {
            store.updateScenes { scenes -> scenes.filterNot { it.id == sceneId } }
            store.updateProfiles { profiles -> profiles.filterNot { it.sceneId == sceneId } }
        }
    }

    fun newSceneId(): String = "scene-" + UUID.randomUUID().toString().take(8)

    /** Null [sceneId] removes the profile for that app. */
    fun setProfile(appPackage: String, sceneId: String?) {
        scope.launch {
            store.updateProfiles { profiles ->
                val others = profiles.filterNot { it.appPackage == appPackage }
                if (sceneId == null) others else others + AppProfile(appPackage, sceneId)
            }
        }
    }

    /** Adds curated scene profiles for installed apps that don't yet have a custom rule. */
    fun applySuggestedProfiles() {
        val current = state.value
        val installed = current.apps.map { it.packageName }.toSet()
        val scenes = current.scenes.map { it.scene }
        scope.launch {
            store.updateProfiles { existing ->
                val additions = AppProfiles.suggested(installed, scenes, existing)
                if (additions.isEmpty()) existing else existing + additions
            }
        }
    }

    private val actuator: SceneActuator by lazy { SceneActuatorImpl() }

    private data class PictureFollowInput(
        val context: PictureContext,
        val config: PictureFollowConfig,
        val modes: List<String>,
        val sceneApps: Set<String>,
    )

    /** Apps whose per-app profile runs a scene that sets the picture mode: that scene owns their picture. */
    private fun pictureSceneApps(profiles: List<AppProfile>, scenes: List<app.beansontoast.tutti.protocol.scenes.Scene>): Set<String> =
        profiles.filter { profile -> scenes.firstOrNull { it.id == profile.sceneId }?.settings?.containsKey(SceneKey.PICTURE_MODE) == true }
            .map { it.appPackage }
            .toSet()

    /**
     * One [PictureFollow] step at a time: the next state, its developer log line (modes only,
     * never the app or input), then its write through IP control. A failed write puts the state
     * back as it was, since the TV still shows what it showed.
     */
    private suspend fun followPicture(step: (PictureFollowState) -> PictureFollow.Step) = pictureFollowLock.withLock {
        val before = mutablePictureFollow.value
        val next = step(before)
        mutablePictureFollow.value = next.state
        next.log?.let { AppLog.events.record(EventLog.Kind.PICTURE, it) }
        val write = next.write ?: return@withLock
        val ok = bravia?.setPictureSetting("pictureMode", write.mode) is BraviaResult.Ok
        if (ok) {
            tv.update { it.copy(pictureMode = write.mode) }
        } else {
            val failed = PictureFollow.onWriteFailed(before, write)
            mutablePictureFollow.value = failed.state
            failed.log?.let { AppLog.events.record(EventLog.Kind.PICTURE, it) }
        }
    }

    fun updatePictureFollow(transform: (PictureFollowConfig) -> PictureFollowConfig) {
        scope.launch { store.updatePrefs { it.copy(pictureFollow = transform(it.pictureFollow)) } }
    }

    private inner class SceneActuatorImpl : SceneActuator {
        override suspend fun perform(step: SceneStep): Boolean = when (step) {
            SceneStep.WakeUp -> {
                sendTvPower(true)
                theatre.setToggle(TheatreFeature.POWER, true)
                delay(WAKE_SETTLE_MS)
                true
            }
            is SceneStep.TvInput -> (bravia?.setPlayContent(step.uri) is BraviaResult.Ok).also { ok ->
                // Optimistic, as switchInput: a target the scene sets next holds against this input.
                if (ok) tv.update { it.copy(input = step.uri) }
            }
            is SceneStep.TvApp -> launchDirect(step.appPackage)
            is SceneStep.PictureMode -> bravia?.setPictureSetting("pictureMode", step.mode) is BraviaResult.Ok
            is SceneStep.Bar -> {
                // The cap for tonight binds scenes too: the lower cap wins.
                val tonight = VolumeRules.tonightActive(store.prefs.first().tonightCap, System.currentTimeMillis())
                val value = if (step.feature == TheatreFeature.VOLUME && tonight != null) {
                    step.value.toIntOrNull()?.let { minOf(it, tonight.level).toString() } ?: step.value
                } else {
                    step.value
                }
                theatre.set(step.feature, value)
                theatre.state.value.connected
            }
            is SceneStep.LaunchApp -> launchDirect(step.appPackage)
            is SceneStep.PictureOff -> bravia?.setPowerSavingMode(pictureOffMode(step.on)) is BraviaResult.Ok
            // The scene sets the bar's level itself, right after: nothing watches it here.
            is SceneStep.TvAudioOutput -> applySoundOutput(step.terminal, watchBar = false) is BraviaResult.Ok
            is SceneStep.Target -> store.deviceList.first()[step.deviceId]?.takeIf { it.kind != app.beansontoast.tutti.protocol.devices.DeviceKind.SOUNDBAR } != null && targetAsks.tryEmit(step.deviceId)
        }
    }

    // endregion

    // region dock and shortcuts

    fun run(action: DockAction) {
        scope.launch { perform(action) }
    }

    /**
     * A launcher shortcut's app: launched as its dock pin launches it, the pin's "Opens on"
     * destination included, read from the dock now rather than carried in the intent. An app no
     * longer pinned (a shortcut pinned to the home screen outlives the pin) opens at its default.
     */
    fun launchPinnedApp(packageName: String) {
        val pin = state.value.dock.slots.firstNotNullOfOrNull { slot ->
            (slot.primary as? DockAction.LaunchApp)?.takeIf { it.packageName == packageName }
        }
        run(pin ?: DockAction.LaunchApp(packageName, packageName))
    }

    private suspend fun perform(action: DockAction) {
        when (action) {
            is DockAction.LaunchApp -> requestLaunch(
                action.packageName,
                AppDestinations.resolve(action.link, state.value.prefs.appDestinations[action.packageName]),
            )
            is DockAction.Input -> switchInput(action.uri)
            is DockAction.ToggleBar -> if (action.featureKey == TheatreFeature.MUTE.key) toggleMute() else TheatreFeature.fromKey(action.featureKey)?.let { toggleBar(it) }
            is DockAction.RunScene -> applyScene(action.sceneId)
            is DockAction.SetBar -> setBarValue(action.featureKey, action.value)
            // A Power pin (or macro step) is a wake while the TV is out of reach, as the Power button
            // is: the key alone would be dropped (no buffer), and waking it is the one thing that helps.
            is DockAction.Key -> if (wakesInstead(action.keyCode, action.long, atv.state.value.ready)) {
                startPower(PowerTarget.TV, on = true)
            } else if (action.keyCode == V2Key.POWER && !action.long) {
                power()
            } else {
                sendTvKey(action.keyCode, action.long)
            }
            is DockAction.Ircc -> {
                val result = bravia?.sendIrcc(action.code)
                if (result !is BraviaResult.Ok) actionFailed("shortcut: IRCC key", outcomeOf(result))
            }
            is DockAction.PictureMode -> if (bravia == null) actionFailed("shortcut: picture mode ${action.mode}", outcomeOf(null)) else setTvSetting(TvSettingGroup.PICTURE, "pictureMode", action.mode)
            is DockAction.TvSoundOutput -> chooseSoundOutput(action.terminal)
            is DockAction.PictureOff -> if (bravia == null) actionFailed("shortcut: picture off", outcomeOf(null)) else setPictureOff(action.on)
            // Screen-only: the remote opens their sheet and never hands them here (DockAction.OpenApps).
            DockAction.OpenApps, DockAction.OpenKeys, is DockAction.Remote -> Unit
            is DockAction.Macro -> for (step in action.steps) {
                when (step) {
                    is MacroStep.Wait -> delay(step.millis.coerceIn(0, MAX_MACRO_WAIT_MS))
                    is MacroStep.Run -> if (step.action !is DockAction.Macro) perform(step.action)
                }
            }
        }
    }

    /** A shortcut's "set to a value" on the bar: a level as its number, anything else as the wire string. */
    private suspend fun setBarValue(featureKey: String, value: String) {
        val feature = TheatreFeature.fromKey(featureKey) ?: return
        when (feature.kind) {
            is FeatureKind.Level -> value.toIntOrNull()?.let { theatre.setLevel(feature, it) }
            is FeatureKind.Toggle, is FeatureKind.Choice -> theatre.set(feature, value)
            FeatureKind.ReadOnly -> Unit
        }
    }

    /** Replaces pin [index] whole (on any page): action, long press, name and icon. */
    fun saveSlot(index: Int, slot: DockSlot) {
        scope.launch { store.updateDock { it.withSlot(index, slot) } }
    }

    fun assignDock(index: Int, primary: DockAction?, secondary: DockAction?) {
        scope.launch { store.updateDock { it.withSlot(index, DockSlot(primary, secondary)) } }
    }

    /** Pin [from] moved to [to] (flat index across pages), from the layout editor. */
    fun moveDockSlot(from: Int, to: Int) {
        scope.launch { store.updateDock { it.withSlotMoved(from, to) } }
    }

    /** The remote screen's layout, changed against what is stored now (never a stale copy). */
    fun updateLayout(transform: (RemoteLayout) -> RemoteLayout) {
        scope.launch { store.updatePrefs { it.copy(layout = transform(it.layout)) } }
    }

    /**
     * The layout and the dock replaced whole: an imported file, or the Undo after one, which puts
     * back exactly what was there, spare tray included (2026-10-31).
     */
    fun replaceLayout(layout: RemoteLayout, dock: DockConfig, destinations: Map<String, String>? = null) {
        scope.launch {
            store.updatePrefs { p -> p.copy(layout = layout, appDestinations = destinations ?: p.appDestinations) }
            store.updateDock { dock }
        }
    }

    private var layoutEditSnapshot: Pair<RemoteLayout, DockConfig>? = null

    /** Captures the layout and dock on entering the layout editor, kept across rotations until Done or Cancel. */
    fun beginLayoutEdit() {
        if (layoutEditSnapshot == null) {
            val current = state.value
            layoutEditSnapshot = current.prefs.layout to current.dock
        }
    }

    /** Whether anything in the layout or dock changed since the layout editor opened. */
    fun hasLayoutEditChanges(current: TuttiUiState = state.value): Boolean {
        val snapshot = layoutEditSnapshot ?: return false
        return current.prefs.layout != snapshot.first || current.dock != snapshot.second
    }

    /** Keeps the edits made in the layout editor and drops the rollback snapshot. */
    fun commitLayoutEdit() {
        layoutEditSnapshot = null
    }

    /** Restores the layout and dock to how they were when the layout editor opened. */
    fun cancelLayoutEdit() {
        val snapshot = layoutEditSnapshot ?: return
        layoutEditSnapshot = null
        replaceLayout(snapshot.first, snapshot.second)
    }

    /** Scenes, pad and hand back as they shipped; the dock is his and stays. */
    fun resetLayout() {
        scope.launch { store.updatePrefs { it.copy(layout = RemoteLayout()) } }
    }


    /** A pin that didn't fit when the row joined the dock, back in the first free place. */
    fun restoreSparePin(index: Int) {
        scope.launch { store.updateDock { it.withSpareRestored(index) } }
    }

    /** A pin that didn't fit, let go on his word. */
    fun dropSparePin(index: Int) {
        scope.launch { store.updateDock { it.withSpareDropped(index) } }
    }

    /** Pin [from] dropped on place [to] in the layout editor: moves to an empty place, trades with a filled one. */
    fun swapDockSlots(from: Int, to: Int) {
        scope.launch { store.updateDock { it.withSwapped(from, to) } }
    }

    /** [slot] placed in [index] from the editor's list of kinds; a pin already there goes to the spare tray. */
    fun placeDockPin(index: Int, slot: DockSlot) {
        scope.launch { store.updateDock { it.withPlaced(index, slot) } }
    }

    /** Pin [index] taken out of the dock (dragged off, or its badge); [putBackDockPin] undoes it. */
    fun removeDockPin(index: Int) {
        scope.launch { store.updateDock { it.withRemoved(index) } }
    }

    /** Undo of a removal: back where it was if that place is still free, never over another pin. */
    fun putBackDockPin(index: Int, slot: DockSlot) {
        scope.launch { store.updateDock { it.withPutBack(index, slot) } }
    }

    fun assignLongPress(button: SecondaryButton, action: DockAction?) {
        scope.launch {
            store.updateDock { dock ->
                dock.copy(longPress = if (action == null) dock.longPress - button else dock.longPress + (button to action))
            }
        }
    }

    // endregion

    // region devices and pairing

    /** Starts pairing; the UI follows [TuttiUiState.pairing] and answers with [submitPairingCode]. */
    fun pairTv(host: String) {
        val address = host.trim()
        if (!LanAddress.isPrivate(address)) {
            pairing.value = PairingUi.Failed(PairingError.UNREACHABLE, failureDetail("pair tv", outcome = "not a private LAN address", sensitive = listOf(address)))
            return
        }
        // No local-network permission, no TLS to the TV: refuse like a wrong address, with the reason.
        if (lan.missing()) {
            pairing.value = PairingUi.Failed(PairingError.UNREACHABLE, failureDetail("pair tv (TLS 6467)", outcome = "the local network permission is missing"))
            return
        }
        pairingJob?.cancel()
        pairingJob = scope.launch {
            pairing.value = PairingUi.Connecting
            atv.disconnect()
            val steps = mutableListOf<String>()
            var session: AtvPairing? = null
            fun trace() = steps + (session?.trace ?: emptyList())
            fun detail(outcome: String, error: Throwable? = null) =
                failureDetail("pair tv (TLS 6467)", outcome = outcome, steps = trace(), error = error, sensitive = listOf(address))
            var watchdog: Job? = null
            // The watchdog lives in the app scope: it must stop with this attempt and only ever
            // cancel this attempt, never a newer one started after a cancel.
            val attemptJob = coroutineContext.job
            attemptJob.invokeOnCompletion { watchdog?.cancel() }
            suspend fun pairWith(identity: ClientIdentity): PairingResult {
                val attempt = AtvPairing(tls).also { session = it }
                return attempt.pair(address, identity) { tries ->
                    val answer = CompletableDeferred<String?>()
                    codeAnswer = answer
                    pairing.value = PairingUi.AwaitingCode(tries)
                    answer.await().also { code ->
                        if (code == null) return@also
                        // The TV answers a right code at once; past this, something is stuck: say what we saw.
                        pairing.value = PairingUi.Connecting
                        watchdog?.cancel()
                        watchdog = scope.launch {
                            delay(SECRET_ACK_TIMEOUT_MS)
                            pairing.value = PairingUi.Failed(PairingError.REFUSED, detail("no answer after the code"))
                            attemptJob.cancel()
                        }
                    }
                }
            }
            // Pairing again mints a fresh identity, named per install (ClientNames), and keeps the
            // stored one until the TV accepts the code: a cancel or a failure leaves the old pairing
            // working. Identities from before per-install names ("tutti") are replaced this way.
            var staged: StagedIdentity? = null
            var committed = false
            try {
                val result = try {
                    try {
                        pairWith(identities.stage().also { staged = it }.identity)
                    } catch (e: SSLException) {
                        // The keystore key couldn't sign in the handshake: retry once with a software key.
                        if (e.message?.contains("RSA routines") != true) throw e
                        steps += "keystore key refused, software key"
                        staged?.let { identities.discard(it) }
                        pairWith(identities.stage(software = true).also { staged = it }.identity)
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    // Throwable, not Exception: an Error here (a missing class, a provider failure) would otherwise kill the app.
                    watchdog?.cancel()
                    pairing.value = PairingUi.Failed(PairingError.UNREACHABLE, detail("failed before pairing finished", e))
                    return@launch
                }
                when (result) {
                    is PairingResult.Paired -> {
                        steps += "paired, saving identity and pin"
                        // Paired: the code timeout must not cancel the saving that follows.
                        watchdog?.cancel()
                        staged?.let { identities.commit(it) }
                        committed = true
                        secure.setTvRemotePin(result.serverPin)
                        trustOffers.value = emptyMap()
                        // The six-character Remote v2 code is the user's explicit trust ceremony.
                        // Use that moment to refresh REST trust from an unauthenticated HTTPS probe:
                        // no PSK/cookie is sent before the new certificate has been stored.
                        refreshRestTrustAfterPairing(address)
                        steps += "saving device"
                        store.updateDevices { it.copy(tv = (it.tv ?: TvDevice(address)).copy(host = address)) }
                        restart.update { it + 1 }
                        watchdog?.cancel()
                        pairing.value = PairingUi.Done
                    }
                    is PairingResult.Failed -> pairing.value = when (result.failure.also { watchdog?.cancel() }) {
                        PairingFailure.Cancelled -> PairingUi.Idle
                        PairingFailure.BadCode -> PairingUi.Failed(PairingError.BAD_CODE, detail("the TV rejected the code"))
                        PairingFailure.Closed -> PairingUi.Failed(PairingError.UNREACHABLE, detail("closed before pairing finished"))
                        else -> PairingUi.Failed(PairingError.REFUSED, detail("refused: ${result.failure}"))
                    }
                }
            } finally {
                if (!committed) staged?.let { withContext(NonCancellable) { identities.discard(it) } }
            }
        }
    }

    /**
     * Refreshes the REST server pin only after Remote v2 pairing proved physical presence at this
     * TV. The probe itself is unauthenticated: the PSK and cookie stay off the wire until the new
     * certificate is already stored. A failed probe leaves the old pin in place and therefore fails
     * closed; an HTTP-only TV clears it only after unauthenticated discovery actually answered there.
     */
    private suspend fun refreshRestTrustAfterPairing(address: String) {
        val probe = OkHttpBraviaTransport(address, initialPin = null, {}, lan::require)
        val result = runCatching { BraviaClient(probe) { null }.discover() }.getOrNull()
        when {
            probe.observedPin != null -> secure.setTvRestPin(probe.observedPin)
            result is BraviaResult.Ok && probe.scheme == "http" -> secure.setTvRestPin(null)
        }
    }

    /**
     * The redacted detail behind a failure the UI shows, for "Copy details": [FailureReport] with
     * the app version, Android, live link states and what is configured (yes or no, never values).
     * Hosts, the MAC and the PSK are scrubbed by value, on top of [FailureReport]'s own patterns.
     */
    fun failureDetail(
        what: String,
        outcome: String? = null,
        steps: List<String> = emptyList(),
        error: Throwable? = null,
        sensitive: List<String> = emptyList(),
        /** For a connect failure: the device, to add what the phone says about its route and power state. */
        lanHost: String? = null,
    ): String {
        val devices = state.value.devices
        val l = links.value
        val report = FailureReport.render(
            what = what,
            outcome = outcome,
            steps = steps,
            error = error,
            context = listOf(
                "app" to AppVersion.of(context),
                "android" to "${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})",
                "links" to "remote ${l.tv}, rest ${l.rest}, bar ${l.bar}",
                "configured" to "tv ${devices.tv != null}, bar ${devices.bar != null}, psk ${psk != null}, code ${ipCode.value.name.lowercase()}",
            ) + listOfNotNull(lanHost?.let { "lan" to LanRoute.facts(context, it).line() }),
            sensitive = sensitive + listOfNotNull(devices.tv?.host, devices.tv?.mac, devices.bar?.host, psk, ipCookie?.value),
        )
        AppLog.events.record(EventLog.Kind.ERROR, report, sensitive)
        return report
    }

    private fun actionFailed(what: String, outcome: String, keyRefused: Boolean = false) {
        mutableEvents.tryEmit(TuttiEvent.ActionFailed(failureDetail(what, outcome), keyRefused))
    }

    /** The TV answered 401/403: the write needs the key and refused it, which is not "no answer". */
    private fun BraviaResult<*>.refusedKey(): Boolean = (this as? BraviaResult.Failure)?.error == BraviaError.Unauthorized

    private fun outcomeOf(result: BraviaResult<*>?): String = when (result) {
        null -> "no IP control session (rest ${links.value.rest})"
        is BraviaResult.Failure -> result.error.toString()
        is BraviaResult.Ok -> "ok"
    }

    fun submitPairingCode(code: String?) {
        codeAnswer?.complete(code)
        codeAnswer = null
    }

    fun resetPairing() {
        submitPairingCode(null)
        pairing.value = PairingUi.Idle
    }

    /** Returns false for anything but a private LAN address. */
    fun addBar(host: String): Boolean {
        val address = host.trim()
        if (!LanAddress.isPrivate(address)) return false
        scope.launch { store.updateDevices { it.copy(bar = BarDevice(address)) } }
        return true
    }

    /**
     * Stores [value] (null clears it). False, and nothing stored, when it breaks [PskRules]. A new
     * key replaces the code's cookie: IP control uses one method at a time.
     */
    fun setPsk(value: String?): Boolean {
        if (value != null && !PskRules.valid(value)) return false
        scope.launch {
            secure.setTvPsk(value)
            psk = secure.tvPsk()
            pskSet.value = psk != null
            if (psk != null) dropIpCookie()
            restart.update { it + 1 }
        }
        return true
    }

    private suspend fun dropIpCookie() {
        secure.setTvIpCookie(null)
        ipCookie = null
        ipCode.value = IpCodeStatus.NONE
    }

    /**
     * Step one of « Code affiché sur la TV »: asks the TV to show its 4-digit code (`actRegister`
     * without credentials, [BraviaClient.requestCode]). The transport is kept for [submitTvCode], so
     * both go the same way (HTTPS pinned, or HTTP to a private address after the probe).
     */
    suspend fun requestTvCode(): TvCodeStep {
        val host = store.devices.first().tv?.host ?: return TvCodeStep.Failed(TvCodeFailure.NO_TV)
        if (lan.missing()) return TvCodeStep.Failed(TvCodeFailure.UNREACHABLE)
        val transport = OkHttpBraviaTransport(host, secure.tvRestPin(), { secure.setTvRestPin(it) }, lan::require)
        // Same entry in the TV's list of remote devices as last time, when there was one.
        val clientId = (ipCookie ?: secure.tvIpCookie())?.clientId ?: IpRegistration.clientId(UUID.randomUUID().toString())
        codeSession = transport to clientId
        return when (val result = BraviaClient(transport) { null }.requestCode(clientId)) {
            is BraviaResult.Ok -> when (val outcome = result.value) {
                Registration.CodeShown -> TvCodeStep.Shown
                is Registration.Registered -> registered(outcome.cookie)
                Registration.Refused -> TvCodeStep.Failed(TvCodeFailure.NOT_ENABLED)
            }
            is BraviaResult.Failure -> TvCodeStep.Failed(codeFailure(result.error))
        }
    }

    /** Step two: the code as typed. A wrong one can be typed again without asking for a new one. */
    suspend fun submitTvCode(code: String): TvCodeStep {
        val (transport, clientId) = codeSession ?: return TvCodeStep.Failed(TvCodeFailure.OTHER)
        if (!IpRegistration.validCode(code)) return TvCodeStep.WrongCode
        return when (val result = BraviaClient(transport) { null }.submitCode(clientId, code)) {
            is BraviaResult.Ok -> when (val outcome = result.value) {
                is Registration.Registered -> registered(outcome.cookie)
                Registration.Refused, Registration.CodeShown -> TvCodeStep.WrongCode
            }
            is BraviaResult.Failure -> TvCodeStep.Failed(codeFailure(result.error))
        }
    }

    /** Leaving the code dialog: nothing kept but what was stored. */
    fun cancelTvCode() {
        codeSession = null
    }

    /** The cookie replaces the PSK: one method at a time, the one just set up. */
    private suspend fun registered(cookie: AuthCookie): TvCodeStep {
        secure.setTvIpCookie(cookie)
        secure.setTvPsk(null)
        psk = null
        pskSet.value = false
        ipCookie = cookie
        ipCode.value = IpCodeStatus.SET
        codeSession = null
        restart.update { it + 1 }
        return TvCodeStep.Registered
    }

    private fun codeFailure(error: BraviaError): TvCodeFailure = when (error) {
        is BraviaError.Transport -> TvCodeFailure.UNREACHABLE
        BraviaError.PinMismatch -> TvCodeFailure.CERTIFICATE
        BraviaError.Unauthorized, is BraviaError.Http, is BraviaError.Unsupported -> TvCodeFailure.NOT_ENABLED
        // Sony's 40005, "Display Is Turned off": the TV can't show a code with its screen off.
        is BraviaError.Rpc -> if (error.code == 40005) TvCodeFailure.SCREEN_OFF else TvCodeFailure.NOT_ENABLED
        is BraviaError.Malformed -> TvCodeFailure.OTHER
    }

    suspend fun hasPsk(): Boolean = secure.tvPsk() != null

    /** "Oublier l'appareil" for the TV: wipes the PSK, both pins and the client identity. */
    fun forgetTv() {
        wakeJob?.cancel()
        wakeJob = null
        activeWake = null
        waking.value = false
        tvPowerGuard.value = TvPowerGuardState()
        scope.launch {
            atv.disconnect()
            secure.forgetTv()
            identities.forget()
            psk = null
            pskSet.value = false
            ipCookie = null
            ipCode.value = IpCodeStatus.NONE
            codeSession = null
            activeSceneId.value = null
            store.updateDevices { it.copy(tv = null) }
            store.updatePrefs { it.copy(tvSoundOutput = null) }
            tv.value = TvState()
            resumeLock.withLock {
                resumeTracker = ResumeTracker()
                resumeKept.value = null
                resumeLooked = null
                writeResume()
            }
        }
    }

    fun forgetBar() {
        scope.launch {
            theatre.disconnect()
            store.updateDevices { it.copy(bar = null) }
        }
    }

    fun setOnboarded() {
        scope.launch { store.updatePrefs { it.copy(onboarded = true) } }
    }

    // endregion

    // region tv settings

    /**
     * The TV's inputs again, for the add flow's polling while a computer is plugged in or woken: one
     * call, and only each known input's `connected` flag changes (the full list when none is known
     * yet). [loadTvSettings] stays the whole sweep.
     */
    fun refreshInputs() {
        val client = bravia ?: return
        scope.launch {
            val fresh = client.externalInputs().getOrNull() ?: return@launch
            tv.update { state ->
                val inputs = if (state.inputs.isEmpty()) {
                    fresh
                } else {
                    state.inputs.map { old -> fresh.firstOrNull { it.uri == old.uri }?.let { old.copy(connected = it.connected) } ?: old }
                }
                state.copy(inputs = inputs)
            }
        }
    }

    fun loadTvSettings() {
        val client = bravia ?: return
        scope.launch {
            // A re-check keeps any part whose call fails instead of wiping it (TvSettingsSweep).
            val recheck = tv.value.settings.loaded
            tv.update { it.copy(settings = it.settings.copy(loading = true, waiting = TvSettingsPart.entries.toSet())) }
            val caps = client.capabilities
            val outputSettable = caps.supports(BraviaService.AUDIO, "setSoundSettings")
            val savingSettable = caps.supports(BraviaService.SYSTEM, "setPowerSavingMode")
            val ledSettable = caps.supports(BraviaService.SYSTEM, "setLEDIndicatorStatus")
            val rebootSupported = caps.supports(BraviaService.SYSTEM, "requestReboot")
            val terminateAppsSupported = caps.supports(BraviaService.APP_CONTROL, "terminateApps")
            fun land(answers: TvSettingsAnswers, settings: TvSettingsState) =
                TvSettingsSweep.merge(
                    settings,
                    answers,
                    recheck,
                    outputSettable,
                    savingSettable,
                    ledSettable = ledSettable,
                    rebootSupported = rebootSupported,
                    terminateAppsSupported = terminateAppsSupported,
                )
            // Each part lands as soon as the TV answers it, so the screen fills top down instead of
            // all at once after the slowest call (2026-10-26).
            var answers = TvSettingsAnswers(
                picture = TvAnswer.ask(caps.supports(BraviaService.VIDEO, "getPictureQualitySettings")) { client.pictureSettings() },
                scene = TvAnswer.ask(caps.supports(BraviaService.VIDEO_SCREEN, "getSceneSetting")) { client.sceneSetting() },
            )
            tv.update { it.copy(settings = land(answers, it.settings).let { s -> s.copy(waiting = s.waiting - TvSettingsPart.PICTURE) }) }
            answers = answers.copy(
                sound = TvAnswer.ask(caps.supports(BraviaService.AUDIO, "getSoundSettings")) { client.soundSettings() },
                speaker = TvAnswer.ask(caps.supports(BraviaService.AUDIO, "getSpeakerSettings")) { client.speakerSettings() },
            )
            tv.update { it.copy(settings = land(answers, it.settings).let { s -> s.copy(waiting = s.waiting - TvSettingsPart.SOUND) }) }
            answers = answers.copy(
                powerSaving = TvAnswer.ask(caps.supports(BraviaService.SYSTEM, "getPowerSavingMode")) { client.powerSavingMode() },
                wol = TvAnswer.ask(caps.supports(BraviaService.SYSTEM, "getWolMode")) { client.wolMode() },
                ledIndicator = TvAnswer.ask(caps.supports(BraviaService.SYSTEM, "getLEDIndicatorStatus")) { client.ledIndicatorStatus() },
                ircc = TvAnswer.ask(caps.supports(BraviaService.SYSTEM, "getRemoteControllerInfo")) { client.remoteControllerInfo() },
                system = TvAnswer.ask(caps.supports(BraviaService.SYSTEM, "getSystemInformation")) { client.systemInformation() },
            )
            ((answers.system as? TvAnswer.Got<*>)?.value as? app.beansontoast.tutti.protocol.bravia.SystemInfo)?.model
                ?.let { model -> IssueLink.modelFamily(model)?.let { AppLog.tvFamily = it } }
            val inputs = client.externalInputs().getOrNull()
            tv.update {
                it.copy(
                    inputs = inputs ?: it.inputs,
                    settings = land(answers, it.settings).copy(loading = false, loaded = true, waiting = emptySet()),
                )
            }
        }
    }

    enum class TvSettingGroup { PICTURE, SOUND, SPEAKER }

    fun setTvSetting(group: TvSettingGroup, target: String, value: String) {
        if (group == TvSettingGroup.SOUND && target == app.beansontoast.tutti.protocol.bravia.TvSetting.OUTPUT_TERMINAL) return setOutputTerminal(value)
        val client = bravia ?: return
        tv.update { state ->
            fun List<app.beansontoast.tutti.protocol.bravia.TvSetting>.withValue() = map { if (it.target == target) it.copy(currentValue = value) else it }
            val s = state.settings
            state.copy(
                settings = when (group) {
                    TvSettingGroup.PICTURE -> s.copy(picture = s.picture.withValue())
                    TvSettingGroup.SOUND -> s.copy(sound = s.sound.withValue())
                    TvSettingGroup.SPEAKER -> s.copy(speaker = s.speaker.withValue())
                },
                pictureMode = if (group == TvSettingGroup.PICTURE && target == "pictureMode") value else state.pictureMode,
            )
        }
        scope.launch {
            val result = when (group) {
                TvSettingGroup.PICTURE -> client.setPictureSetting(target, value)
                TvSettingGroup.SOUND -> client.setSoundSetting(target, value)
                TvSettingGroup.SPEAKER -> client.setSpeakerSetting(target, value)
            }
            if (result !is BraviaResult.Ok) {
                actionFailed("tv setting: $group $target = $value", outcomeOf(result), keyRefused = result.refusedKey())
                loadTvSettings()
            }
        }
    }

    fun setWol(enabled: Boolean) {
        val client = bravia ?: return
        tv.update { it.copy(settings = it.settings.copy(wol = enabled)) }
        scope.launch {
            val result = client.setWolMode(enabled)
            if (result !is BraviaResult.Ok) {
                actionFailed("tv setting: wake-on-lan = $enabled", outcomeOf(result), keyRefused = result.refusedKey())
                loadTvSettings()
            }
        }
    }

    fun setScene(value: String) {
        val client = bravia ?: return
        tv.update { it.copy(settings = it.settings.copy(scene = it.settings.scene?.copy(currentValue = value))) }
        scope.launch {
            val result = client.setSceneSetting(value)
            if (result !is BraviaResult.Ok) {
                actionFailed("tv setting: scene = $value", outcomeOf(result), keyRefused = result.refusedKey())
                loadTvSettings()
            }
        }
    }

    /**
     * Where he says the sound comes out, on a TV tutti can't ask or command: nothing is sent, the
     * volume alone follows it, until the TV itself says otherwise ([SoundTruth]).
     */
    fun tellSoundOutput(output: SoundOutput) {
        scope.launch { store.updatePrefs { it.copy(tvSoundOutput = output.terminal) } }
    }

    fun setOutputTerminal(value: String) {
        scope.launch { chooseSoundOutput(value) }
    }

    /** The Sound sheet's "Soundbar or TV", TV settings and pins alike: a refusal is said, and nothing moves. */
    private suspend fun chooseSoundOutput(terminal: String) {
        val result = applySoundOutput(terminal)
        if (result !is BraviaResult.Ok) {
            actionFailed("tv setting: sound output = $terminal", outcomeOf(result), keyRefused = result?.refusedKey() == true)
        }
    }

    /** The Sound sheet opened: what it says of the output is read again now rather than at the next poll. */
    fun refreshSoundOutput() {
        restPollNudge.tryEmit(Unit)
    }

    /** The TV's output as it reports it; null when it lists no getter, or doesn't say. */
    private suspend fun readSoundOutput(client: BraviaClient): String? {
        if (!client.capabilities.supports(BraviaService.AUDIO, "getSoundSettings")) return null
        val target = app.beansontoast.tutti.protocol.bravia.TvSetting.OUTPUT_TERMINAL
        return client.soundSettings(target).getOrNull()?.firstOrNull { it.target == target }?.currentValue
    }

    /** True when the TV gives its speakers' level, false when it refuses to; null when it can't be asked. */
    private suspend fun readSpeakerAnswers(client: BraviaClient): Boolean? {
        if (!client.capabilities.supports(BraviaService.AUDIO, "getVolumeInformation")) return null
        return when (val result = client.volumeInformation()) {
            is BraviaResult.Ok -> result.value.any { it.target == "speaker" }.takeIf { it }
            is BraviaResult.Failure -> false.takeIf { (result.error as? BraviaError.Rpc)?.code == 500 }
        }
    }

    /** The output and the remote link's range at the last poll: what holds over two polls is no longer moving. */
    private var rangeSeen: Pair<String, Boolean>? = null

    private fun learnRange(terminal: String) {
        val seen = atv.state.value.volume?.let { terminal to (it.max > 0) }
        val output = SoundOutput.of(terminal)
        if (seen != null && seen == rangeSeen && output != null) tv.update { it.copy(soundRanges = it.soundRanges.learn(output, seen.second)) }
        rangeSeen = seen
    }

    /** The TV said, or took, [terminal]; [read] is false for a TV that only took it. */
    private suspend fun learnSoundOutput(terminal: String, read: Boolean = true) {
        tv.update { state ->
            val sound = state.settings.sound.map { if (it.target == app.beansontoast.tutti.protocol.bravia.TvSetting.OUTPUT_TERMINAL) it.copy(currentValue = terminal) else it }
            state.copy(soundOutput = if (read) terminal else null, settings = state.settings.copy(sound = sound))
        }
        // Back on the bar, whoever moved it: where it stood when the sound left is settled.
        if (SoundOutput.of(terminal) != SoundOutput.TV) barLevelLeft = null
        if (store.prefs.first().tvSoundOutput != terminal) store.updatePrefs { it.copy(tvSoundOutput = terminal) }
    }

    /**
     * Moves the TV's sound to [terminal]. Shown at once as asked ([TvState.soundOutputAsked]); the
     * volume moves over only once the TV took it, and a TV that reports its output must report this
     * one. Coming back to the bar, the bar is brought down first if it is louder than when the sound
     * left it, and watched a moment after ([watchBar]), since it may take the TV's word for its level.
     */
    private suspend fun applySoundOutput(terminal: String, watchBar: Boolean = true): BraviaResult<Unit>? = soundOutputLock.withLock {
        val client = bravia ?: return@withLock null
        val toBar = SoundOutput.of(terminal) == SoundOutput.BAR
        val barBefore = barLevelNow()
        val wasOnTv = state.value.soundOnTv
        val left = if (wasOnTv) barLevelLeft ?: barBefore else barBefore
        soundOutputTurn.incrementAndGet()
        tv.update { it.copy(soundOutputAsked = terminal) }
        try {
            if (toBar) quietBar(left)
            val result = client.setSoundSetting(app.beansontoast.tutti.protocol.bravia.TvSetting.OUTPUT_TERMINAL, terminal)
            if (result !is BraviaResult.Ok) return@withLock result
            // A read straight after can still say the old output: only one that lasts is a refusal.
            var read: String? = null
            for (attempt in 1..OUTPUT_READS) {
                delay(OUTPUT_SETTLE_MS)
                read = readSoundOutput(client)
                if (read == null || read == terminal) break
            }
            if (read != null && read != terminal) {
                learnSoundOutput(read)
                return@withLock BraviaResult.Failure(BraviaError.Malformed("the tv took the call and kept its output"))
            }
            learnSoundOutput(terminal, read = read != null)
            if (SoundOutput.of(terminal) == SoundOutput.TV) {
                // Asked twice, the first level stands: the bar has been silent since.
                barLevelLeft = left
            } else if (toBar && wasOnTv && watchBar) {
                scope.launch { keepBarDown(left) }
            }
            result
        } finally {
            tv.update { it.copy(soundOutputAsked = null) }
            soundOutputTurn.incrementAndGet()
        }
    }

    private fun barLevelNow(): Int? = theatre.state.value.takeIf { it.connected }?.level(TheatreFeature.VOLUME)

    /** Brings a silent bar down before the sound reaches it, and gives it a moment to say so. */
    private suspend fun quietBar(left: Int?) {
        val target = SoundRoute.returnLevel(barLevelNow(), left, state.value.volumeCap) ?: return
        volumeTarget.trySend(target)
        withTimeoutOrNull(BAR_QUIET_MS) { theatre.state.first { (it.level(TheatreFeature.VOLUME) ?: 0) <= target && !it.isPending(TheatreFeature.VOLUME) } }
    }

    /** For a moment after the sound is back: a bar that jumps up by itself is brought down, once. His own change stands. */
    private suspend fun keepBarDown(left: Int?) {
        withTimeoutOrNull(BAR_WATCH_MS) {
            combine(theatre.state, overrides) { _, asked ->
                asked.volume != null || SoundRoute.returnLevel(barLevelNow(), left, state.value.volumeCap) != null
            }.first { it }
        } ?: return
        if (overrides.value.volume != null) return
        SoundRoute.returnLevel(barLevelNow(), left, state.value.volumeCap)?.let { volumeTarget.trySend(it) }
    }

    /**
     * The Power sheet's sleep timer needs the TV's IRCC list ([TvSettingsState.sleepCode]), which
     * only TV settings load: ask for it once when the sheet opens and it isn't known yet.
     */
    fun loadSleepTimer() {
        val settings = tv.value.settings
        if (!settings.loaded && !settings.loading && links.value.rest == Link.ONLINE) loadTvSettings()
    }

    /** One press of the TV's own sleep-timer key: the TV cycles its steps and shows the choice. */
    fun pressSleepTimer() {
        val client = bravia ?: return
        val code = tv.value.settings.sleepCode ?: return
        scope.launch {
            val result = client.sendIrcc(code)
            if (result !is BraviaResult.Ok) actionFailed("tv: sleep timer key", outcomeOf(result))
        }
    }

    /**
     * Screen off, sound on: the TV's power saving `pictureOff`, or `off` to
     * light it again. Sony's help guide says any remote key but volume and mute brings the picture
     * back; unverified on the XR80 and over tutti's own keys, so tutti always offers the way back.
     */
    fun setPictureOff(on: Boolean) = setPowerSaving(pictureOffMode(on))

    fun setPowerSaving(mode: String) {
        val client = bravia ?: return
        tv.update { it.copy(settings = it.settings.copy(powerSaving = mode)) }
        scope.launch {
            val result = client.setPowerSavingMode(mode)
            if (result !is BraviaResult.Ok) {
                actionFailed("tv setting: power saving = $mode", outcomeOf(result))
                loadTvSettings()
            }
        }
    }

    fun setLedIndicator(mode: String) {
        val client = bravia ?: return
        tv.update { it.copy(settings = it.settings.copy(ledIndicator = mode)) }
        scope.launch {
            val result = client.setLedIndicatorStatus(mode)
            if (result !is BraviaResult.Ok) {
                actionFailed("tv setting: led indicator = $mode", outcomeOf(result))
                loadTvSettings()
            }
        }
    }

    /** Reboots the TV over IP control (`system.requestReboot`). Call only after explicit confirmation. */
    fun rebootTv() {
        val client = bravia ?: return
        scope.launch {
            val result = client.requestReboot()
            if (result !is BraviaResult.Ok) {
                actionFailed("tv: requestReboot", outcomeOf(result))
            }
        }
    }

    // endregion

    // region preferences

    /** Keeps the old [AppPrefs.haptics] in step, so a downgrade reads the same switch. */
    fun setVibration(level: VibrationLevel) {
        scope.launch { store.updatePrefs { it.copy(vibration = level, haptics = level != VibrationLevel.OFF) } }
    }

    fun setKeySounds(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(keySounds = enabled) } }
    }

    fun setDeveloperMode(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(developerMode = enabled) } }
    }

    /**
     * Where a plain tap opens [packageName] from the Apps sheet, Recent and every pin left on "Same
     * as the app"; null (or "As usual") forgets it. A link [AppDestinations.accepts] refuses is never stored.
     */
    fun setAppDestination(packageName: String, link: String?) {
        val kept = link?.trim()?.takeIf { it.isNotEmpty() && AppDestinations.accepts(packageName, it) }
        if (link != null && link.isNotBlank() && kept == null) return
        scope.launch {
            store.updatePrefs { p ->
                p.copy(appDestinations = if (kept == null) p.appDestinations - packageName else p.appDestinations + (packageName to kept))
            }
        }
    }

    /** A plain tap on an app: opens it at its default destination, if it has one. */
    fun launchAppAsSet(packageName: String): Long? =
        launchApp(packageName, destination = state.value.prefs.appDestinations[packageName]?.takeUnless { it.isBlank() })

    fun setAppShown(packageName: String, shown: Boolean) {
        scope.launch {
            store.updatePrefs { it.copy(hiddenApps = if (shown) it.hiddenApps - packageName else it.hiddenApps + packageName) }
        }
    }

    fun setTheme(mode: ThemeMode) {
        scope.launch { store.updatePrefs { it.copy(theme = mode) } }
        // Android 12+ keeps this per app across restarts, and it reaches what Compose can't: the
        // launch screen, the system bars and the quick overlay. Set only on a choice, never from
        // state, so a start before prefs load can't flip it and recreate the screen.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(UiModeManager::class.java)?.setApplicationNightMode(
                when (mode) {
                    ThemeMode.SYSTEM -> UiModeManager.MODE_NIGHT_AUTO
                    ThemeMode.LIGHT -> UiModeManager.MODE_NIGHT_NO
                    ThemeMode.DARK -> UiModeManager.MODE_NIGHT_YES
                },
            )
        }
    }

    fun setTrueBlack(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(trueBlack = enabled) } }
    }

    fun setLightPalette(palette: app.beansontoast.tutti.platform.data.LightPalette) {
        scope.launch { store.updatePrefs { it.copy(lightPalette = palette) } }
    }

    fun setDarkPalette(palette: app.beansontoast.tutti.platform.data.DarkPalette) {
        scope.launch { store.updatePrefs { it.copy(darkPalette = palette) } }
    }

    /** Settings › Automatic: pause for calls. The phone permission is asked by the row before this turns on. */
    fun setPauseForCalls(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(pauseForCalls = enabled) } }
    }

    /** Settings › Automatic: sound that follows the hour; the window's start and end in minutes of the day. */
    fun setNightHours(transform: (app.beansontoast.tutti.platform.data.NightHoursPrefs) -> app.beansontoast.tutti.platform.data.NightHoursPrefs) {
        scope.launch { store.updatePrefs { it.copy(nightHours = transform(it.nightHours)) } }
    }

    /**
     * After an automatic resume: the bar from [app.beansontoast.tutti.protocol.auto.ResumeFade]'s low start
     * back up to [target], clamped to the ceiling and never through the guard (it only ever returns
     * to a level the bar was already at). A hand on the volume meanwhile wins: the fade stops at the
     * first level it didn't send itself. Returns whether it ran to the end.
     */
    suspend fun fadeBarBackTo(target: Int): Boolean {
        val ceiling = state.value.volumeCap ?: MAX_VOLUME
        val levels = app.beansontoast.tutti.protocol.auto.ResumeFade.levels(target.coerceAtMost(ceiling))
        if (levels.isEmpty() || !theatre.state.value.connected || state.value.soundOnTv) return false
        var sent: Int? = null
        for (level in levels) {
            val now = overrides.value.volume ?: state.value.volume
            if (sent != null && now != sent) return false
            setOverride { it.copy(volume = level) }
            volumeTarget.trySend(level)
            sent = level
            if (level != levels.last()) delay(app.beansontoast.tutti.protocol.auto.ResumeFade.STEP_MS)
        }
        return true
    }

    /** Power sheet: whether the gentle switch-off timer lowers the bar's volume before turning off. */
    fun setSleepFade(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(sleepFade = enabled) } }
    }

    /** Records (or clears) the pre-fade volume to restore the next time the bar powers on. */
    internal suspend fun rememberSleepRestore(restore: app.beansontoast.tutti.platform.data.SleepVolumeRestore?) {
        store.updatePrefs { it.copy(sleepRestore = restore) }
    }

    /**
     * Restores the bar to [level] after a completed faded switch-off, clamped to any active ceiling
     * and bypassing the high-volume guard (it only ever returns to a level the bar was already at).
     */
    internal fun restoreBarVolume(level: Int) {
        if (!theatre.state.value.connected) return
        val ceiling = state.value.volumeCap ?: MAX_VOLUME
        val target = level.coerceIn(0, ceiling)
        setOverride { it.copy(volume = target) }
        volumeTarget.trySend(target)
    }

    fun setEveningDim(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(eveningDim = enabled) } }
    }

    fun setTraktLink(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(traktLink = enabled) } }
    }

    fun setJustWatchLink(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(justWatchLink = enabled) } }
    }

    fun setImdbLink(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(imdbLink = enabled) } }
    }

    fun setTitleDetails(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(titleDetails = enabled) } }
    }

    /** The Details offer's "No thanks": gone for good, on every synced phone. */
    fun declineTitleDetailsOffer() {
        scope.launch { store.updatePrefs { it.copy(titleDetailsOfferDeclined = true) } }
    }

    fun setCastArtwork(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(castArtwork = enabled) } }
    }

    fun setOnlyFreeServices(enabled: Boolean) {
        scope.launch { store.updatePrefs { it.copy(onlyFreeServices = enabled) } }
    }

    fun setPadMode(mode: PadMode) {
        scope.launch { store.updatePrefs { it.copy(padMode = mode) } }
    }

    // endregion

    /**
     * A pinned TV plane presented [seen] instead of a trusted identity. Records it for the
     * diagnostics (labels only), then: if [seen] is the plane's other trusted identity, returns it
     * so the caller follows it; otherwise leaves a [TrustOffer] that [autoTrust] admits only under
     * the gate, within its window.
     */
    private suspend fun onPinMismatch(
        plane: app.beansontoast.tutti.protocol.net.PinPlane,
        host: String,
        seen: java.security.cert.X509Certificate,
    ): app.beansontoast.tutti.protocol.net.CertificatePin? {
        val seenCert = app.beansontoast.tutti.protocol.net.CertificatePin.of(seen)
        val seenKey = PublicKeyPin.of(seen)
        val trusted = when (plane) {
            app.beansontoast.tutti.protocol.net.PinPlane.REMOTE -> secure.tvRemotePins().map { it.sha256Hex }
            app.beansontoast.tutti.protocol.net.PinPlane.REST -> secure.tvRestKeys().map { it.sha256Hex }
        }
        val sameKey = plane == app.beansontoast.tutti.protocol.net.PinPlane.REMOTE &&
            secure.lastRemoteKeyLabel() == app.beansontoast.tutti.protocol.net.pinLabel(seenKey.sha256Hex)
        val event = app.beansontoast.tutti.protocol.net.PinMismatchEvent(
            atMs = System.currentTimeMillis(),
            plane = plane,
            host = app.beansontoast.tutti.protocol.net.hostLabel(host, stored = store.devices.first().tv?.host == host),
            pinned = trusted.map { app.beansontoast.tutti.protocol.net.pinLabel(it) },
            seenCert = app.beansontoast.tutti.protocol.net.pinLabel(seenCert.sha256Hex),
            seenKey = app.beansontoast.tutti.protocol.net.pinLabel(seenKey.sha256Hex),
            sameKey = sameKey,
        )
        // A REST session retries a refused key every few minutes: one line per change, not per retry.
        val last = secure.pinMismatches().firstOrNull()
        if (last == null || last.admittedVia != null || last.plane != plane || last.seenCert != event.seenCert || last.host != event.host) {
            runCatching { secure.recordPinMismatch(event) }
        }
        pinMismatchList.value = runCatching { secure.pinMismatches() }.getOrDefault(pinMismatchList.value)
        Log.w(TAG, "pin mismatch: ${event.line()}")
        val seenHex = if (plane == app.beansontoast.tutti.protocol.net.PinPlane.REMOTE) seenCert.sha256Hex else seenKey.sha256Hex
        if (plane == app.beansontoast.tutti.protocol.net.PinPlane.REMOTE && app.beansontoast.tutti.protocol.net.TrustedPins.follow(trusted, seenHex) != null) {
            return seenCert
        }
        // A new sighting of the same identity moves its window to now; another identity replaces it.
        val pending = app.beansontoast.tutti.protocol.net.PendingIdentity(plane, host, seenHex, SystemClock.elapsedRealtime())
        trustOffers.update { it + (plane to TrustOffer(pending, event)) }
        autoTrustWatch.start()
        return null
    }

    /**
     * Admits each pending identity the moment [app.beansontoast.tutti.protocol.net.AutoTrust] says so: the
     * other plane online to the same host over its own pinned, matching identity, within the
     * window. Same effect as pairing on that plane alone: the new identity first, the previous one
     * kept as the second, that plane's session restarted ([PlaneRestarts]) and no other; and an
     * entry in the identity changes saying it was admitted automatically and which plane vouched.
     * Runs on one collector, so one admission at a time. No button, no banner (Erwann, 2026-11-11).
     */
    private suspend fun autoTrust(offers: Map<app.beansontoast.tutti.protocol.net.PinPlane, TrustOffer>, current: Links) {
        if (offers.isEmpty()) return
        val now = SystemClock.elapsedRealtime()
        val remote = app.beansontoast.tutti.protocol.net.PlaneState(online = current.tv == Link.ONLINE, host = remoteHost, pinned = true)
        val rest = app.beansontoast.tutti.protocol.net.PlaneState(
            online = current.rest == Link.ONLINE,
            host = tvHostForIcons,
            pinned = braviaTransport?.scheme == "https",
        )
        for ((plane, offer) in offers) {
            val other = offers[plane.other()]?.pending
            when (app.beansontoast.tutti.protocol.net.AutoTrust.decide(offer.pending, now, remote, rest, other)) {
                app.beansontoast.tutti.protocol.net.AutoTrust.Decision.WAIT -> Unit
                app.beansontoast.tutti.protocol.net.AutoTrust.Decision.DROP -> trustOffers.update { if (it[plane] == offer) it - plane else it }
                app.beansontoast.tutti.protocol.net.AutoTrust.Decision.ADMIT -> {
                    // Still the offer we decided on: a pairing may have cleared it meanwhile.
                    if (trustOffers.value[plane] != offer) continue
                    val before = when (plane) {
                        app.beansontoast.tutti.protocol.net.PinPlane.REMOTE -> secure.tvRemotePins().map { it.sha256Hex }
                        app.beansontoast.tutti.protocol.net.PinPlane.REST -> secure.tvRestKeys().map { it.sha256Hex }
                    }
                    when (plane) {
                        app.beansontoast.tutti.protocol.net.PinPlane.REMOTE -> secure.setTvRemotePin(app.beansontoast.tutti.protocol.net.CertificatePin(offer.pending.sha256Hex))
                        app.beansontoast.tutti.protocol.net.PinPlane.REST -> secure.setTvRestPin(PublicKeyPin(offer.pending.sha256Hex))
                    }
                    val admitted = offer.event.copy(
                        atMs = System.currentTimeMillis(),
                        pinned = before.map { app.beansontoast.tutti.protocol.net.pinLabel(it) },
                        admittedVia = plane.other(),
                    )
                    runCatching { secure.recordPinMismatch(admitted) }
                    pinMismatchList.value = runCatching { secure.pinMismatches() }.getOrDefault(pinMismatchList.value)
                    Log.i(TAG, "pin admitted: ${admitted.line()}")
                    AppLog.events.record(EventLog.Kind.CONNECTION, "${plane.wire}: new identity admitted, vouched for by ${plane.other().wire}")
                    trustOffers.update { if (it[plane] == offer) it - plane else it }
                    planeRestarts.restart(plane)
                }
            }
        }
    }

    /** Reads the recorded pin mismatches into [pinMismatches] (Technical details opening). */
    fun loadPinMismatches() {
        scope.launch { pinMismatchList.value = runCatching { secure.pinMismatches() }.getOrDefault(emptyList()) }
    }

    private inline fun <reified T : Throwable> Throwable.causeOf(): T? =
        generateSequence(this) { it.cause }.take(8).filterIsInstance<T>().firstOrNull()

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    companion object {
        private const val TAG = "tutti"
        const val MAX_VOLUME = 100
        /**
         * Brief debounce after the last [release] before pausing all LAN sessions (Honest Pause):
         * absorbs activity recreation (rotation, theme change) without dropping sockets, while
         * closing background sockets cleanly instead of lingering into Android's background firewall
         * or OEM Doze freezes. Background work (sleep timer, auto-pause, quick controls, active
         * wake, [app.beansontoast.tutti.keepalive.KeepAliveService]) holds its own [retain] lease for as long as it runs.
         */
        private const val PAUSE_DEBOUNCE_MS = 2_000L
        private const val MIN_BACKOFF_MS = 1_000L
        private const val MAX_BACKOFF_MS = 30_000L

        /** How often a launch holding for IP control wakes its loop out of backoff ([awaitRest]). */
        private const val REST_KICK_MS = 700L
        private const val READY_TIMEOUT_MS = 8_000L

        /** How long one mDNS browse listens before the candidates are probed. */
        private const val REDISCOVERY_WINDOW_MS = 6_000L

        /** One identity probe of a candidate address (TLS handshake, or one REST call). */
        private const val PROBE_TIMEOUT_MS = 5_000L
        private const val POLL_BAR_MS = 20_000L
        private const val REASK_EVERY_POLLS = 3
        private const val OVERRIDE_MS = 2_500L
        private const val PERSIST_VOLUME_MS = 1_000L
        /** How long Power waits for a sleeping device: a TV woken by a magic packet needs a few seconds for its network. */
        private const val WAKE_TIMEOUT_MS = 12_000L
        private const val WAKE_RETRY_MS = 1_500L
        private const val WOL_SENDS = 3
        private const val WOL_RESEND_MS = 2_000L
        private const val POWER_KNOWN_MS = 2_000L

        /** After a magic packet: how long a TV that answered "off" gets to light up before a Power key. */
        private const val WAKE_LIT_MS = 2_000L
        private const val VOLUME_SEND_INTERVAL_MS = 60L
        private const val WAKE_SETTLE_MS = 1_500L

        /** The wake's own timeout and the TV's power report after it: past this a woken key is dropped. */
        private const val WAKE_KEY_MS = WAKE_TIMEOUT_MS + POWER_KNOWN_MS + WAKE_LIT_MS
        private const val WAKE_KEY_SETTLE_MS = 500L

        /** How long the TV must have been on before the "Resume" point is forgotten. */
        private const val RESUME_DROP_MS = 60_000L
        private const val MAX_MACRO_WAIT_MS = 30_000L
        private const val SECRET_ACK_TIMEOUT_MS = 12_000L
        private const val MAX_TV_VOLUME_STEPS = 5

        /** The furthest one change walks the TV's volume by keys, when IP control can't set it outright. */
        private const val MAX_TV_WALK = 25

        /** After a sign that the sound moved, the TV is asked at once and again this much later. */
        private const val SOUND_MOVED_MS = 2_500L
        private const val SOUND_LOG_MS = 1_500L

        /** After a change of output: how soon, and how often, it is read back before being called refused. */
        private const val OUTPUT_SETTLE_MS = 600L
        private const val OUTPUT_READS = 3
        private const val BAR_QUIET_MS = 1_000L
        private const val BAR_WATCH_MS = 3_000L
        private const val SILENT_BAR_RETRY_MS = 60_000L

        /** Keys that commonly start, pause, or switch playback: nudge Cast instead of waiting 15 s. */
        private val CAST_NUDGE_KEYS = setOf(
            V2Key.DPAD_CENTER,
            V2Key.ENTER,
            V2Key.NUMPAD_ENTER,
            V2Key.MEDIA_PLAY_PAUSE,
            V2Key.MEDIA_PLAY,
            V2Key.MEDIA_PAUSE,
            V2Key.MEDIA_NEXT,
            V2Key.MEDIA_PREVIOUS,
            V2Key.MEDIA_FAST_FORWARD,
            V2Key.MEDIA_REWIND,
        )
    }
}

/** The cache file for a package's icon: the package name itself, or null for anything that is not one. */
internal fun iconFileName(packageName: String): String? =
    packageName.takeIf { Regex("[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+").matches(it) }

/**
 * The controller scope's last resort: a coroutine that throws is logged (scrubbed) instead of
 * killing the process. Each loop still handles its own failures; this is for the ones nobody
 * foresaw.
 */
internal fun loggingHandler(log: (String) -> Unit): CoroutineExceptionHandler = CoroutineExceptionHandler { _, error ->
    val text = runCatching { Redact.text(error.stackTraceToString()) }.getOrDefault(error.javaClass.name)
    runCatching { log("uncaught in the controller scope: $text") }
}

/** The power saving value that turns the picture off ([on]) or back on. `off` also clears a `low`/`high` saving. */
internal fun pictureOffMode(on: Boolean): String = if (on) "pictureOff" else "off"
