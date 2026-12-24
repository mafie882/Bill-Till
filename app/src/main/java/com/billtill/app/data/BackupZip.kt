package com.billtill.app.data

import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod
import java.io.Closeable
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import net.lingala.zip4j.io.inputstream.ZipInputStream as LockedZipInputStream
import net.lingala.zip4j.io.outputstream.ZipOutputStream as LockedZipOutputStream

/**
 * The zip of a backup, with or without a password. Without one it is written
 * and read as before; with one, every file in it is AES-256 encrypted (7-Zip
 * and the like can open it with the password). Plain Kotlin, unit-tested.
 */
object BackupZip {
    /** Bytes needed from the start of a file to tell what it is. */
    const val HEAD_SIZE = 8

    fun isZip(head: ByteArray): Boolean =
        head.size >= 4 && head[0] == 'P'.code.toByte() && head[1] == 'K'.code.toByte() &&
            head[2] == 3.toByte() && head[3] == 4.toByte()

    /** Bit 0 of the first file's flags says it is encrypted. */
    fun isEncrypted(head: ByteArray): Boolean =
        head.size >= HEAD_SIZE && isZip(head) && (head[6].toInt() and 1) != 0

    class Writer(out: OutputStream, password: String?) : Closeable {
        private val plain: ZipOutputStream?
        private val locked: LockedZipOutputStream?

        init {
            if (password.isNullOrEmpty()) {
                plain = ZipOutputStream(out)
                locked = null
            } else {
                plain = null
                locked = LockedZipOutputStream(out, password.toCharArray())
            }
        }

        fun entry(name: String, write: (OutputStream) -> Unit) {
            if (locked != null) {
                val params = ZipParameters()
                params.fileNameInZip = name
                params.isEncryptFiles = true
                params.encryptionMethod = EncryptionMethod.AES
                params.aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                locked.putNextEntry(params)
                write(locked)
                locked.closeEntry()
            } else {
                val zip = plain!!
                zip.putNextEntry(ZipEntry(name))
                write(zip)
                zip.closeEntry()
            }
        }

        override fun close() {
            plain?.close()
            locked?.close()
        }
    }

    /**
     * Calls [onEntry] for each file until it returns false. A wrong password
     * throws zip4j's ZipException of type WRONG_PASSWORD. [input] is left open.
     */
    fun read(input: InputStream, password: String?, onEntry: (String, InputStream) -> Boolean) {
        if (password.isNullOrEmpty()) {
            val zip = ZipInputStream(input)
            while (true) {
                val entry = zip.nextEntry ?: return
                if (!entry.isDirectory && !onEntry(entry.name, zip)) return
            }
        } else {
            val zip = LockedZipInputStream(input, password.toCharArray())
            while (true) {
                val header = zip.nextEntry ?: return
                if (!header.isDirectory && !onEntry(header.fileName, zip)) return
            }
        }
    }
}
