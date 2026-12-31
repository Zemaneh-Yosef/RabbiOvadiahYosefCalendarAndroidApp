package com.ej.rovadiahyosefcalendar.classes.netz

import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class TileMaintenanceTest {
    @get:Rule val folder = TemporaryFolder()
    private val jobs = ArrayDeque<Runnable>()
    private fun cache() = TileMaintenance(folder.root, { jobs.addLast(it) }, 100)

    @Test fun overlappingVersionsAndQueuedPrune() {
        val root = folder.root
        assertSame(TileMaintenance.forRoot(root), TileMaintenance.forRoot(root))
        val cache = cache()
        val old = File(root, "dem-server/v-old/tile").apply { parentFile!!.mkdirs(); writeText("old") }
        val fresh = File(root, "dem-server/v-new/tile").apply { parentFile!!.mkdirs(); writeText("new") }
        cache.begin("v-old")
        cache.end()
        cache.begin("v-new")
        jobs.removeFirst().run()
        assertTrue(old.exists() && fresh.exists())
        cache.end()
        jobs.removeFirst().run()
        assertFalse(old.exists())
        assertTrue(fresh.exists())
        cache.begin("v-new")
        cache.end()
        assertTrue(jobs.isEmpty())
    }

    @Test fun failedPruneRetriesOnNextAccess() {
        val cache = cache()
        val blocked = folder.newFile("dem-server")
        cache.begin("v-new")
        cache.end()
        jobs.removeFirst().run()
        assertTrue(jobs.isEmpty())
        assertTrue(blocked.delete())
        val old = File(blocked, "v-old").apply { mkdirs() }
        cache.begin("v-new")
        cache.end()
        jobs.removeFirst().run()
        assertFalse(old.exists())
    }

    @Test fun scansOnlyWhenNeededAndPreservesTemporaryFiles() {
        val cache = cache()
        val old = folder.newFile("old").apply { writeBytes(ByteArray(60)); setLastModified(1000) }
        cache.written(60)
        jobs.removeFirst().run()
        cache.written(10)
        assertTrue(jobs.isEmpty())
        val tmp = folder.newFile("partial.tmp").apply { writeBytes(ByteArray(200)) }
        val fresh = folder.newFile("fresh").apply { writeBytes(ByteArray(55)) }
        cache.written(55)
        cache.written(1)
        assertEquals(1, jobs.size)
        jobs.removeFirst().run()
        assertFalse(old.exists())
        assertTrue(tmp.exists() && fresh.exists())
        assertTrue(jobs.isEmpty())
    }
}
