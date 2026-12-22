package io.kud.tutti.controller

import org.junit.Assert.assertEquals
import org.junit.Test

class PhoneVolumeTest {
    @Test
    fun `a configured bar takes the buttons, with or without a tv`() {
        assertEquals(PhoneVolume.BAR, PhoneVolume.target(hasBar = true, hasTv = true))
        assertEquals(PhoneVolume.BAR, PhoneVolume.target(hasBar = true, hasTv = false))
    }

    @Test
    fun `without a bar the tv takes them`() {
        assertEquals(PhoneVolume.TV, PhoneVolume.target(hasBar = false, hasTv = true))
    }

    @Test
    fun `with nothing configured the phone keeps its own volume`() {
        assertEquals(PhoneVolume.PHONE, PhoneVolume.target(hasBar = false, hasTv = false))
    }
}
