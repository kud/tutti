package app.beansontoast.tutti.protocol.net

import java.net.InetAddress

/** IP literals as bytes, for [IpPrefix]. Never resolves a name. */
object IpAddress {
    /** The bytes of an IPv4 or IPv6 literal (brackets and a zone allowed), or null for anything else. */
    fun parse(host: String): ByteArray? {
        val h = host.trim().removePrefix("[").removeSuffix("]").substringBefore('%')
        if (h.isEmpty()) return null
        if (h.contains(':')) {
            // A string with a colon is only ever parsed as an IPv6 literal, never looked up.
            if (!h.all { it.isLetterOrDigit() || it == ':' || it == '.' }) return null
            return runCatching { InetAddress.getByName(h).address }.getOrNull()
        }
        val parts = h.split('.')
        if (parts.size != 4) return null
        val bytes = ByteArray(4)
        for ((i, part) in parts.withIndex()) {
            if (part.isEmpty() || part.length > 3 || !part.all { it in '0'..'9' }) return null
            val value = part.toInt()
            if (value > 255) return null
            bytes[i] = value.toByte()
        }
        return bytes
    }
}

/** An address block: a network's subnet (link address and prefix length) or a route's destination. Never logged. */
class IpPrefix(address: ByteArray, val length: Int) {
    private val bytes = address.copyOf()

    /**
     * True when [target] is in this block. A zero-length prefix (a default route) covers nothing:
     * "anything, through a gateway" says nothing about where the living room is.
     */
    fun contains(target: ByteArray): Boolean {
        if (target.size != bytes.size || length <= 0 || length > bytes.size * 8) return false
        val whole = length / 8
        for (i in 0 until whole) if (bytes[i] != target[i]) return false
        val rest = length % 8
        if (rest == 0) return true
        val mask = (0xFF shl (8 - rest)) and 0xFF
        return (bytes[whole].toInt() and mask) == (target[whole].toInt() and mask)
    }

    override fun equals(other: Any?): Boolean = other is IpPrefix && other.length == length && other.bytes.contentEquals(bytes)

    override fun hashCode(): Int = 31 * bytes.contentHashCode() + length

    override fun toString(): String = "IpPrefix(/$length)"

    companion object {
        /** [address] (a literal) and [length]; null when the address is not a literal. */
        fun of(address: String, length: Int): IpPrefix? = IpAddress.parse(address)?.let { IpPrefix(it, length) }
    }
}

/**
 * What a LAN network reaches directly: its own subnets (from its link addresses) and the
 * destinations of its routes. Read from Android's LinkProperties; empty until they are known.
 */
data class LanReach(val subnets: List<IpPrefix> = emptyList(), val routes: List<IpPrefix> = emptyList()) {
    /** Why this network covers [target] ("its subnet", "a route"), or null when it does not. */
    fun covers(target: ByteArray): String? = when {
        subnets.any { it.contains(target) } -> "its subnet covers the device"
        routes.any { it.contains(target) } -> "a route covers the device"
        else -> null
    }

    /** The longest prefix covering [target], to prefer the most specific network; -1 when none does. */
    fun match(target: ByteArray): Int = (subnets + routes).filter { it.contains(target) }.maxOfOrNull { it.length } ?: -1

    val known: Boolean get() = subnets.isNotEmpty() || routes.isNotEmpty()

    companion object {
        val UNKNOWN = LanReach()
    }
}

/** Socket errors worth telling apart. */
object NetErrors {
    /**
     * True when [e] (or a cause) is "network unreachable": the socket's network has no route to
     * the address (ENETUNREACH), as on a network bound to the wrong interface. Android says
     * ENETUNREACH, a JVM "Network is unreachable".
     */
    fun isNetworkUnreachable(e: Throwable): Boolean {
        var cause: Throwable? = e
        var depth = 0
        while (cause != null && depth < 8) {
            val message = cause.message.orEmpty()
            if (message.contains("ENETUNREACH") || message.contains("Network is unreachable", ignoreCase = true)) return true
            cause = cause.cause
            depth++
        }
        return false
    }
}
