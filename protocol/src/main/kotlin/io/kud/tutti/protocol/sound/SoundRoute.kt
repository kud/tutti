package io.kud.tutti.protocol.sound

import io.kud.tutti.protocol.bravia.TvSetting

/** Where the living room's sound comes out, as the Sound sheet offers it. */
enum class SoundOutput(val terminal: String) {
    BAR(TvSetting.TERMINAL_AUDIO_SYSTEM),
    TV(TvSetting.TERMINAL_SPEAKER),
    ;

    companion object {
        /** Null for the TV's other outputs (HDMI, speakers and HDMI together): neither choice, and never passed off as one. */
        fun of(terminal: String?): SoundOutput? = entries.firstOrNull { it.terminal == terminal }
    }
}

/** What the volume drives, and how loud a bar may come back. Pure. */
object SoundRoute {
    /** The bar's own sources: what it can play with the TV asleep. "tv" and "hdmi1" need the TV. */
    val BAR_OWN_SOURCES: Set<String> = setOf("bluetooth", "airplay2", "spotify")

    /**
     * Whether the volume drives the TV although a bar is set up: its output is the TV's own speakers.
     * With the TV off nothing plays there, and while it is out of reach a bar playing its own source
     * is what he hears. A TV out of reach otherwise keeps the volume: a press that goes nowhere is
     * better than one that turns up a silent bar.
     *
     * [terminal] is the output as last read, or last accepted by a TV that can't say. The TV's own
     * volume keys always follow its output, so even a stale "speakers" never moves a silent device.
     */
    fun volumeOnTv(terminal: String?, barAdded: Boolean, tvAdded: Boolean, tvPowered: Boolean?, barPlaysItself: Boolean): Boolean = when {
        !barAdded || !tvAdded || SoundOutput.of(terminal) != SoundOutput.TV -> false
        tvPowered == false -> false
        tvPowered == null -> !barPlaysItself
        else -> true
    }

    /**
     * The level to bring the bar down to as the sound comes back to it, or null when it may stay:
     * never above where it was when the sound left ([left]), nor above the [cap] in force.
     */
    fun returnLevel(now: Int?, left: Int?, cap: Int?): Int? {
        val limit = listOfNotNull(left, cap).minOrNull() ?: return null
        return limit.takeIf { now != null && now > it }
    }

    /** One TV step from [level], on its own scale; null when it is at the wall already. */
    fun tvStep(level: Int, delta: Int, max: Int): Int? = (level + delta).coerceIn(0, max).takeIf { it != level }
}
