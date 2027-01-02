package app.beansontoast.tutti.controller

/** Which device a Power command is for: the short press is [shortPress]; the long press offers all three. */
enum class PowerTarget { TV, BAR, BOTH }

/**
 * What one Power command does to each device (Erwann, 2026-10-24: « Appui long sur Power »).
 * A device in reach gets the command at once ([sendTv], [sendBar]); turning on one out of reach
 * wakes it instead ([wakeTv], [wakeBar]); turning off one out of reach does nothing, since it is
 * asleep already. A device the target leaves out is never touched, so a wake that fails reports
 * only the device it tried. [overridePowered] is the combined "powered" the remote shows at once,
 * or null to leave it to the reports: switching one device off says nothing about the other.
 */
data class PowerPlan(
    val sendTv: Boolean,
    val sendBar: Boolean,
    val wakeTv: Boolean,
    val wakeBar: Boolean,
    val overridePowered: Boolean?,
) {
    val waking: Boolean get() = wakeTv || wakeBar
    val nothing: Boolean get() = !sendTv && !sendBar && !waking
}

fun powerPlan(
    target: PowerTarget,
    on: Boolean,
    tvConfigured: Boolean,
    tvReachable: Boolean,
    barConfigured: Boolean,
    barReachable: Boolean,
): PowerPlan {
    val tv = tvConfigured && target != PowerTarget.BAR
    val bar = barConfigured && target != PowerTarget.TV
    val sendTv = tv && tvReachable
    val sendBar = bar && barReachable
    val sent = sendTv || sendBar
    return PowerPlan(
        sendTv = sendTv,
        sendBar = sendBar,
        wakeTv = on && tv && !tvReachable,
        wakeBar = on && bar && !barReachable,
        overridePowered = when {
            !sent -> null
            target == PowerTarget.BOTH -> on
            // One device on means the room is on; one device off leaves the other's report to say.
            on -> true
            else -> null
        },
    )
}

/**
 * The short press on Power (Erwann, 2026-10-27: the TV only; the bar is switched from the long
 * press). With a TV set up it switches the TV from its own power, and the bar follows it or not by
 * its own HDMI link; with the bar alone it switches the bar. An unknown power is treated as off.
 */
fun shortPress(hasTv: Boolean, tvPowered: Boolean?, barPowered: Boolean?): Pair<PowerTarget, Boolean> =
    if (hasTv) PowerTarget.TV to (tvPowered != true) else PowerTarget.BAR to (barPowered != true)

/**
 * Whether a pinned key (a Dock pin, a macro step) runs as a wake rather than a key: a short Power
 * while the TV's remote link is down. The key alone would be dropped (no buffer, 2026-11-07), so a
 * Power pin used to do nothing exactly when it was the one pin still lit; now it wakes the TV like
 * the Power button and the card's "Turn on the TV". In reach, it stays the TV's own key.
 */
fun wakesInstead(keyCode: Int, long: Boolean, remoteReady: Boolean): Boolean =
    keyCode == app.beansontoast.tutti.protocol.atv.V2Key.POWER && !long && !remoteReady

/**
 * The TV's power from the remote link's word, else IP control's — only while IP control is online.
 * A REST link that went unreachable keeps its last [PowerStatus] only until cleared; never treat a
 * stale ACTIVE reading as proof the TV is still on.
 */
internal fun tvPoweredFrom(
    remotePowered: Boolean?,
    restOnline: Boolean,
    restPower: app.beansontoast.tutti.protocol.bravia.PowerStatus,
): Boolean? = remotePowered ?: if (!restOnline) {
    null
} else {
    when (restPower) {
        app.beansontoast.tutti.protocol.bravia.PowerStatus.ACTIVE -> true
        app.beansontoast.tutti.protocol.bravia.PowerStatus.STANDBY -> false
        app.beansontoast.tutti.protocol.bravia.PowerStatus.UNKNOWN -> null
    }
}
