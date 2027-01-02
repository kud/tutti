package app.beansontoast.tutti.protocol.net

/**
 * What the phone says about itself when a connect fails, to tell "the router or the device" from
 * "the system is holding the app back": each yes or no, "?" when it could not be read or does not
 * apply. Never a name or an address.
 */
data class LanFacts(
    /** Whether the device's sockets ride a LAN network now, rather than go unbound. */
    val bound: Boolean,
    /** Whether Android's active network is that one; null when unbound. */
    val activeIsBound: Boolean?,
    /** Whether that network has the Wi-Fi transport; null when unbound. */
    val boundHasWifi: Boolean?,
    val deviceIdle: Boolean?,
    val powerSave: Boolean?,
    val backgroundRestricted: Boolean?,
) {
    fun line(): String = "bound ${yn(bound)}, active is bound ${yn(activeIsBound)}, bound wifi ${yn(boundHasWifi)}, " +
        "doze ${yn(deviceIdle)}, power save ${yn(powerSave)}, background restricted ${yn(backgroundRestricted)}"

    private fun yn(value: Boolean?) = when (value) {
        true -> "yes"
        false -> "no"
        null -> "?"
    }
}
