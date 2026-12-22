package io.kud.tutti.controller

/** What the phone's volume buttons drive while the remote is in front. */
enum class PhoneVolume {
    BAR,
    TV,
    PHONE,
    ;

    companion object {
        /**
         * The quick surfaces' rule: the bar when one is configured, else the TV. The TV takes its own
         * volume keys and passes them on to whatever plays its sound, an AV receiver included.
         */
        fun target(hasBar: Boolean, hasTv: Boolean): PhoneVolume = when {
            hasBar -> BAR
            hasTv -> TV
            else -> PHONE
        }
    }
}
