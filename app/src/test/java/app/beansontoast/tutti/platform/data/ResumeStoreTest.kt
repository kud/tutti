package app.beansontoast.tutti.platform.data

import app.beansontoast.tutti.protocol.resume.ResumePoint
import app.beansontoast.tutti.protocol.resume.ResumeRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ResumeStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `a point comes back as written, and an empty record erases the file`() {
        val file = File(folder.root, "resume.json")
        val store = ResumeStore(file)
        assertTrue(store.read().empty)
        val point = ResumePoint(packageName = "com.example.films", videoId = "abcdefghijk", positionSec = 42, seenAt = 7L)
        val record = ResumeRecord(kept = point, seen = ResumePoint(source = "extInput:hdmi?port=2", seenAt = 9L), seenOn = true)
        store.write(record)
        assertEquals(record, store.read())
        store.write(ResumeRecord())
        assertFalse(file.exists())
    }

    /** The file 0.3.7 wrote, copied literally: the point alone. Values are invented. */
    @Test
    fun `the upgrade keeps the point an older build left`() {
        val file = File(folder.root, "resume.json").apply {
            writeText("""{"packageName":"com.example.films","videoId":"abcdefghijk","positionSec":42,"seenAt":7}""")
        }
        val store = ResumeStore(file)
        val point = ResumePoint(packageName = "com.example.films", videoId = "abcdefghijk", positionSec = 42, seenAt = 7L)
        assertEquals(ResumeRecord(kept = point), store.read())
        store.write(store.read())
        assertEquals(ResumeRecord(kept = point), store.read())
    }

    @Test
    fun `a file that can't be read is deleted`() {
        val file = File(folder.root, "resume.json").apply { writeText("not json") }
        assertTrue(ResumeStore(file).read().empty)
        assertFalse(file.exists())
    }
}
