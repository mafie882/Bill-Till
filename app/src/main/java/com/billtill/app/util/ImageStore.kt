package com.billtill.app.util

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.UUID

/**
 * Copies a picked photo into this app's own private storage so it keeps
 * working even if the original picture is later moved or deleted from
 * the user's gallery. Nothing here ever leaves the device.
 */
object ImageStore {
    private const val DIR_NAME = "product_images"
    const val BUSINESS_LOGO_DIR = "business_logo"

    private fun dir(context: Context, dirName: String = DIR_NAME): File =
        File(context.filesDir, dirName).apply { if (!exists()) mkdirs() }

    /** Copies [uri] into internal storage and returns the new file's absolute path. */
    fun copyToInternal(context: Context, uri: Uri, dirName: String = DIR_NAME): String? {
        return try {
            val outFile = File(dir(context, dirName), "${UUID.randomUUID()}.jpg")
            context.contentResolver.openInputStream(uri)?.use { input ->
                outFile.outputStream().use { output -> input.copyTo(output) }
            }
            outFile.absolutePath
        } catch (e: Exception) {
            null
        }
    }

    /**
     * Makes an independent copy of an already-stored photo and returns the
     * new path (null if there was no photo or it can't be read). Two
     * products must never share one file: replacing the photo on one
     * deletes the old file, which would blank the other's picture.
     */
    fun duplicate(context: Context, path: String?, dirName: String = DIR_NAME): String? {
        if (path.isNullOrBlank()) return null
        return try {
            val source = File(path)
            if (!source.exists()) {
                null
            } else {
                val outFile = File(dir(context, dirName), "${UUID.randomUUID()}.jpg")
                source.copyTo(outFile)
                outFile.absolutePath
            }
        } catch (e: Exception) {
            null
        }
    }

    /** Best-effort delete of a previously stored photo (e.g. when replaced or the product is deleted). */
    fun delete(path: String?) {
        if (path.isNullOrBlank()) return
        try {
            File(path).takeIf { it.exists() }?.delete()
        } catch (e: Exception) {
            // Not worth surfacing — a leftover file on disk is harmless.
        }
    }
}
