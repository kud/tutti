package app.beansontoast.tutti.controller

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorManager
import android.os.SystemClock
import android.util.Log
import dagger.hilt.android.qualifiers.ApplicationContext
import app.beansontoast.tutti.platform.bluetooth.HidLink
import app.beansontoast.tutti.platform.bluetooth.HidPhase
import app.beansontoast.tutti.platform.bluetooth.HidState
import app.beansontoast.tutti.platform.data.TuttiStore
import app.beansontoast.tutti.platform.security.SecureStore
import app.beansontoast.tutti.protocol.atv.HoldLease
import app.beansontoast.tutti.protocol.atv.KeyHold
import app.beansontoast.tutti.protocol.devices.ComputerOs
import app.beansontoast.tutti.protocol.devices.Device
import app.beansontoast.tutti.protocol.devices.DeviceKind
import app.beansontoast.tutti.protocol.devices.DeviceLink
import app.beansontoast.tutti.protocol.devices.DeviceList
import app.beansontoast.tutti.protocol.devices.DeviceMigration
import app.beansontoast.tutti.protocol.devices.ForegroundLog
import app.beansontoast.tutti.protocol.devices.HoldPlan
import app.beansontoast.tutti.protocol.devices.KeyAvailability
import app.beansontoast.tutti.protocol.devices.KeyRoute
import app.beansontoast.tutti.protocol.devices.ShownOn
import app.beansontoast.tutti.protocol.devices.TargetChoice
import app.beansontoast.tutti.protocol.devices.Targeting
import app.beansontoast.tutti.protocol.hid.HidAction
import app.beansontoast.tutti.protocol.hid.HidRoute
import app.beansontoast.tutti.protocol.hid.KeyLayout
import app.beansontoast.tutti.protocol.hid.KeyStroke
import app.beansontoast.tutti.protocol.hid.MouseStep
import app.beansontoast.tutti.protocol.hid.RemoteLink
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** How a device is reached right now, for the sheet's "link in words". */
enum class DeviceVia { GOOGLE_TV, SONY_IP, BLUETOOTH, NETWORK, NONE }

/** One device as the remote shows it. */
/** [hdmiInput]: the TV input a computer is shown on (a Sony uri), when known. */
data class TargetDevice(val id: String, val name: String, val kind: DeviceKind, val via: DeviceVia, val hdmiInput: String? = null)

/**
 * The remote's target, for the UI (stage 1: one TV, one bar, any number of computers). Keys ask
 * [route]/[availability]; the chip reads [target]; the sheet lists [present].
 */
data class TargetState(
    /** Every configured device the remote can target (never the bar). */
    val devices: List<TargetDevice> = emptyList(),
    /**
     * Devices present now, for the sheet. Stage 1 has no presence yet (Bonjour, inputs: stage 2),
     * so this is [devices]; the sheet shows only when it holds more than one.
     */
    val present: List<TargetDevice> = emptyList(),
    val target: TargetDevice? = null,
    /** The target was chosen by hand; it holds until the TV's input changes. */
    val manual: Boolean = false,
    /** The computer the TV is showing on its input right now, for the now-showing card's « Contrôler <nom> ». */
    val computerOnInput: TargetDevice? = null,
    val tvLanUp: Boolean = false,
    /** True when the TV has a Bluetooth pairing and can switch to keyboard/mouse mode. */
    val tvHasBluetooth: Boolean = false,
    /** True when the user explicitly switched the TV target to Bluetooth (keyboard & mouse). */
    val tvBluetoothMode: Boolean = false,
    val hidPhase: HidPhase = HidPhase.STOPPED,
    /** The device the HID connection is up with, if any. */
    val hidConnectedTo: String? = null,
    /** The device the HID connection is currently connecting to, if any. */
    val hidConnectingTo: String? = null,
    /** Bluetooth addresses the phone is bonded with, as the HID link lists them (empty while it is stopped). */
    val hidBonded: Set<String> = emptySet(),
    /** The link the target's own keys (D-pad, OK, Back) use right now. */
    val link: RemoteLink = RemoteLink.NONE,
    /** Pointer mode can work: Bluetooth up to the target and a gyroscope in the phone. */
    val gyroPossible: Boolean = false,
    val hasGyroscope: Boolean = false,
    /** Typing layout for the target over Bluetooth; null for the TV on its LAN (Remote v2 IME). */
    val layout: KeyLayout? = null,
    /** TV or bar not configured yet: Settings › Devices offers to set them up. */
    val missing: Set<DeviceKind> = emptySet(),
    internal val list: DeviceList = DeviceList(),
) {
    private val targetDevice: Device? get() = target?.let { list[it.id] }
    private val effectiveTvLanUp: Boolean get() = tvLanUp && !tvBluetoothMode

    fun route(v2Key: Int): KeyRoute =
        Targeting.route(v2Key, targetDevice, effectiveTvLanUp, hidConnectedTo != null && hidConnectedTo == target?.id)

    fun availability(v2Key: Int): KeyAvailability = route(v2Key).availability
}

/**
 * Who the remote talks to, and how. Stays out of [TuttiController], which keeps the TV and bar
 * engine: this class only routes, through [HidLink] for Bluetooth and [TuttiController] for the TV.
 *
 * The HID role is held only while tutti is in the foreground and the remote is in front, and only
 * when [Targeting.hidHost] names a device; it is released the moment either stops. Never in the
 * background.
 */
@Singleton
class TargetController @Inject constructor(
    @ApplicationContext context: Context,
    private val controller: TuttiController,
    private val store: TuttiStore,
    private val secure: SecureStore,
    private val hid: HidLink,
) {
    private val scope = controller.scope
    private val choice = MutableStateFlow(TargetChoice())
    private val lastComputer = MutableStateFlow<String?>(null)
    private val remoteShown = MutableStateFlow(false)
    private val appForeground = MutableStateFlow(false)
    /** Set when the user explicitly disconnects Bluetooth; cleared when picking a Bluetooth target again. */
    private val bluetoothPaused = MutableStateFlow(false)
    /** Set when the user explicitly switches the TV to Bluetooth keyboard/mouse mode while LAN is up. */
    private val tvBluetoothMode = MutableStateFlow(false)
    private val hasGyroscope = context.getSystemService(SensorManager::class.java)?.getDefaultSensor(Sensor.TYPE_GYROSCOPE) != null

    private val _foreground = MutableStateFlow(ForegroundLog())

    /** AirPlay diagnostic: the TV's recent foreground packages (no personal data), for one mirror test. */
    val foregroundLog: StateFlow<ForegroundLog> = _foreground.asStateFlow()

    private val tvView = controller.state
        .map { Triple(it.tv.input, it.links.tv == Link.ONLINE, it.remote.currentApp) }
        .distinctUntilChanged()

    val state: StateFlow<TargetState> = combine(store.deviceList, tvView, choice, hid.state, tvBluetoothMode) { list, (input, lanUp, _), c, h, tvBt ->
        build(list, input, lanUp, c, h, tvBt)
    }.stateIn(scope, SharingStarted.Eagerly, TargetState())

    init {
        scope.launch {
            store.migrateDevices()
            secure.migrate()
        }
        // The TV's Bluetooth link never points at a computer (a version-1 leftover); checked again
        // whenever the bonded hosts are read, since only they say which address is a computer.
        scope.launch {
            val computers = hid.state.map { s -> s.bonded.filter { it.isComputer }.mapTo(mutableSetOf()) { it.address } }.distinctUntilChanged()
            combine(store.deviceList, computers) { list, macs -> list to macs }.collect { (list, macs) ->
                if (DeviceMigration.withoutStrayTvBluetooth(list, macs) != list) {
                    Log.i(TAG, "dropped a tv bluetooth link that was a computer")
                    store.updateDeviceList { DeviceMigration.withoutStrayTvBluetooth(it, macs) }
                }
            }
        }
        scope.launch {
            tvView.collect { (_, _, app) -> _foreground.update { it.seen(app, System.currentTimeMillis()) } }
        }
        scope.launch {
            state.collect { s -> if (s.target?.kind == DeviceKind.COMPUTER) lastComputer.value = s.target.id }
        }
        // Scenes read and set the target (SceneKey.TARGET) through the controller, which can't see this class.
        scope.launch {
            state.map { it.target?.id }.distinctUntilChanged().collect { controller.reportTarget(it) }
        }
        scope.launch {
            controller.sceneTargets.collect { setTarget(it) }
        }
        // The one HID connection follows Targeting.hidHost, only while the remote is in front and not paused.
        scope.launch {
            combine(state, remoteShown, appForeground, lastComputer, bluetoothPaused) { s, shown, fg, last, paused ->
                if (!shown || !fg || paused) {
                    null
                } else {
                    val effectiveLanUp = s.tvLanUp && !s.tvBluetoothMode
                    Targeting.hidHost(s.list, s.target?.let { s.list[it.id] }, effectiveLanUp, last)?.bluetooth?.address ?: ""
                }
            }.distinctUntilChanged().collect { address ->
                when (address) {
                    null, "" -> hid.release(HOLDER)
                    else -> {
                        hid.acquire(HOLDER)
                        hid.hold(address)
                    }
                }
            }
        }
    }

    private fun build(list: DeviceList, input: String?, lanUp: Boolean, c: TargetChoice, h: HidState, tvBt: Boolean): TargetState {
        val connected = h.host?.address?.takeIf { h.phase == HidPhase.CONNECTED }
        val connectedTo = list.devices.firstOrNull { connected != null && it.bluetooth?.address == connected }?.id
        val connecting = h.host?.address?.takeIf { h.phase == HidPhase.CONNECTING || h.phase == HidPhase.REGISTERING }
        val connectingTo = list.devices.firstOrNull { connecting != null && it.bluetooth?.address == connecting }?.id
        val tvHasBt = list.tv?.bluetooth != null
        val target = Targeting.current(c, input, list)
        val tvBtActive = tvBt && tvHasBt && target?.kind == DeviceKind.TV
        val effectiveLanUp = lanUp && !tvBtActive
        fun view(d: Device): TargetDevice = TargetDevice(d.id, d.name, d.kind, via(d, effectiveLanUp, connectedTo), d.shownOn?.hdmiInput)
        val link = when {
            target == null -> RemoteLink.NONE
            else -> HidRoute.link(target.kind.hidTarget ?: return@build TargetState(list = list), effectiveLanUp, connectedTo == target.id)
        }
        val targets = Targeting.targets(list).map(::view)
        return TargetState(
            devices = targets,
            present = targets,
            target = target?.let(::view),
            manual = c.manual != null && target?.id == c.manual,
            computerOnInput = Targeting.computerOnInput(input, list)?.let(::view),
            tvLanUp = lanUp,
            tvHasBluetooth = tvHasBt,
            tvBluetoothMode = tvBtActive,
            hidPhase = h.phase,
            hidConnectedTo = connectedTo,
            hidConnectingTo = connectingTo,
            hidBonded = h.bonded.mapTo(mutableSetOf()) { it.address },
            link = link,
            gyroPossible = HidRoute.gyroPossible(link, hasGyroscope),
            hasGyroscope = hasGyroscope,
            layout = if (link == RemoteLink.BLUETOOTH) target?.layout() else null,
            missing = setOfNotNull(DeviceKind.TV.takeIf { list.tv == null }, DeviceKind.SOUNDBAR.takeIf { list.bar == null }),
            list = list,
        )
    }

    private fun via(d: Device, lanUp: Boolean, connectedTo: String?): DeviceVia = when {
        d.kind == DeviceKind.SOUNDBAR -> DeviceVia.NETWORK
        d.kind == DeviceKind.TV && lanUp -> DeviceVia.GOOGLE_TV
        connectedTo == d.id -> DeviceVia.BLUETOOTH
        else -> DeviceVia.NONE
    }

    // region remote

    /** The remote is on screen (true) or not. With [appForeground], decides whether HID is held. */
    fun remoteShown(shown: Boolean) {
        remoteShown.value = shown
    }

    /** tutti came to the foreground or left it (MainActivity onStart/onStop). */
    fun appForeground(foreground: Boolean) {
        appForeground.value = foreground
    }

    /**
     * "Show on the TV": wake the TV if it sleeps, switch to the computer's input, then point the
     * remote at it. The target is set after the switch, since a choice made before it would be
     * dropped by the input change it holds against.
     */
    fun showOnTv(id: String) {
        val input = state.value.devices.firstOrNull { it.id == id }?.hdmiInput ?: return
        scope.launch { if (controller.showOnTv(input)) setTarget(id) }
    }

    /** The starter scene for a computer just added with its input, under [name] in the phone's language. */
    fun addComputerScene(computerId: String, name: String, input: String) =
        controller.saveScene(app.beansontoast.tutti.protocol.scenes.StarterScenes.computerOnTv(computerId, name, input))

    /** A hand-picked target, holding until the TV's input changes. Null goes back to following the TV. */
    fun setTarget(id: String?) {
        tvBluetoothMode.value = false
        choice.value = if (id == null) TargetChoice() else TargetChoice(id, controller.state.value.tv.input)
        val device = id?.let { state.value.list[it] }
        val btAddr = device?.bluetooth?.address
        if (btAddr != null && (device.kind == DeviceKind.COMPUTER || !state.value.tvLanUp)) {
            bluetoothPaused.value = false
            if (remoteShown.value && appForeground.value) {
                hid.acquire(HOLDER)
                hid.retry(btAddr)
            }
        }
    }

    /** Switches the TV target to Bluetooth (keyboard & mouse) even while the TV's LAN is online. */
    fun setTvBluetoothMode(enabled: Boolean) {
        val tv = state.value.list.tv ?: return
        val btAddr = tv.bluetooth?.address
        if (enabled && btAddr != null) {
            choice.value = TargetChoice(tv.id, controller.state.value.tv.input)
            tvBluetoothMode.value = true
            bluetoothPaused.value = false
            if (remoteShown.value && appForeground.value) {
                hid.acquire(HOLDER)
                hid.retry(btAddr)
            }
        } else {
            tvBluetoothMode.value = false
        }
    }

    /** Retries the Bluetooth HID connection for the active Bluetooth host right away. */
    fun reconnectBluetooth() {
        val s = state.value
        val effectiveLanUp = s.tvLanUp && !s.tvBluetoothMode
        val host = Targeting.hidHost(s.list, s.target?.let { s.list[it.id] }, effectiveLanUp, lastComputer.value) ?: return
        val addr = host.bluetooth?.address ?: return
        bluetoothPaused.value = false
        if (remoteShown.value && appForeground.value) {
            hid.acquire(HOLDER)
            hid.retry(addr)
        }
    }

    /**
     * Disconnects Bluetooth HID and releases the role until the user picks a Bluetooth target
     * again. If [id] is currently targeted and a TV exists, returns the remote to the TV over LAN.
     */
    fun disconnectBluetooth(id: String? = null) {
        tvBluetoothMode.value = false
        bluetoothPaused.value = true
        hid.disconnect()
        hid.release(HOLDER)
        val s = state.value
        val tvId = s.list.tv?.id
        if (tvId != null && (id == null || s.target?.id == id || id == TV_BLUETOOTH_ROW_ID) && s.target?.id != tvId) {
            choice.value = TargetChoice(tvId, controller.state.value.tv.input)
        }
    }

    /** Connects to an already-bonded Bluetooth host from Settings (e.g. pairing the TV in one tap). */
    fun connectHost(address: String) {
        bluetoothPaused.value = false
        hid.acquire(SETTINGS)
        hid.retry(address)
    }

    /**
     * Sends one remote key where it belongs, and returns the route so the UI can bump a key that
     * went nowhere and say why. TV-meaning keys go to the TV over its LAN whatever the target.
     */
    fun key(v2Key: Int): KeyRoute {
        val route = state.value.route(v2Key)
        if (route.availability != KeyAvailability.AVAILABLE) return route
        when (route.link) {
            RemoteLink.LAN -> controller.key(v2Key)
            RemoteLink.BLUETOOTH -> when (val action = route.action) {
                is HidAction.Key -> hid.type(listOf(action.stroke))
                is HidAction.Consumer -> hid.consumer(action.usage)
                null -> Unit
            }
            RemoteLink.NONE -> Unit
        }
        return route
    }

    /** How [v2Key] would be held right now ([Targeting.hold]), so the pad knows whether to repeat it itself. */
    fun holdPlan(v2Key: Int): HoldPlan = Targeting.hold(state.value.route(v2Key))

    /**
     * OK or an arrow held on the pad, wherever it belongs ([Targeting.hold]): the TV on its LAN
     * holds the remote key, the TV over Bluetooth holds the keyboard report, a computer gets one
     * plain press. [minHoldMs] and [leaseMs] as in [TuttiController.holdKey]. Returns the route, so
     * the UI bumps a hold that went nowhere as it does a tap.
     */
    fun holdKey(v2Key: Int, minHoldMs: Long = KeyHold.MIN_HOLD_MS, leaseMs: Long = KeyHold.MAX_HOLD_MS): KeyRoute {
        val route = state.value.route(v2Key)
        when (Targeting.hold(route)) {
            HoldPlan.REMOTE -> {
                heldOn = HoldPlan.REMOTE
                controller.holdKey(v2Key, minHoldMs, leaseMs)
            }
            HoldPlan.HID -> {
                val stroke = (route.action as HidAction.Key).stroke
                heldOn = HoldPlan.HID
                scope.launch(start = CoroutineStart.UNDISPATCHED) { hidOrder.withLock { hidHoldNow(stroke, minHoldMs, leaseMs) } }
            }
            HoldPlan.PLAIN -> key(v2Key)
            HoldPlan.NONE -> Unit
        }
        return route
    }

    /** The finger is still there: re-arm whichever hold it keeps. */
    fun renewHold() {
        when (heldOn) {
            HoldPlan.REMOTE -> controller.renewHold()
            HoldPlan.HID -> hidHeld?.lease?.renew(SystemClock.uptimeMillis())
            else -> Unit
        }
    }

    /** The finger left: whatever [holdKey] put down comes up. */
    fun releaseKey() {
        when (heldOn) {
            HoldPlan.REMOTE -> controller.releaseKey()
            HoldPlan.HID -> scope.launch(start = CoroutineStart.UNDISPATCHED) { hidOrder.withLock { hidReleaseNow() } }
            else -> Unit
        }
        heldOn = null
    }

    private var heldOn: HoldPlan? = null
    private val hidOrder = Mutex()

    private class HidHeld(val since: Long, val minHoldMs: Long, val lease: HoldLease)

    @Volatile
    private var hidHeld: HidHeld? = null
    private var hidCap: Job? = null

    private suspend fun hidHoldNow(stroke: KeyStroke, minHoldMs: Long, leaseMs: Long) {
        hidReleaseNow()
        hid.press(stroke)
        val now = SystemClock.uptimeMillis()
        val held = HidHeld(now, minHoldMs, HoldLease(leaseMs, now))
        hidHeld = held
        hidCap = scope.launch {
            while (true) {
                val wait = held.lease.remaining(SystemClock.uptimeMillis())
                if (wait <= 0L) break
                delay(wait)
            }
            hidOrder.withLock {
                if (hidHeld === held) {
                    hidCap = null
                    hidReleaseNow()
                }
            }
        }
    }

    private suspend fun hidReleaseNow() {
        val held = hidHeld ?: return
        hidHeld = null
        hidCap?.cancel()
        hidCap = null
        delay(KeyHold.releaseDelay(held.since, SystemClock.uptimeMillis(), held.minHoldMs))
        hid.releaseKeys()
    }

    private var typed = ""

    /** The phone keyboard opened on an empty field: forget what was typed before. */
    fun textReset() {
        typed = ""
    }

    /**
     * The phone field's whole text, on every change. Over the LAN the TV gets it as is; over
     * Bluetooth it becomes erases and keystrokes in the target's layout. Returns the characters
     * the layout can't type (said, never guessed).
     */
    fun text(text: String): Set<Char> {
        val s = state.value
        val layout = s.layout
        if (layout == null) {
            typed = text
            return controller.text(text).toSet()
        }
        val edit = Targeting.textEdit(typed, text, layout)
        typed = text
        if (edit.strokes.isNotEmpty()) hid.type(edit.strokes)
        return edit.unsupported
    }

    private val hidLive: Boolean get() = state.value.link == RemoteLink.BLUETOOTH

    /** Pointer and touchpad motion, to the target over Bluetooth. */
    fun move(steps: List<MouseStep>, buttons: Int = 0) {
        if (hidLive) hid.move(steps, buttons)
    }

    /** Scroll strip: positive is up, as HID's wheel. */
    fun scroll(wheel: Int) {
        if (hidLive && wheel != 0) hid.move(listOf(MouseStep(0, 0, wheel)))
    }

    /** [button]: 1 left, 2 right, 4 middle (HID bits). */
    fun click(button: Int) {
        if (hidLive) hid.click(button)
    }

    /** Holds or releases mouse buttons ([app.beansontoast.tutti.protocol.hid.MouseButton]) for press-and-drag. */
    fun setMouseButtons(buttons: Int) {
        if (hidLive) hid.setMouseButtons(buttons)
    }

    // endregion

    // region settings › devices

    /** Bonded Bluetooth hosts that look like computers, for "add a computer" (needs the role held to refresh). */
    val bonded: StateFlow<List<app.beansontoast.tutti.platform.bluetooth.HidHost>> =
        hid.state.map { s -> s.bonded.filter { it.isComputer || !it.isTv } }.stateIn(scope, SharingStarted.Eagerly, emptyList())

    /**
     * Adds a computer and returns its id. [hdmiInput]: the TV input it is shown on (a Sony uri), if
     * any; AirPlay is offered for a computer only. The layout starts at the system's default.
     */
    suspend fun addComputer(name: String, address: String, os: ComputerOs, hdmiInput: String?): String {
        val id = "computer-" + UUID.randomUUID().toString().take(8)
        store.updateDeviceList {
            it.put(Device(id, name, DeviceKind.COMPUTER, listOf(DeviceLink.Bluetooth(address, os.defaultLayout.name)), ShownOn(hdmiInput, airplay = os.airplay), os))
        }
        return id
    }

    suspend fun setComputerInput(id: String, hdmiInput: String?) =
        store.updateDeviceList { list -> list.update(id) { it.copy(shownOn = (it.shownOn ?: ShownOn()).copy(hdmiInput = hdmiInput)) } }

    suspend fun setLayout(id: String, layout: KeyLayout) = store.updateDeviceList { list ->
        list.update(id) { d -> d.bluetooth?.let { d.withLink(it.copy(layout = layout.name)) } ?: d }
    }

    suspend fun rename(id: String, name: String) = store.updateDeviceList { list -> list.update(id) { it.copy(name = name.trim().ifEmpty { it.name }) } }

    /** "Pair again": point the HID connection at this device now (the role held by Settings meanwhile). */
    fun pairAgain(id: String) {
        val address = state.value.list[id]?.bluetooth?.address ?: return
        bluetoothPaused.value = false
        hid.acquire(SETTINGS)
        hid.retry(address)
    }

    /** Settings › Devices left: give the role back unless the remote holds it. */
    fun settingsLeft() = hid.release(SETTINGS)

    /** Settings › Devices opened: hold the role so bonded hosts can be listed and paired. */
    fun settingsShown() = hid.acquire(SETTINGS)

    /**
     * After a Bluetooth permission dialog answers: the grant can bring the local-network permission
     * with it (same NEARBY_DEVICES group), and only [TuttiController] can wake its loops for that.
     */
    fun onBluetoothPermissionResult() = controller.onLanPermissionGranted()

    /**
     * The TV row's Bluetooth pairing step opened: hold the role with no host asked for, so the TV
     * can connect from its side (Remotes & accessories) and nothing else is dialled meanwhile.
     */
    fun tvPairingShown() {
        hid.acquire(SETTINGS)
        hid.hold(null)
    }

    /**
     * A host connected during the pairing step becomes the TV's Bluetooth link, keeping its layout;
     * never a computer (one added here, or one the phone reports as such). Returns whether it took.
     */
    suspend fun linkTvBluetooth(host: app.beansontoast.tutti.platform.bluetooth.HidHost): Boolean {
        val list = state.value.list
        val tv = list.tv ?: return false
        val computer = host.isComputer || list.devices.any { it.kind == DeviceKind.COMPUTER && it.bluetooth?.address == host.address }
        if (computer || tv.bluetooth?.address == host.address) return false
        store.updateDeviceList { l -> l.update(tv.id) { it.withLink(DeviceLink.Bluetooth(host.address, it.bluetooth?.layout)) } }
        return true
    }

    /** "Oublier" on the TV's Bluetooth: the link only. Removing the pairing itself is Android's. */
    suspend fun forgetTvBluetooth() {
        val tv = state.value.list.tv ?: return
        if (state.value.hidConnectedTo == tv.id) hid.disconnect()
        store.updateDeviceList { l -> l.update(tv.id) { it.withoutLink<DeviceLink.Bluetooth>() } }
    }

    /** "Forget": the device, its secrets, and the HID connection if it was the one. */
    suspend fun forget(id: String) {
        val kind = state.value.list[id]?.kind
        if (state.value.hidConnectedTo == id) hid.disconnect()
        if (choice.value.manual == id) choice.value = TargetChoice()
        store.updateDeviceList { it.remove(id) }
        secure.forgetDevice(id)
        Log.i(TAG, "forgot a ${kind ?: "device"}")
    }

    // endregion

    internal companion object {
        const val TAG = "tutti-target"
        const val HOLDER = "remote"
        const val SETTINGS = "settings-devices"
        const val TV_BLUETOOTH_ROW_ID = "tv-bluetooth"
    }
}
