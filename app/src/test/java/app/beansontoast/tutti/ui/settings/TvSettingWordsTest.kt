package app.beansontoast.tutti.ui.settings

import app.beansontoast.tutti.protocol.bravia.TvSettingCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every picture target the catalogue places has its own words, so none falls back to its raw name. */
class TvSettingWordsTest {

    @Test
    fun everyNamedTargetHasATitle() {
        assertTrue(TvSettingCatalog.namedTargets.size > 30)
        val missing = TvSettingCatalog.namedTargets.filter { TvSettingWords.target(it) == null }
        assertEquals(emptyList<String>(), missing)
    }

    /** The screenshot that started this (2026-10-26): every row it showed raw now has words. */
    @Test
    fun theRawRowsErwannSawAreNamed() {
        val seen = listOf(
            "advContrastEnhancer", "autoLuminanceLevel", "autoToneCurve", "autoWhiteBalance", "blackAdjust", "blackLevel",
            "motionflowClearness", "motionflowMode", "motionflowSmoothnessCamera", "motionflowSmoothnessFilm", "peakLuminance", "pixelShift",
        )
        assertEquals(emptyList<String>(), seen.filter { TvSettingWords.target(it) == null })
        for (target in listOf("blueBias", "blueGain", "magentaLightness", "magentaSaturation")) {
            assertNull(TvSettingWords.target(target))
            assertTrue(target, TvSettingCatalog.colourTarget(target) != null)
        }
        assertTrue(listOf("medium", "off", "custom", "cinema", "low").all { TvSettingWords.value(it) != null })
    }

    /** Sound and speakers (2026-10-26): every documented target and its values have words. */
    @Test
    fun soundAndSpeakerTargetsAndValuesAreNamed() {
        val targets = listOf("outputTerminal", "soundMode", "tvPosition", "subwooferLevel", "subwooferFreq", "subwooferPhase", "subwooferPower")
        assertEquals(emptyList<String>(), targets.filter { TvSettingWords.target(it) == null || !TvSettingCatalog.isNamed(it) })
        assertEquals(emptyList<String>(), listOf("tableTop", "wallMount", "normal", "reverse", "on", "off").filter { TvSettingWords.value(it) == null })
    }

    /** dev.14's screenshot (2026-10-26): the XR80's last raw rows have words, the offsets through their colour and part. */
    @Test
    fun theXr80LeftoversAreNamed() {
        assertEquals(emptyList<String>(), listOf("contentType", "sensorAutoAdjustment").filter { TvSettingWords.target(it) == null })
        for (target in listOf("redOffset", "greenOffset", "blueOffset")) {
            assertNull(TvSettingWords.target(target))
            assertEquals(target, TvSettingCatalog.Part.OFFSET, TvSettingCatalog.colourTarget(target)?.part)
        }
        assertTrue(listOf("video", "off", "on").all { TvSettingWords.value(it) != null })
    }

    @Test
    fun everyColourPartAndSectionHasWords() {
        TvSettingCatalog.Hue.entries.forEach { TvSettingWords.hue(it) }
        TvSettingCatalog.Part.entries.forEach { TvSettingWords.part(it) }
        val sections = TvSettingCatalog.PictureSection.entries.map { TvSettingWords.section(it) }
        assertEquals(sections.size, sections.toSet().size)
    }
}
