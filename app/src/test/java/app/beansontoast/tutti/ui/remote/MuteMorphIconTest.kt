package app.beansontoast.tutti.ui.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MuteMorphIconTest {

    @Test
    fun unmutedRestHasFullWavesAndNoSlash() {
        val spec = muteWaveSpec(innerWave = 1f, outerWave = 1f, slash = 0f)
        assertEquals(1f, spec.innerAlpha, 0.001f)
        assertEquals(1f, spec.outerAlpha, 0.001f)
        assertEquals(0f, spec.slashProgress, 0.001f)
        assertTrue(spec.outerRadius > spec.innerRadius)
    }

    @Test
    fun mutedRestHidesWavesAndDrawsFullSlash() {
        val spec = muteWaveSpec(innerWave = 0f, outerWave = 0f, slash = 1f)
        assertEquals(0f, spec.innerAlpha, 0.001f)
        assertEquals(0f, spec.outerAlpha, 0.001f)
        assertEquals(1f, spec.slashProgress, 0.001f)
    }

    @Test
    fun overshootClampsAlphaWithinUnitRange() {
        val spec = muteWaveSpec(innerWave = 1.2f, outerWave = 1.15f, slash = -0.2f)
        assertEquals(1f, spec.innerAlpha, 0.001f)
        assertEquals(1f, spec.outerAlpha, 0.001f)
        assertEquals(0f, spec.slashProgress, 0.001f)
        assertTrue(spec.outerRadius > 6.8f)
    }
}
