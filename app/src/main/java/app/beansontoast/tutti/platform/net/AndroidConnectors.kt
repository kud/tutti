package app.beansontoast.tutti.platform.net

import app.beansontoast.tutti.protocol.net.CertificatePin
import app.beansontoast.tutti.protocol.net.ClientIdentity
import app.beansontoast.tutti.protocol.net.Connection
import app.beansontoast.tutti.protocol.net.LanAddress
import app.beansontoast.tutti.protocol.net.NetErrors
import app.beansontoast.tutti.protocol.net.TcpConnector
import app.beansontoast.tutti.protocol.net.TlsConnection
import app.beansontoast.tutti.protocol.net.TlsConnector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.security.Principal
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.cert.X509Certificate
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLEngine
import javax.net.ssl.SSLSocket
import javax.net.ssl.X509ExtendedKeyManager

/** Refuses anything but a private LAN address: the app never leaves the living room. */
internal fun requireLan(host: String) {
    if (!LanAddress.isPrivate(host)) throw IOException("not a private LAN address")
}

/**
 * A TCP socket connected to [host], first bound by [bind] to the LAN network covering it (LanRoute;
 * true when bound). A bound connect refused with ENETUNREACH means that network cannot reach the
 * device (2026-12-18: the terminal VM's Ethernet): [unreachable] passes it over for [host], and the
 * connect is tried once more unbound, on the default network.
 */
internal fun connectLan(
    host: String,
    port: Int,
    timeoutMs: Int,
    bind: (Socket, String) -> Boolean,
    unreachable: (String) -> Unit,
): Socket {
    val first = Socket()
    var bound = false
    try {
        bound = bind(first, host)
        first.connect(InetSocketAddress(host, port), timeoutMs)
        return first
    } catch (e: Exception) {
        runCatching { first.close() }
        if (!bound || !NetErrors.isNetworkUnreachable(e)) throw e
        unreachable(host)
    }
    val retry = Socket()
    try {
        retry.connect(InetSocketAddress(host, port), timeoutMs)
        return retry
    } catch (e: Exception) {
        runCatching { retry.close() }
        throw e
    }
}

/**
 * Soundbar port 33336. The controller polls every ~20 s, so a long silence means a dead link.
 * The internal constructor is the test seam: the device simulator listens on loopback, which
 * [requireLan] rightly refuses, and a test cannot wait out the real read timeout.
 */
@Singleton
class AndroidTcpConnector internal constructor(
    private val checkHost: (String) -> Unit,
    private val readTimeoutMs: Int,
    private val requireAccess: () -> Unit = {},
    private val bind: (Socket, String) -> Boolean = { _, _ -> false },
    private val unreachable: (String) -> Unit = {},
) : TcpConnector {
    @Inject constructor(localNetwork: LocalNetworkPermission) :
        this(::requireLan, BAR_READ_TIMEOUT_MS, localNetwork::require, LanRoute::bind, LanRoute::unreachable)

    override suspend fun connect(host: String, port: Int): Connection = closingIfCancelled { opened -> withContext(Dispatchers.IO) {
        requireAccess()
        checkHost(host)
        // On the LAN network covering the bar, never the default: a default flipped to cellular cannot reach it (LanRoute).
        val socket = connectLan(host, port, CONNECT_TIMEOUT_MS, bind, unreachable)
        try {
            socket.tcpNoDelay = true
            socket.keepAlive = true
            socket.soTimeout = readTimeoutMs
            SocketConnection(socket).also(opened)
        } catch (e: Exception) {
            runCatching { socket.close() }
            throw e
        }
    } }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 4_000
        const val BAR_READ_TIMEOUT_MS = 75_000
    }
}

/**
 * TLS with the client identity and a TOFU pin on the TV. The TV pings about every 5 s on
 * the remote port, so a 20 s read timeout marks the link dead. The internal constructor is the
 * test seam, as on [AndroidTcpConnector].
 */
@Singleton
class AndroidTlsConnector internal constructor(
    private val checkHost: (String) -> Unit,
    private val readTimeoutMs: Int,
    private val requireAccess: () -> Unit = {},
    private val bind: (Socket, String) -> Boolean = { _, _ -> false },
    private val unreachable: (String) -> Unit = {},
) : TlsConnector {
    @Inject constructor(localNetwork: LocalNetworkPermission) :
        this(::requireLan, TV_READ_TIMEOUT_MS, localNetwork::require, LanRoute::bind, LanRoute::unreachable)

    override suspend fun connect(
        host: String,
        port: Int,
        identity: ClientIdentity,
        expectedPin: CertificatePin?,
    ): TlsConnection = closingIfCancelled { opened -> withContext(Dispatchers.IO) {
        requireAccess()
        checkHost(host)
        // A pinned device reuses its context, so its session cache lets the TV resume the TLS
        // session on reconnect rather than redo the full RSA handshake. Keyed by the pin and our
        // identity: a new pin or a new identity never resumes an old session. First use (no pin
        // yet) always gets a fresh one.
        val key = expectedPin?.let { TlsContexts.Key(host, port, it, CertificatePin.of(identity.certificate)) }
        val context = contexts.get(key) {
            SSLContext.getInstance("TLS").apply {
                init(arrayOf(IdentityKeyManager(identity)), arrayOf(PinningTrustManager(expectedPin)), SecureRandom())
            }
        }
        val raw = connectLan(host, port, CONNECT_TIMEOUT_MS, bind, unreachable)
        try {
            raw.tcpNoDelay = true
            raw.keepAlive = true
            raw.soTimeout = readTimeoutMs
            val ssl = context.socketFactory.createSocket(raw, host, port, true) as SSLSocket
            ssl.useClientMode = true
            ssl.startHandshake()
            TlsSocketConnection(ssl, raw, identity.certificate).also(opened)
        } catch (e: Exception) {
            runCatching { raw.close() }
            throw e
        }
    } }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 4_000
        const val TV_READ_TIMEOUT_MS = 25_000

        /** Process-wide: every connector instance shares the sessions it could resume. */
        val contexts = TlsContexts<SSLContext>()
    }
}

/**
 * The few TLS contexts worth keeping, one per pinned device and identity, at most [MAX]. A null key
 * (first use, nothing pinned yet) is never cached.
 */
internal class TlsContexts<C : Any> {
    data class Key(val host: String, val port: Int, val pin: CertificatePin, val identity: CertificatePin)

    private val entries = object : LinkedHashMap<Key, C>(MAX, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Key, C>?): Boolean = size > MAX
    }

    fun get(key: Key?, create: () -> C): C {
        if (key == null) return create()
        return synchronized(entries) { entries.getOrPut(key, create) }
    }

    private companion object {
        const val MAX = 6
    }
}

/** Always presents the one identity the TV bound the pairing to. */
internal class IdentityKeyManager(private val identity: ClientIdentity) : X509ExtendedKeyManager() {
    override fun getClientAliases(keyType: String?, issuers: Array<out Principal>?): Array<String> = arrayOf(ALIAS)

    override fun chooseClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, socket: Socket?): String = ALIAS

    override fun chooseEngineClientAlias(keyType: Array<out String>?, issuers: Array<out Principal>?, engine: SSLEngine?): String = ALIAS

    override fun getServerAliases(keyType: String?, issuers: Array<out Principal>?): Array<String>? = null

    override fun chooseServerAlias(keyType: String?, issuers: Array<out Principal>?, socket: Socket?): String? = null

    override fun getCertificateChain(alias: String?): Array<X509Certificate> = arrayOf(identity.certificate)

    override fun getPrivateKey(alias: String?): PrivateKey = identity.privateKey

    private companion object {
        const val ALIAS = "tutti-client"
    }
}

/**
 * A blocking connect finishes even when its caller was cancelled meanwhile, and `withContext`
 * then throws away the result: the socket stayed open, and the bar kept a client nobody read.
 * Whatever [block] reports through `opened` is closed if the call ends in cancellation.
 */
internal suspend fun <T : Connection> closingIfCancelled(block: suspend (opened: (T) -> Unit) -> T): T {
    var opened: T? = null
    try {
        return block { opened = it }
    } catch (e: kotlinx.coroutines.CancellationException) {
        opened?.let { runCatching { it.close() } }
        throw e
    }
}
