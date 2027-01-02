package app.beansontoast.tutti.protocol.sound

import app.beansontoast.tutti.protocol.bravia.TvSetting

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
     * [output] is [SoundTruth]'s. The TV's own volume keys always follow its output, so even a
     * mistaken "speakers" never moves a silent device.
     */
    fun volumeOnTv(output: SoundOutput?, barAdded: Boolean, tvAdded: Boolean, tvPowered: Boolean?, barPlaysItself: Boolean): Boolean = when {
        !barAdded || !tvAdded || output != SoundOutput.TV -> false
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

/**
 * Whether the TV reports a volume of its own over Remote v2, as seen beside each output it has
 * itself reported. Once the two differ, the remote link alone tells the output, and at once.
 */
data class RangeMemory(val onBar: Boolean? = null, val onTv: Boolean? = null) {
    fun learn(output: SoundOutput, hasRange: Boolean): RangeMemory = when (output) {
        SoundOutput.BAR -> copy(onBar = hasRange)
        SoundOutput.TV -> copy(onTv = hasRange)
    }

    fun tell(hasRange: Boolean): SoundOutput? = when {
        onBar == null || onTv == null || onBar == onTv -> null
        hasRange == onTv -> SoundOutput.TV
        else -> SoundOutput.BAR
    }
}

/** Everything that says something of where the sound comes out. Null is always "no word". */
data class SoundSigns(
    /** `getSoundSettings` `outputTerminal`, the last one heard. */
    val read: String? = null,
    /** [read] is from a TV that is on and answering IP control now. */
    val readLive: Boolean = false,
    /** Remote v2 reports a volume range; false is its `0/0`. */
    val hasRange: Boolean? = null,
    /** `getVolumeInformation`: true when the TV gave its speakers' level, false when it refused (RPC 500). Asked only without [read]. */
    val speakerAnswers: Boolean? = null,
    /** What he last chose here, or the TV last took or reported. */
    val chosen: String? = null,
    val ranges: RangeMemory = RangeMemory(),
)

/** [output] is what the volume follows; only a [sure] one may be shown as a fact. [other]: a known output that is neither. */
data class SoundVerdict(val output: SoundOutput? = null, val sure: Boolean = false, val other: String? = null)

/**
 * Which word wins (Erwann, 2027-01-01: « le volume marchait pas parce que le volume était sur la
 * soundbar mais en fait l'output était sur la télé »). In order:
 * 1. the TV's own `outputTerminal`, live: the one source that names the output;
 * 2. the remote link's volume range, on a TV whose range was seen to differ between the two;
 * 3. the range and `getVolumeInformation` agreeing, on a TV that never names its output;
 * 4. what was last chosen or heard: it drives the volume, and is never shown as a fact.
 */
object SoundTruth {
    fun decide(signs: SoundSigns): SoundVerdict {
        if (signs.readLive && signs.read != null) {
            val output = SoundOutput.of(signs.read)
            return SoundVerdict(output, sure = true, other = signs.read.takeIf { output == null })
        }
        signs.hasRange?.let { signs.ranges.tell(it) }?.let { return SoundVerdict(it, sure = true) }
        if (signs.hasRange != null && signs.hasRange == signs.speakerAnswers) {
            return SoundVerdict(if (signs.hasRange) SoundOutput.TV else SoundOutput.BAR, sure = true)
        }
        return SoundVerdict(SoundOutput.of(signs.chosen ?: signs.read))
    }

    /** One line for the event log and the diagnostic: every source beside what it led to. No name, no address. */
    fun line(signs: SoundSigns, verdict: SoundVerdict, volumeOnTv: Boolean, bar: String): String = buildString {
        append("sound: output read ").append(signs.read?.let { if (signs.readLive) it else "$it (not live)" } ?: "nothing")
        append("; remote volume ").append(word(signs.hasRange, "has a range", "0/0"))
        append("; speaker volume ").append(word(signs.speakerAnswers, "answered", "refused"))
        append("; last chosen or heard ").append(signs.chosen ?: "nothing")
        append("; range learnt on bar ").append(word(signs.ranges.onBar, "yes", "no")).append(", on tv ").append(word(signs.ranges.onTv, "yes", "no"))
        append("; ").append(bar)
        append("; so ").append(verdict.other ?: verdict.output?.name?.lowercase() ?: "unknown").append(if (verdict.sure) "" else " (not sure)")
        append(", volume drives the ").append(if (volumeOnTv) "tv" else "bar")
    }

    private fun word(value: Boolean?, yes: String, no: String): String = when (value) {
        true -> yes
        false -> no
        null -> "unknown"
    }
}
