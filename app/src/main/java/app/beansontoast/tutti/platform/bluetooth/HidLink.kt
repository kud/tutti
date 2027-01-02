package app.beansontoast.tutti.platform.bluetooth

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import app.beansontoast.tutti.protocol.hid.ConsumerUsage
import app.beansontoast.tutti.protocol.hid.HidDescriptor
import app.beansontoast.tutti.protocol.hid.HidReports
import app.beansontoast.tutti.protocol.hid.KeyStroke
import app.beansontoast.tutti.protocol.hid.MouseStep
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.Executors
import javax.inject.Inject
import javax.inject.Singleton

/** Whether this phone lets an app act as a Bluetooth keyboard and mouse at all. */
enum class HidSupport { UNKNOWN, SUPPORTED, UNSUPPORTED }

/** Where the link stands. One meaning each, so the screen can give every state a way forward. */
enum class HidPhase {
    /** Not registered: the Bluetooth screen isn't open. */
    STOPPED,
    NEEDS_PERMISSION,
    BLUETOOTH_OFF,
    REGISTERING,

    /** Android refused the registration: another app holds the keyboard-and-mouse role. */
    BUSY,

    /** Registered, no TV connected: pair from the TV, or reconnect a known one. */
    READY,
    CONNECTING,
    CONNECTED,
}

data class HidHost(val address: String, val name: String, val isTv: Boolean, val isComputer: Boolean = false)

data class HidState(
    val support: HidSupport = HidSupport.UNKNOWN,
    val phase: HidPhase = HidPhase.STOPPED,
    /** The host connected, or the one being connected to. */
    val host: HidHost? = null,
    val bonded: List<HidHost> = emptyList(),
)

/**
 * The phone as a Bluetooth keyboard and mouse for the TV or a computer, through Android's
 * `BluetoothHidDevice` profile (API 28+). Reports are built in `:protocol` (`HidReports`); this
 * class only registers, connects and sends.
 *
 * Android lets one app at a time hold the HID device role, so tutti registers only while someone
 * needs it ([acquire]: the remote in front, a pairing step in Settings) and unregisters when the
 * last one lets go: never in the background, and no foreground service keeps it. A refusal reads
 * [HidPhase.BUSY]. It connects only to the host it is told to [hold] (a device's own Bluetooth
 * link); it never falls back to whatever connected last, which once put a Mac under the TV.
 */
@Singleton
@SuppressLint("MissingPermission") // Every call that needs BLUETOOTH_CONNECT is behind hasConnect().
class HidLink @Inject constructor(@ApplicationContext private val context: Context) {
    private val _state = MutableStateFlow(HidState())
    val state: StateFlow<HidState> = _state.asStateFlow()

    private val adapter: BluetoothAdapter? = context.getSystemService(BluetoothManager::class.java)?.adapter
    private val main = Handler(Looper.getMainLooper())
    private val sends = Executors.newSingleThreadExecutor { Thread(it, "tutti-hid") }

    private var proxy: BluetoothHidDevice? = null
    @Volatile private var appRegistered = false
    @Volatile private var wanted = false
    @Volatile private var connected: BluetoothDevice? = null

    /** Who wants the role now: the remote in front, a pairing step in Settings. Registered while any does. */
    private val holders = mutableSetOf<String>()

    /** The host the remote wants connected ([hold]); null waits for a host to connect on its own. */
    @Volatile private var desired: String? = null

    /** Suppresses automatic retries after an explicit [disconnect] until [hold] or [retry]. */
    @Volatile private var manualDisconnect = false

    private var retryAttempts = 0
    private var receiverRegistered = false
    private var retryTask: Runnable? = null
    private var connectTimeoutTask: Runnable? = null

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            if (intent?.action != BluetoothAdapter.ACTION_STATE_CHANGED) return
            when (intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)) {
                BluetoothAdapter.STATE_ON -> if (wanted) register()
                BluetoothAdapter.STATE_TURNING_OFF, BluetoothAdapter.STATE_OFF -> {
                    cancelTimers()
                    proxy = null
                    appRegistered = false
                    connected = null
                    if (wanted) _state.update { it.copy(phase = HidPhase.BLUETOOTH_OFF, host = null) }
                }
            }
        }
    }

    init {
        if (adapter == null || !context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH)) {
            _state.update { it.copy(support = HidSupport.UNSUPPORTED) }
        }
    }

    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(Manifest.permission.BLUETOOTH_CONNECT, Manifest.permission.BLUETOOTH_ADVERTISE)
        } else {
            emptyArray()
        }

    fun hasConnect(): Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
        context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    /**
     * Asks for the profile proxy and lets it go again, to learn whether the ROM offers the HID
     * device role. Some ROMs never answer; after [PROBE_MS] that counts as unsupported.
     */
    fun probe() {
        val adapter = adapter ?: return
        if (_state.value.support != HidSupport.UNKNOWN || proxy != null) return
        val asked = adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
            override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
                _state.update { it.copy(support = HidSupport.SUPPORTED) }
                if (proxy == null) adapter.closeProfileProxy(BluetoothProfile.HID_DEVICE, p)
            }

            override fun onServiceDisconnected(profile: Int) = Unit
        }, BluetoothProfile.HID_DEVICE)
        if (!asked) {
            _state.update { it.copy(support = HidSupport.UNSUPPORTED) }
            return
        }
        main.postDelayed({
            if (_state.value.support == HidSupport.UNKNOWN) _state.update { it.copy(support = HidSupport.UNSUPPORTED) }
        }, PROBE_MS)
    }

    /** [tag] wants the HID role (the remote in front, the Bluetooth screen). */
    @Synchronized
    fun acquire(tag: String) {
        holders += tag
        watchAdapter(true)
        register()
    }

    /** [tag] no longer needs it; the role is given back once nobody does. Never kept in the background. */
    @Synchronized
    fun release(tag: String) {
        holders -= tag
        if (holders.isEmpty()) {
            watchAdapter(false)
            unregister()
        }
    }

    /**
     * Points the one HID connection at [address] (a device's Bluetooth link): disconnects the
     * current host first, then connects, since Android keeps one host at a time. Null keeps what
     * is connected. Effective only while the role is held.
     */
    fun hold(address: String?) {
        val changed = desired != address
        desired = address
        if (address != null) {
            manualDisconnect = false
            if (changed) retryAttempts = 0
        }
        cancelRetry()
        val current = connected
        when {
            address == null -> Unit
            proxy == null -> if (wanted) register()
            !appRegistered -> Unit // onAppStatusChanged(registered = true) will connect to [desired].
            current?.address == address -> Unit
            current != null -> disconnect(explicit = false) // onConnectionStateChanged reconnects to [desired].
            _state.value.phase == HidPhase.CONNECTING && _state.value.host?.address == address -> Unit
            else -> reconnect(address)
        }
    }

    /**
     * Forces a fresh connection attempt to [address] (or the current [desired] host), even if
     * the same host previously failed to connect.
     */
    fun retry(address: String? = desired) {
        if (address == null) return
        desired = address
        manualDisconnect = false
        retryAttempts = 0
        cancelTimers()
        val current = connected
        when {
            !wanted -> Unit
            proxy == null -> register()
            !appRegistered -> Unit
            current?.address == address -> Unit
            current != null -> disconnect(explicit = false)
            else -> reconnect(address)
        }
    }

    private fun watchAdapter(on: Boolean) {
        if (on && !receiverRegistered) {
            runCatching {
                ContextCompat.registerReceiver(
                    context,
                    adapterReceiver,
                    IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
                    ContextCompat.RECEIVER_NOT_EXPORTED,
                )
                receiverRegistered = true
            }
        } else if (!on && receiverRegistered) {
            runCatching { context.unregisterReceiver(adapterReceiver) }
            receiverRegistered = false
        }
    }

    private fun register() {
        wanted = true
        val adapter = adapter ?: return
        if (!hasConnect()) return _state.update { it.copy(phase = HidPhase.NEEDS_PERMISSION) }
        refreshBonded()
        if (!adapter.isEnabled) return _state.update { it.copy(phase = HidPhase.BLUETOOTH_OFF) }
        if (proxy != null) {
            if (appRegistered) {
                desired?.let { addr ->
                    if (connected?.address != addr && _state.value.phase != HidPhase.CONNECTING) reconnect(addr)
                }
            }
            return
        }
        _state.update { it.copy(phase = HidPhase.REGISTERING) }
        val asked = adapter.getProfileProxy(context, listener, BluetoothProfile.HID_DEVICE)
        if (!asked) _state.update { it.copy(support = HidSupport.UNSUPPORTED, phase = HidPhase.STOPPED) }
    }

    /** Nobody needs the role: give it back so another app (or none) can have it. */
    private fun unregister() {
        wanted = false
        appRegistered = false
        cancelTimers()
        val p = proxy ?: return _state.update { it.copy(phase = HidPhase.STOPPED, host = null) }
        if (hasConnect()) {
            connected?.let { runCatching { p.disconnect(it) } }
            runCatching { p.unregisterApp() }
        }
        adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, p)
        proxy = null
        connected = null
        _state.update { it.copy(phase = HidPhase.STOPPED, host = null) }
    }

    private fun reconnect(address: String) {
        val p = proxy ?: return
        if (!appRegistered || !hasConnect() || !BluetoothAdapter.checkBluetoothAddress(address)) return
        val device = adapter?.getRemoteDevice(address) ?: return
        cancelTimers()
        _state.update { it.copy(phase = HidPhase.CONNECTING, host = host(device)) }
        val ok = runCatching { p.connect(device) }.getOrDefault(false)
        if (!ok) {
            _state.update { it.copy(phase = HidPhase.READY) }
            scheduleRetry(address)
            return
        }
        val timeout = Runnable {
            if (connected == null && _state.value.phase == HidPhase.CONNECTING && _state.value.host?.address == address) {
                if (hasConnect()) runCatching { p.disconnect(device) }
                _state.update { it.copy(phase = HidPhase.READY) }
                scheduleRetry(address)
            }
        }
        connectTimeoutTask = timeout
        main.postDelayed(timeout, CONNECT_TIMEOUT_MS)
    }

    private fun scheduleRetry(address: String) {
        if (manualDisconnect || !wanted || !appRegistered || desired != address || connected != null) return
        val delayMs = RETRY_DELAYS_MS.getOrNull(retryAttempts) ?: return
        retryAttempts++
        cancelRetry()
        val task = Runnable {
            if (!manualDisconnect && wanted && appRegistered && desired == address && connected == null) {
                reconnect(address)
            }
        }
        retryTask = task
        main.postDelayed(task, delayMs)
    }

    private fun cancelRetry() {
        retryTask?.let(main::removeCallbacks)
        retryTask = null
    }

    private fun cancelTimers() {
        cancelRetry()
        connectTimeoutTask?.let(main::removeCallbacks)
        connectTimeoutTask = null
    }

    fun disconnect() = disconnect(explicit = true)

    private fun disconnect(explicit: Boolean) {
        if (explicit) {
            manualDisconnect = true
            cancelTimers()
        }
        val p = proxy ?: return
        val device = connected ?: _state.value.host?.address?.let { addr ->
            if (_state.value.phase == HidPhase.CONNECTING && BluetoothAdapter.checkBluetoothAddress(addr)) adapter?.getRemoteDevice(addr) else null
        } ?: return
        if (hasConnect()) runCatching { p.disconnect(device) }
    }

    fun type(strokes: List<KeyStroke>) = send { p, d ->
        for (stroke in strokes) {
            p.sendReport(d, HidDescriptor.KEYBOARD_ID, HidReports.keyboard(stroke.modifiers, listOf(stroke.usage)))
            p.sendReport(d, HidDescriptor.KEYBOARD_ID, HidReports.keyboardReleased())
        }
    }

    fun key(usage: Int) = type(listOf(KeyStroke(usage)))

    /** [stroke] goes down and stays down, as a held key, until [releaseKeys]. */
    fun press(stroke: KeyStroke) = send { p, d ->
        p.sendReport(d, HidDescriptor.KEYBOARD_ID, HidReports.keyboard(stroke.modifiers, listOf(stroke.usage)))
    }

    /** Every keyboard key comes up. */
    fun releaseKeys() = send { p, d -> p.sendReport(d, HidDescriptor.KEYBOARD_ID, HidReports.keyboardReleased()) }

    fun move(steps: List<MouseStep>, buttons: Int = 0) {
        if (steps.isEmpty()) return
        send { p, d -> steps.forEach { p.sendReport(d, HidDescriptor.MOUSE_ID, HidReports.mouse(buttons, it.dx, it.dy, it.wheel)) } }
    }

    /** Updates held mouse buttons (bit mask of [app.beansontoast.tutti.protocol.hid.MouseButton]) for press-and-drag. */
    fun setMouseButtons(buttons: Int) = send { p, d ->
        p.sendReport(d, HidDescriptor.MOUSE_ID, HidReports.mouse(buttons))
    }

    fun click(button: Int) = send { p, d ->
        p.sendReport(d, HidDescriptor.MOUSE_ID, HidReports.mouse(button))
        p.sendReport(d, HidDescriptor.MOUSE_ID, HidReports.mouse(0))
    }

    fun consumer(usage: ConsumerUsage) = send { p, d ->
        p.sendReport(d, HidDescriptor.CONSUMER_ID, HidReports.consumer(usage.usage))
        p.sendReport(d, HidDescriptor.CONSUMER_ID, HidReports.consumer(0))
    }

    private fun send(block: (BluetoothHidDevice, BluetoothDevice) -> Unit) {
        val p = proxy ?: return
        val d = connected ?: return
        if (!hasConnect()) return
        sends.execute { runCatching { block(p, d) } }
    }

    private fun refreshBonded() {
        val devices = runCatching { adapter?.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _state.update { s -> s.copy(bonded = devices.map(::host).sortedByDescending { it.isTv }) }
    }

    private fun host(device: BluetoothDevice): HidHost {
        val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: device.address
        val major = runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()
        return HidHost(device.address, name, major == BluetoothClass.Device.Major.AUDIO_VIDEO, major == BluetoothClass.Device.Major.COMPUTER)
    }

    private val callback = object : BluetoothHidDevice.Callback() {
        override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
            appRegistered = registered
            if (!registered) {
                cancelTimers()
                connected = null
                // Refused while we wanted it: another app holds the role (or the stack said no).
                _state.update { it.copy(phase = if (wanted && proxy != null) HidPhase.BUSY else HidPhase.STOPPED) }
                return
            }
            val p = proxy
            val alreadyConnected = pluggedDevice != null && p != null && hasConnect() &&
                runCatching { p.getConnectionState(pluggedDevice) == BluetoothProfile.STATE_CONNECTED }.getOrDefault(false)
            if (alreadyConnected && pluggedDevice != null && (desired == null || desired == pluggedDevice.address)) {
                connected = pluggedDevice
                retryAttempts = 0
                _state.update { it.copy(support = HidSupport.SUPPORTED, phase = HidPhase.CONNECTED, host = host(pluggedDevice)) }
                refreshBonded()
                return
            }
            _state.update { it.copy(support = HidSupport.SUPPORTED, phase = HidPhase.READY) }
            // Only the host asked for; a host that connects by itself (pairing) is still welcome.
            if (!manualDisconnect) desired?.let { addr -> main.post { reconnect(addr) } }
        }

        override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
            when (state) {
                BluetoothProfile.STATE_CONNECTED -> {
                    cancelTimers()
                    retryAttempts = 0
                    connected = device
                    _state.update { it.copy(phase = HidPhase.CONNECTED, host = host(device)) }
                    refreshBonded()
                }
                BluetoothProfile.STATE_CONNECTING -> _state.update { it.copy(phase = HidPhase.CONNECTING, host = host(device)) }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    connectTimeoutTask?.let(main::removeCallbacks)
                    connectTimeoutTask = null
                    if (connected == device) connected = null
                    _state.update { if (it.phase == HidPhase.STOPPED || it.phase == HidPhase.BUSY) it else it.copy(phase = HidPhase.READY) }
                    val next = desired
                    if (!manualDisconnect && next != null && appRegistered && proxy != null && connected == null) {
                        if (next != device.address) {
                            // A host switch: the old one is gone, connect to the new one at once.
                            main.post { reconnect(next) }
                        } else {
                            // Same host dropped or refused: bounded retry so transient BT hiccups recover.
                            scheduleRetry(next)
                        }
                    }
                }
            }
        }

        override fun onGetReport(device: BluetoothDevice, type: Byte, id: Byte, bufferSize: Int) {
            val p = proxy ?: return
            if (!hasConnect()) return
            val payload = when (id.toInt()) {
                HidDescriptor.KEYBOARD_ID -> HidReports.keyboardReleased()
                HidDescriptor.MOUSE_ID -> HidReports.mouse()
                HidDescriptor.CONSUMER_ID -> HidReports.consumer(0)
                else -> {
                    runCatching { p.reportError(device, BluetoothHidDevice.ERROR_RSP_INVALID_RPT_ID) }
                    return
                }
            }
            runCatching { p.replyReport(device, type, id, payload) }
        }

        override fun onSetReport(device: BluetoothDevice, type: Byte, id: Byte, data: ByteArray?) {
            val p = proxy ?: return
            if (hasConnect()) runCatching { p.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) }
        }

        override fun onSetProtocol(device: BluetoothDevice, protocol: Byte) {
            val p = proxy ?: return
            if (hasConnect()) runCatching { p.reportError(device, BluetoothHidDevice.ERROR_RSP_SUCCESS) }
        }

        override fun onVirtualCableUnplug(device: BluetoothDevice) {
            if (connected == device) connected = null
            _state.update { if (it.phase == HidPhase.STOPPED || it.phase == HidPhase.BUSY) it else it.copy(phase = HidPhase.READY) }
        }
    }

    private val listener = object : BluetoothProfile.ServiceListener {
        override fun onServiceConnected(profile: Int, p: BluetoothProfile) {
            val hid = p as? BluetoothHidDevice ?: return
            if (!wanted) {
                adapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, hid)
                return
            }
            proxy = hid
            appRegistered = false
            val sdp = BluetoothHidDeviceAppSdpSettings(
                HidDescriptor.NAME,
                HidDescriptor.DESCRIPTION,
                HidDescriptor.PROVIDER,
                HidDescriptor.SUBCLASS_COMBO,
                HidDescriptor.bytes(),
            )
            val ok = hasConnect() && runCatching { hid.registerApp(sdp, null, null, sends, callback) }.getOrDefault(false)
            if (!ok) _state.update { it.copy(support = HidSupport.SUPPORTED, phase = HidPhase.BUSY) }
        }

        override fun onServiceDisconnected(profile: Int) {
            cancelTimers()
            proxy = null
            appRegistered = false
            connected = null
            _state.update { it.copy(phase = HidPhase.STOPPED, host = null) }
        }
    }

    private companion object {
        const val PROBE_MS = 3_000L
        const val CONNECT_TIMEOUT_MS = 10_000L
        val RETRY_DELAYS_MS = longArrayOf(2_000L, 5_000L)
    }
}
