package io.kud.tutti.platform.data

import io.kud.tutti.protocol.resume.ResumePoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class ResumeStoreTest {
    @get:Rule val folder = TemporaryFolder()

    @Test
    fun `a point comes back as written, and null erases the file`() {
        val file = File(folder.root, "resume.json")
        val store = ResumeStore(file)
        assertNull(store.read())
        val point = ResumePoint(packageName = "com.example.films", videoId = "abcdefghijk", positionSec = 42, seenAt = 7L)
        store.write(point)
        assertEquals(point, store.read())
        store.write(null)
        assertFalse(file.exists())
    }

    @Test
    fun `a file that can't be read is deleted`() {
        val file = File(folder.root, "resume.json").apply { writeText("not json") }
        assertNull(ResumeStore(file).read())
        assertFalse(file.exists())
    }
}
