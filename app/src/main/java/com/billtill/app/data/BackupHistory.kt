package com.billtill.app.data

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * A log of every backup export and import made on THIS phone: when, which
 * file, what went in or came back, and whether it worked — so the owner can
 * see when the last good backup was made and what an import changed.
 *
 * Kept in its own preferences file, outside [SettingsPrefs], on purpose: a
 * restore replaces every setting with the backup's copy, and this log has to
 * survive that (the restore itself gets logged). For the same reason it is
 * not put into backups — it describes this phone, not the shop's data.
 */
object BackupHistory {
    const val EXPORT = "EXPORT"
    const val IMPORT = "IMPORT"

    /** Every field nullable: Gson ignores Kotlin defaults when it reads the log back. */
    data class Entry(
        /** [EXPORT] or [IMPORT]. */
        val kind: String? = null,
        val at: Long? = null,
        val fileName: String? = null,
        val success: Boolean? = null,
        /** What the file held (export) or what was restored (import), one line per part. */
        val lines: List<String>? = null,
        val error: String? = null,
        /** For an import: when the backup file itself was made, if it says. */
        val backupMadeAt: Long? = null
    ) {
        val isExport: Boolean get() = kind == EXPORT
        val ok: Boolean get() = success == true
    }

    private const val PREFS_NAME = "billtill_backup_history"
    private const val KEY_ENTRIES = "entries"
    private const val MAX_ENTRIES = 50

    private val gson = Gson()
    private val listType = object : TypeToken<List<Entry>>() {}.type

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Newest first. Empty if nothing was logged yet (or the log couldn't be read). */
    fun all(context: Context): List<Entry> {
        val raw = prefs(context).getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            gson.fromJson<List<Entry>>(raw, listType).orEmpty().filter { it.at != null }
        } catch (e: Exception) {
            emptyList()
        }
    }

    /** Adds [entry] at the top, keeping the newest [MAX_ENTRIES]. */
    @Synchronized
    fun add(context: Context, entry: Entry) {
        val updated = (listOf(entry) + all(context)).take(MAX_ENTRIES)
        prefs(context).edit().putString(KEY_ENTRIES, gson.toJson(updated, listType)).apply()
    }

    fun clear(context: Context) {
        prefs(context).edit().remove(KEY_ENTRIES).apply()
    }

    /** The file's name as the file picker shows it (e.g. "BillTill-backup-2026-12-11-1502.zip"), if it can be read. */
    fun displayName(context: Context, uri: Uri): String? = try {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst() && !c.isNull(0)) c.getString(0) else null
        }
    } catch (e: Exception) {
        null
    } ?: uri.lastPathSegment?.substringAfterLast('/')
}
