package com.billtill.app.util

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Loads a stored photo at about the size it is shown. A camera photo decoded
 * in full takes around 50 MB, more than a cheap phone can spare for one
 * product tile. The file itself is never changed.
 */
object ProductPhotos {
    // In kilobytes. An eighth of what the app may use.
    private val cache = object : LruCache<String, Bitmap>((Runtime.getRuntime().maxMemory() / 1024 / 8).toInt()) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    // Decoding needs memory of its own, so a screenful of photos doesn't decode all at once.
    private val decoding = Semaphore(2)

    /** The photo at [path], shrunk to suit a box of [width] x [height] pixels, or null if it can't be read. */
    suspend fun load(path: String, width: Int, height: Int): Bitmap? = withContext(Dispatchers.IO) {
        decoding.withPermit {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withPermit null
                val sample = photoSampleSize(bounds.outWidth, bounds.outHeight, width, height)
                val key = "$path|${File(path).lastModified()}|$sample"
                cache.get(key)
                    ?: BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })
                        ?.also { cache.put(key, it) }
            } catch (e: Exception) {
                null
            } catch (e: OutOfMemoryError) {
                cache.evictAll()
                null
            }
        }
    }
}
