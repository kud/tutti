package io.kud.tutti.platform.data

import android.content.Context
import io.kud.tutti.protocol.resume.ResumePoint
import java.io.File

/**
 * The one [ResumePoint], in a file of its own under `noBackupFilesDir`: viewing data, so it stays
 * out of Android's backup, the synced settings and the exported file, which all read [TuttiStore].
 */
class ResumeStore(private val file: File) {
    constructor(context: Context) : this(File(context.noBackupFilesDir, "resume.json"))

    /** Null when there is none, or when it can't be read (then it is deleted). */
    fun read(): ResumePoint? {
        if (!file.exists()) return null
        return runCatching { StoreJson.decodeFromString(ResumePoint.serializer(), file.readText()) }
            .onFailure { file.delete() }
            .getOrNull()
    }

    /** Null erases it. A write that fails costs the button after a restart, nothing else. */
    fun write(point: ResumePoint?) {
        if (point == null) {
            file.delete()
        } else {
            runCatching { file.writeText(StoreJson.encodeToString(ResumePoint.serializer(), point)) }
        }
    }
}
