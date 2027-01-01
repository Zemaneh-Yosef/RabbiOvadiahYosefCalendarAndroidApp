package com.ej.rovadiahyosefcalendar.classes.netz

import java.io.File
import java.util.concurrent.Executor
import java.util.concurrent.Executors

/** One disk budget per cache, shared by the preview, full render and individual ground queries. */
internal class TileMaintenance(private val root: File, private val executor: Executor,
                               private val cap: Long = 150L * 1024 * 1024) {
    companion object {
        private val worker = Executors.newSingleThreadExecutor { r -> Thread(r, "netz-cache").apply { isDaemon = true } }
        // Keep the disk budget across renders even when every TerrainTiles instance has been collected.
        private val roots = mutableMapOf<File, TileMaintenance>()

        @Synchronized fun forRoot(root: File) = roots.getOrPut(root.absoluteFile) { TileMaintenance(root.absoluteFile, worker) }
        internal fun awaitIdle() { worker.submit {}.get() }
    }

    private var users = 0
    private var version: String? = null
    private var prune = false
    private var queued = false
    private var bytes = 0L
    private var budget = 0L // measure existing disk usage after the first write
    private var dirty = false

    @Synchronized fun begin(key: String?) {
        users++
        if (key != null && key != version) {
            version = key
            prune = true
        }
    }

    @Synchronized fun end() {
        users--
        schedule()
    }

    @Synchronized fun written(size: Int) {
        bytes += size
        dirty = true
        schedule()
    }

    private fun schedule() {
        if (users != 0 || queued || !(prune || (dirty && bytes >= budget))) return
        queued = true
        executor.execute(::run)
    }

    private fun run() {
        val keep: String?
        val shouldTrim: Boolean
        synchronized(this) {
            if (users != 0) {
                queued = false // the last reader will reschedule
                return
            }
            keep = if (prune) version else null
            shouldTrim = dirty && bytes >= budget
            if (shouldTrim) {
                bytes = 0
                dirty = false
            }
        }
        var failed = false
        try {
            if (keep != null) pruneVersions(keep)
            if (shouldTrim) trim()
        } catch (_: Exception) {
            failed = true // retry on the next access, never spin on a broken filesystem
            synchronized(this) { if (shouldTrim) { budget = 0; dirty = true } }
        } finally {
            synchronized(this) {
                queued = false
                if (!failed) schedule()
            }
        }
    }

    private fun pruneVersions(keep: String) {
        val server = File(root, "dem-server")
        val folders = server.listFiles() ?: if (server.exists()) throw java.io.IOException() else emptyArray()
        for (folder in folders) {
            if (folder.name == keep) continue
            // Rename under the lock so an arriving render never races recursive deletion of its own directory.
            val retired = synchronized(this) {
                if (users != 0 || version != keep) return
                if (folder.name.startsWith(".retired-")) folder else {
                    val dest = File(server, ".retired-" + java.util.UUID.randomUUID())
                    if (!folder.renameTo(dest)) throw java.io.IOException()
                    dest
                }
            }
            if (!retired.deleteRecursively()) throw java.io.IOException()
        }
        synchronized(this) { if (version == keep) prune = false }
    }

    private fun trim() {
        val files = root.walkTopDown().onFail { _, error -> throw error }
            .filter { it.isFile && it.extension != "tmp" }
            .map { it to it.length() }.toList()
        var total = files.sumOf { it.second }
        if (total > cap) {
            val oldest = files.map { (file, size) -> Triple(file, size, file.lastModified()) }.sortedBy { it.third }
            for ((file, size, stamp) in oldest) {
                if (total <= cap * 9 / 10) break
                synchronized(this) {
                    if (users != 0) {
                        budget = 0
                        dirty = true
                        return
                    }
                    if (file.lastModified() == stamp && file.delete()) total -= size
                }
            }
        }
        // Writes during the walk are counted separately, conservatively. Avoid a scan on every render.
        synchronized(this) { budget = (cap - total).coerceAtLeast(1) }
    }
}
