package com.worddaily.chatnotifications

import android.content.Context
import android.util.AtomicFile
import java.io.File

/** Separate from notification history and all backed-up preferences. Android
 * excludes noBackupFilesDir from automatic backup and device transfer. */
internal class LifecycleStateStore(context: Context) {
    internal val file = File(context.noBackupFilesDir, "worddaily_device_lifecycle_v1.json")
    fun read(): String? = synchronized(lock) {
        val atomic = AtomicFile(file)
        if (!file.exists() && !File(file.path + ".bak").exists()) return@synchronized null
        require(file.length() <= MAX_BYTES && File(file.path + ".bak").length() <= MAX_BYTES) { "Lifecycle storage exceeds bound" }
        val bytes = atomic.readFully()
        require(bytes.size <= MAX_BYTES) { "Lifecycle storage exceeds bound" }
        String(bytes, Charsets.UTF_8)
    }
    fun write(state: String) = synchronized(lock) {
        val bytes = state.toByteArray(Charsets.UTF_8)
        require(bytes.size <= MAX_BYTES) { "Lifecycle storage exceeds bound" }
        file.parentFile?.mkdirs()
        val atomic = AtomicFile(file)
        val output = atomic.startWrite()
        try { output.write(bytes); atomic.finishWrite(output) }
        catch (error: Exception) { atomic.failWrite(output); throw error }
    }
    companion object { private val lock = Any(); private const val MAX_BYTES = 32768 }
}
