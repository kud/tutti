package app.beansontoast.tutti.platform.data

import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import app.beansontoast.tutti.di.preferencesStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The upgrade to the remembered TV output (`AppPrefs.tvSoundOutput`), on a real DataStore file:
 * `prefs` as the builds before it wrote it, literally. Values are invented.
 */
class UpgradeSoundOutputTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val key = stringPreferencesKey("prefs")

    private val before =
        """{"vibration":"ESSENTIALS","theme":"DARK","onboarded":true,"lastBarVolume":18,"volumeGuard":true,""" +
            """"volumeGuardLevel":40,"volumePresets":[12,null,30],"sleepFade":false}"""

    private fun decode(json: String): AppPrefs = StoreJson.decodeFromString(AppPrefs.serializer(), json)

    @Test
    fun `settings survive, and the output is unknown until the TV says`() = runBlocking {
        val tutti = preferencesStore { File(folder.root, "tutti.preferences_pb") }
        tutti.edit { it[key] = before }
        val read = decode(tutti.data.first()[key]!!)
        assertNull(read.tvSoundOutput)
        tutti.edit { it[key] = StoreJson.encodeToString(AppPrefs.serializer(), read.copy(tvSoundOutput = "speaker")) }
        val again = decode(tutti.data.first()[key]!!)
        assertEquals("speaker", again.tvSoundOutput)
        assertEquals(read, again.copy(tvSoundOutput = null))
        assertEquals(18, again.lastBarVolume)
        assertEquals(40, again.volumeGuardLevel)
        assertEquals(listOf(12, null, 30), again.volumePresets)
    }
}
