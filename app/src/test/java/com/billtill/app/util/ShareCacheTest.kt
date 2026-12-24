package com.billtill.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ShareCacheTest {
    private val day = 24L * 60 * 60 * 1000

    private fun cache(): File = Files.createTempDirectory("cache").toFile()

    @Test fun staleMeansMoreThanADayOld() {
        assertFalse(ShareCache.isStale(1000, 1000 + day))
        assertTrue(ShareCache.isStale(1000, 1001 + day))
    }

    @Test fun aFreshFolderKeepsNothingFromBefore() {
        val cache = cache()
        val dir = File(cache, "backups").apply { mkdirs() }
        File(dir, "old.json").writeText("x")
        File(dir, "sub").apply { mkdirs() }.let { File(it, "a").writeText("y") }
        val fresh = ShareCache.freshDir(cache)
        assertEquals(dir, fresh)
        assertEquals(0, fresh.listFiles()?.size)
        cache.deleteRecursively()
    }

    @Test fun sweepRemovesOnlyOldSharedFilesAndOldRestoreFolders() {
        val cache = cache()
        val now = 100 * day
        val dir = File(cache, "backups").apply { mkdirs() }
        val oldFile = File(dir, "old.json").apply { writeText("x"); setLastModified(now - 2 * day) }
        val newFile = File(dir, "new.json").apply { writeText("x"); setLastModified(now - 1000) }
        val oldRestore = File(cache, "restore-1").apply { mkdirs(); setLastModified(now - 2 * day) }
        val newRestore = File(cache, "restore-2").apply { mkdirs(); setLastModified(now - 1000) }
        val other = File(cache, "bills").apply { mkdirs(); setLastModified(now - 2 * day) }
        ShareCache.sweep(cache, now)
        assertFalse(oldFile.exists())
        assertTrue(newFile.exists())
        assertFalse(oldRestore.exists())
        assertTrue(newRestore.exists())
        assertTrue(other.exists())
        cache.deleteRecursively()
    }
}
