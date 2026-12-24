package com.billtill.app.util

import java.io.File

/**
 * The app's cache folders for files that carry shop data out of the app: the
 * day file and catalog the owner shares (customers, dues, staff PINs) sit in
 * `backups/`, and a restore unpacks into `restore-<time>/`. Android clears the
 * cache only when it needs the space, so these are removed here.
 */
object ShareCache {
    const val DIR = "backups"
    private const val RESTORE_PREFIX = "restore-"
    private const val STALE_AFTER_MS = 24L * 60 * 60 * 1000

    /** True for a file last changed more than a day before [now]. */
    fun isStale(lastModified: Long, now: Long): Boolean = now - lastModified > STALE_AFTER_MS

    /** The folder to write a file to share into, emptied first: only the newest file is kept. */
    fun freshDir(cacheDir: File): File {
        val dir = File(cacheDir, DIR).apply { mkdirs() }
        dir.listFiles()?.forEach { it.deleteRecursively() }
        return dir
    }

    /** Removes shared files and leftover restore folders more than a day old. Run at start-up. */
    fun sweep(cacheDir: File, now: Long) {
        File(cacheDir, DIR).listFiles()?.forEach { if (isStale(it.lastModified(), now)) it.deleteRecursively() }
        cacheDir.listFiles()?.forEach {
            if (it.isDirectory && it.name.startsWith(RESTORE_PREFIX) && isStale(it.lastModified(), now)) {
                it.deleteRecursively()
            }
        }
    }
}
