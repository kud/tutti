package app.beansontoast.tutti.platform.net

import android.app.ActivityManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.RouteInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import app.beansontoast.tutti.platform.diagnostic.AppLog
import app.beansontoast.tutti.protocol.diagnostic.EventLog
import app.beansontoast.tutti.protocol.net.BlockedNetworks
import app.beansontoast.tutti.protocol.net.IpPrefix
import app.beansontoast.tutti.protocol.net.LanFacts
import app.beansontoast.tutti.protocol.net.LanLink
import app.beansontoast.tutti.protocol.net.LanReach
import app.beansontoast.tutti.protocol.net.LinkShape
import app.beansontoast.tutti.protocol.net.LinkShapes
import app.beansontoast.tutti.protocol.net.NetErrors
import app.beansontoast.tutti.protocol.net.NetKind
import app.beansontoast.tutti.protocol.net.NetView
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketAddress
import javax.net.SocketFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The network each LAN socket rides: a Wi-Fi or Ethernet network whose subnets or routes cover the
 * device it connects to, whatever the default network is ([LanLink] says why and how it chooses).
 * Process-wide, like [AppLog]: transports are built ad hoc all over the controller, and which
 * network carries the living room is a fact about the phone, not about one of them.
 *
 * Every Wi-Fi and Ethernet network is listened to, not just the one Android would offer for a
 * request: on 2026-12-18 it offered the terminal VM's Ethernet network, which has no route to the
 * living room. A request on Wi-Fi alone also keeps Wi-Fi up while it is not the default: an
 * unvalidated Wi-Fi that loses to cellular is otherwise free to linger and go.
 *
 * Nothing here logs a name, an address or a handle: only transports, validation and reasons.
 */
object LanRoute {
    private val link = LanLink()
    /** LAN networks on offer by handle, guarded by [link]. */
    private val networks = HashMap<Long, Network>()
    /** Which of them the system blocks for this app; guarded by [link]. */
    private val blockedNetworks = BlockedNetworks()
    private val mutableBlocked = MutableStateFlow(false)
    /** What each LAN network's LinkProperties last carried, for the log; guarded by [link]. */
    private val linkShapes = LinkShapes()

    /** True while the system blocks a LAN network for this app (background firewall, data saver). */
    val blocked: StateFlow<Boolean> = mutableBlocked.asStateFlow()

    @Volatile private var started = false
    @Volatile private var onStep: (LanLink.Step) -> Unit = {}

    /**
     * Starts watching, once per process. [onStep] runs on Android's callback thread (or the thread
     * a socket failed on) with what the caller should do ([LanLink.Step]); its log line has
     * already gone to the event log.
     */
    fun start(context: Context, onStep: (LanLink.Step) -> Unit) {
        synchronized(this) {
            if (started) return
            started = true
        }
        this.onStep = onStep
        val connectivity = context.getSystemService(ConnectivityManager::class.java) ?: return
        val lanCallback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val view = viewOf(connectivity.getNetworkCapabilities(network)) ?: NetView(setOf(NetKind.WIFI), validated = false)
                // Usually not known yet here: onLinkPropertiesChanged follows with them.
                val reach = reachOf(runCatching { connectivity.getLinkProperties(network) }.getOrNull())
                synchronized(link) {
                    networks[network.networkHandle] = network
                    follow(link.lanAvailable(network.networkHandle, view, reach))
                }
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                val view = viewOf(caps) ?: return
                synchronized(link) { follow(link.lanCapabilities(network.networkHandle, view)) }
            }

            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                val reach = reachOf(properties)
                val shape = shapeOf(properties)
                val label = viewOf(connectivity.getNetworkCapabilities(network))?.label ?: "network"
                synchronized(link) {
                    record(linkShapes.changed(network.networkHandle, label, shape))
                    follow(link.lanReach(network.networkHandle, reach))
                }
            }

            override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                val label = viewOf(connectivity.getNetworkCapabilities(network))?.label ?: "network"
                synchronized(link) {
                    val line = blockedNetworks.changed(network.networkHandle, label, blocked)
                    record(line)
                    mutableBlocked.value = blockedNetworks.anyBlocked()
                    if (!blocked && line != null) {
                        val step = link.clearRefused(network.networkHandle)
                        follow(if (step.wake) step else step.copy(wake = true))
                    }
                }
            }

            override fun onLost(network: Network) {
                synchronized(link) {
                    val step = link.lanLost(network.networkHandle)
                    networks.remove(network.networkHandle)
                    blockedNetworks.lost(network.networkHandle)
                    linkShapes.lost(network.networkHandle)
                    mutableBlocked.value = blockedNetworks.anyBlocked()
                    follow(step)
                }
            }
        }
        // Any Wi-Fi or Ethernet network, with or without internet: a living room on a router
        // with no uplink is still a living room. Transports in one request are alternatives.
        val lanRequest = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { connectivity.registerNetworkCallback(lanRequest, lanCallback) }
            .onFailure { Log.w(TAG, "lan listen refused: sockets stay unbound", it) }
        // Keeps Wi-Fi up while it is not the default. Without CHANGE_NETWORK_STATE it is refused;
        // listening still binds, it only cannot keep the network up.
        val keepWifi = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        runCatching { connectivity.requestNetwork(keepWifi, object : ConnectivityManager.NetworkCallback() {}) }
            .onFailure { Log.w(TAG, "wifi request refused, listening only", it) }
        runCatching {
            connectivity.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                @Volatile private var current: Network? = null

                override fun onAvailable(network: Network) {
                    current = network
                    val view = viewOf(connectivity.getNetworkCapabilities(network))
                    synchronized(link) { follow(link.defaultChanged(network.networkHandle, view)) }
                }

                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val view = viewOf(caps) ?: return
                    synchronized(link) { follow(link.defaultCapabilities(network.networkHandle, view)) }
                }

                override fun onLost(network: Network) {
                    if (current != network) return
                    current = null
                    synchronized(link) { follow(link.defaultChanged(null, null)) }
                }
            })
        }
    }

    private fun follow(step: LanLink.Step) {
        record(step.log)
        if (step.drop != null || step.wake) onStep(step)
    }

    private fun record(line: String?) {
        line ?: return
        Log.i(TAG, line)
        AppLog.events.record(EventLog.Kind.CONNECTION, line)
    }

    /** The LAN network sockets to [host] ride now, choosing it if needed; null: unbound, on the default. */
    fun networkFor(host: String): Network? = synchronized(link) {
        val route = link.route(host)
        record(route.log)
        route.handle?.let { networks[it] }
    }

    /**
     * What the phone says about itself and the route to [host], for the line a failed connect
     * carries. Only reads: the route is not chosen again. Each read is caught on its own, so a
     * refused one costs one "?".
     */
    fun facts(context: Context, host: String): LanFacts {
        val bound = synchronized(link) { link.routeOf(host)?.let { networks[it] } }
        val connectivity = context.getSystemService(ConnectivityManager::class.java)
        val power = context.getSystemService(PowerManager::class.java)
        val activity = context.getSystemService(ActivityManager::class.java)
        return LanFacts(
            bound = bound != null,
            activeIsBound = bound?.let { runCatching { connectivity?.activeNetwork == it }.getOrNull() },
            boundHasWifi = bound?.let {
                runCatching { connectivity?.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }.getOrNull()
            },
            deviceIdle = runCatching { power?.isDeviceIdleMode }.getOrNull(),
            powerSave = runCatching { power?.isPowerSaveMode }.getOrNull(),
            backgroundRestricted = runCatching { activity?.isBackgroundRestricted }.getOrNull(),
        )
    }

    /**
     * Binds an unconnected socket to the LAN network covering [host]; left unbound when none does
     * or it just went. Returns true when bound, so a connect failing with ENETUNREACH can retry unbound.
     */
    fun bind(socket: Socket, host: String): Boolean {
        val target = networkFor(host) ?: return false
        return runCatching { target.bindSocket(socket) }.onFailure { failed(it) }.isSuccess
    }

    /** As [bind], for the Wake-on-LAN datagram. */
    fun bind(socket: DatagramSocket, host: String): Boolean {
        val target = networkFor(host) ?: return false
        return runCatching { target.bindSocket(socket) }.onFailure { failed(it) }.isSuccess
    }

    /**
     * A socket to [host] bound by [bind] failed with ENETUNREACH: its network cannot reach the
     * device, so it is passed over for it ([LanLink.unreachable]) and the next socket goes unbound
     * or on another covering network. Ignored when Android itself is blocking the network for this
     * app: that is a process block, not a broken LAN route.
     */
    fun unreachable(host: String) {
        synchronized(link) {
            val handle = link.routeOf(host) ?: return
            if (blockedNetworks.isBlocked(handle)) return
            follow(link.unreachable(host, handle))
        }
    }

    /** Clears transient ENETUNREACH refusals when the app returns to the foreground. */
    fun clearRefused() {
        synchronized(link) {
            follow(link.clearRefused())
        }
    }

    private fun failed(e: Throwable) {
        record("network: binding to the lan failed (${e.javaClass.simpleName}), socket left unbound")
    }

    /**
     * For OkHttp talking to [host]: every socket it opens rides the LAN network covering [host],
     * read at creation. A bound socket refused with ENETUNREACH marks that network unreachable for
     * the host, so the next attempt (OkHttp itself never retries here) goes unbound.
     */
    fun socketFactory(host: String): SocketFactory = object : SocketFactory() {
        override fun createSocket(): Socket = LanSocket(host).also { it.bound = bind(it, host) }

        override fun createSocket(host: String, port: Int): Socket =
            createSocket().apply { connect(InetSocketAddress(host, port)) }

        override fun createSocket(host: String, port: Int, localHost: InetAddress, localPort: Int): Socket =
            createSocket().apply {
                bind(InetSocketAddress(localHost, localPort))
                connect(InetSocketAddress(host, port))
            }

        override fun createSocket(host: InetAddress, port: Int): Socket =
            createSocket().apply { connect(InetSocketAddress(host, port)) }

        override fun createSocket(address: InetAddress, port: Int, localAddress: InetAddress, localPort: Int): Socket =
            createSocket().apply {
                bind(InetSocketAddress(localAddress, localPort))
                connect(InetSocketAddress(address, port))
            }
    }

    /** A socket that reports ENETUNREACH on its bound network ([unreachable]) before rethrowing it. */
    private class LanSocket(private val host: String) : Socket() {
        @Volatile var bound = false

        override fun connect(endpoint: SocketAddress?, timeout: Int) {
            try {
                super.connect(endpoint, timeout)
            } catch (e: IOException) {
                if (bound && NetErrors.isNetworkUnreachable(e)) LanRoute.unreachable(host)
                throw e
            }
        }
    }

    /** Subnets from the link addresses and destinations of the routes, the default route left out by [IpPrefix]. */
    private fun reachOf(properties: LinkProperties?): LanReach {
        properties ?: return LanReach.UNKNOWN
        val subnets = properties.linkAddresses.map { IpPrefix(it.address.address, it.prefixLength) }
        // Unreachable and throw routes reach nothing (their type is public from API 33).
        val routes = properties.routes
            .filter { Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU || it.type == RouteInfo.RTN_UNICAST }
            .map { IpPrefix(it.destination.address.address, it.destination.prefixLength) }
        return LanReach(subnets, routes)
    }

    /** Compared and counted by [LinkShapes]; the values themselves never reach a log line. */
    private fun shapeOf(properties: LinkProperties) = LinkShape(
        properties.interfaceName,
        properties.linkAddresses.mapTo(HashSet()) { it.toString() },
        properties.routes.mapTo(HashSet()) { it.toString() },
    )

    private fun viewOf(caps: NetworkCapabilities?): NetView? {
        caps ?: return null
        val kinds = buildSet {
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)) add(NetKind.WIFI)
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)) add(NetKind.ETHERNET)
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR)) add(NetKind.CELLULAR)
            if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)) add(NetKind.VPN)
            if (isEmpty()) add(NetKind.OTHER)
        }
        return NetView(kinds, caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
    }

    private const val TAG = "tutti.lan"
}
