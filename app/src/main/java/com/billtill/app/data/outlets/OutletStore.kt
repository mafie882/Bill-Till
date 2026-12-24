package com.billtill.app.data.outlets

import com.billtill.app.R
import com.billtill.app.i18n.str
import android.content.Context
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream

/**
 * The outlets' day files, as the main shop received them: one plain file per
 * shop and day under `files/outlet_days/<CODE>/<yyyy-MM-dd>.json`. Kept as
 * files, not database tables, on purpose: they are copies of what each outlet
 * already holds, and keeping them out of the shop's own database means they
 * can never touch its sales, stock or schema.
 *
 * A file's name is its shop and day, so importing the same day again replaces
 * it instead of counting it twice.
 */
object OutletStore {
    private const val DIR = "outlet_days"
    private const val MAX_BYTES = 25 * 1024 * 1024

    /** The only paths a backup zip may write into [DIR], so a crafted file can't reach anything else. */
    val ENTRY = Regex("^outlet_days/([A-Z0-9]{2,6})/(\\d{4}-\\d{2}-\\d{2})\\.json$")

    private val CODE = Regex("^[A-Z0-9]{2,6}$")

    class ImportResult(val ok: Boolean, val message: String)

    fun root(context: Context): File = File(context.filesDir, DIR)

    private fun fileFor(context: Context, code: String, day: String) =
        File(File(root(context), code), "$day.json")

    // ---------------------------------------------------------------- import

    /**
     * Reads one day file from [input] and stores it. [label] names the file in
     * the message. A file from this phone's own shop ([ownCode]), a file that
     * isn't a day file, and a file older than the copy already held are all
     * refused with a message saying why.
     */
    fun importFrom(context: Context, label: String, input: InputStream, ownCode: String): ImportResult {
        // A file under the size limit can still be more than a cheap phone can hold.
        val bytes: ByteArray
        val file: OutletDayFile?
        try {
            bytes = readLimited(input) ?: return ImportResult(false, str(R.string.import_too_big, label))
            file = parse(bytes)
        } catch (e: IOException) {
            return ImportResult(false, str(R.string.import_read_error, label, e.message ?: "read error"))
        } catch (e: OutOfMemoryError) {
            return ImportResult(false, str(R.string.import_too_big, label))
        }
        val code = file?.shopCode.orEmpty()
        val day = file?.day.orEmpty()
        when {
            file == null || file.kind != OutletDays.KIND ->
                return ImportResult(false, str(R.string.import_not_day_file, label))
            (file.formatVersion ?: 0) < 1 || (file.formatVersion ?: 0) > OutletDays.FORMAT_VERSION ->
                return ImportResult(false, str(R.string.import_newer_version, label))
            !CODE.matches(code) ->
                return ImportResult(false, str(R.string.import_no_code, label))
            !OutletDays.isValid(day) ->
                return ImportResult(false, str(R.string.import_no_day, label))
            code == ownCode ->
                return ImportResult(false, str(R.string.import_own_shop, label, code))
        }

        val target = fileFor(context, code, day)
        val existing = if (target.isFile) load(context, code, day) else null
        val summary = str(R.string.import_summary, code, day, file!!.sales.orEmpty().size)
        if (existing != null && (existing.exportedAt ?: 0L) > (file.exportedAt ?: 0L)) {
            return ImportResult(true, str(R.string.import_kept_newer, label, summary))
        }

        val temp = File(target.parentFile, "$day.json.tmp")
        return try {
            target.parentFile?.mkdirs()
            temp.writeBytes(bytes)
            // A rename replaces the old file in one step. If it fails, the old
            // file stays as it was: it is never deleted first.
            if (!temp.renameTo(target)) throw IOException("rename failed")
            ImportResult(true, if (existing == null) str(R.string.import_added, label, summary) else str(R.string.import_updated, label, summary))
        } catch (e: IOException) {
            temp.delete()
            ImportResult(false, str(R.string.import_save_error, label, e.message ?: "write error"))
        }
    }

    /** All of [input], or null if it is bigger than [MAX_BYTES]. */
    private fun readLimited(input: InputStream): ByteArray? {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (total > MAX_BYTES) return null
            out.write(buffer, 0, n)
        }
        return out.toByteArray()
    }

    private fun parse(bytes: ByteArray): OutletDayFile? = try {
        parseOutletDayFile(String(bytes, Charsets.UTF_8))
    } catch (e: Exception) {
        null
    }

    // ------------------------------------------------------------------ read

    /** Codes of every shop that has sent at least one file, sorted. */
    fun shops(context: Context): List<String> =
        root(context).listFiles()
            ?.filter { it.isDirectory && CODE.matches(it.name) }
            ?.map { it.name }
            ?.sorted()
            .orEmpty()

    /** The days [code] has sent a file for, oldest first. */
    fun days(context: Context, code: String): List<String> {
        if (!CODE.matches(code)) return emptyList()
        return File(root(context), code).listFiles()
            ?.map { it.name }
            ?.filter { it.endsWith(".json") }
            ?.map { it.removeSuffix(".json") }
            ?.filter { OutletDays.isValid(it) }
            ?.sorted()
            .orEmpty()
    }

    fun load(context: Context, code: String, day: String): OutletDayFile? {
        if (!CODE.matches(code) || !OutletDays.isValid(day)) return null
        val file = fileFor(context, code, day)
        if (!file.isFile) return null
        return try {
            parse(file.readBytes())
        } catch (e: IOException) {
            null
        }
    }

    // ---------------------------------------------------------------- backup

    /** Every stored file with its name inside a backup zip, for BackupManager. */
    fun entries(context: Context): List<Pair<String, File>> =
        shops(context).flatMap { code ->
            days(context, code).map { day -> "$DIR/$code/$day.json" to fileFor(context, code, day) }
        }

    /**
     * Replaces everything stored with the files [entryNames] staged under
     * [staging] (a restored backup), and returns how many were put back. The
     * new set is built beside the old one and swapped in at the end, so a
     * failure half-way leaves the old files alone. If the backup listed files
     * but none could be read, nothing is replaced and -1 is returned.
     */
    fun replaceAll(context: Context, staging: File, entryNames: List<String>): Int {
        val fresh = File(context.filesDir, "$DIR.new")
        fresh.deleteRecursively()
        fresh.mkdirs()
        var count = 0
        for (entry in entryNames) {
            val match = ENTRY.matchEntire(entry) ?: continue
            val staged = File(staging, entry)
            if (!staged.isFile) continue
            val target = File(File(fresh, match.groupValues[1]), "${match.groupValues[2]}.json")
            target.parentFile?.mkdirs()
            staged.copyTo(target, overwrite = true)
            count++
        }
        if (entryNames.isNotEmpty() && count == 0) {
            fresh.deleteRecursively()
            return -1
        }
        val old = root(context)
        old.deleteRecursively()
        if (!fresh.renameTo(old)) {
            fresh.copyRecursively(old, overwrite = true)
            fresh.deleteRecursively()
        }
        return count
    }
}
