package app.beansontoast.tutti.platform.data

import android.content.Context
import app.beansontoast.tutti.protocol.resume.ResumePoint
import app.beansontoast.tutti.protocol.resume.ResumeRecord
import kotlinx.serialization.json.JsonObject
import java.io.File

/**
 * The one [ResumeRecord], in a file of its own under `noBackupFilesDir`: viewing data, so it stays
 * out of Android's backup, the synced settings and the exported file, which all read [TuttiStore].
 */
class ResumeStore(private val file: File) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "resume.json"))

    /** Empty when there is none, or when it can't be read (then it is deleted). */
    fun read(): ResumeRecord {
        if (!file.exists()) return ResumeRecord()
        return runCatching {
            val json = StoreJson.parseToJsonElement(file.readText()) as JsonObject
            // Up to 0.3.7 the file held the point on offer and nothing else.
            if ("seenAt" in json) {
                ResumeRecord(kept = StoreJson.decodeFromJsonElement(ResumePoint.serializer(), json))
            } else {
                StoreJson.decodeFromJsonElement(ResumeRecord.serializer(), json)
            }
        }.onFailure { file.delete() }.getOrDefault(ResumeRecord())
    }

    /** An empty record erases the file. A write that fails costs the button after a restart, nothing else. */
    fun write(record: ResumeRecord) {
        if (record.empty) {
            file.delete()
        } else {
            runCatching { file.writeText(StoreJson.encodeToString(ResumeRecord.serializer(), record)) }
        }
    }
}
