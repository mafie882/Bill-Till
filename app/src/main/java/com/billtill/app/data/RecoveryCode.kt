package com.billtill.app.data

import com.billtill.app.util.latinDigits
import android.content.Context
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * The way back in when every admin PIN is forgotten while the PIN lock is on.
 *
 * The code is shown once, when it's made, for the owner to write down. Only a
 * salted SHA-256 hash is stored (in SettingsPrefs), so the code can't be read
 * back from this phone or from a backup file. Typing it on the lock screen
 * lets you set a new PIN for an admin account — nothing is deleted.
 */
object RecoveryCode {
    // No 0/O, 1/I/L: nothing that's easy to misread from paper.
    private const val ALPHABET = "23456789ABCDEFGHJKMNPQRSTUVWXYZ"
    private const val LENGTH = 12 // about 59 bits: far too many to guess
    private val random = SecureRandom()

    fun isSetUp(context: Context): Boolean = SettingsPrefs.recoveryCodeHash(context) != null

    /**
     * A fresh code, formatted (XXXX-XXXX-XXXX) to show once. Nothing is stored:
     * the phone's code only changes when [store] is called, after the owner
     * has said they wrote it down. A screen turned half-way loses the code,
     * and then the old one must still work.
     */
    fun newCode(): String =
        String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] }).chunked(4).joinToString("-")

    /** Makes [formatted] (from [newCode]) this phone's code: the old one stops working. */
    fun store(context: Context, formatted: String) {
        SettingsPrefs.setRecoveryCodeHash(context, hashOf(formatted))
    }

    /** "salt:hash" for [code]; case, spaces and dashes don't matter. Never the code itself. */
    fun hashOf(code: String): String {
        val salt = ByteArray(16).also { random.nextBytes(it) }
        return salt.toHex() + ":" + digest(salt, normalize(code)).toHex()
    }

    /** True if [typed] is this phone's code. Case, spaces and dashes don't matter. */
    fun matches(context: Context, typed: String): Boolean =
        matchesHash(SettingsPrefs.recoveryCodeHash(context), typed)

    /** True if [typed] belongs to the stored "salt:hash" [stored] (null or damaged: false). */
    fun matchesHash(stored: String?, typed: String): Boolean {
        if (stored == null) return false
        val parts = stored.split(":")
        if (parts.size != 2) return false
        val salt = parts[0].hexToBytes() ?: return false
        val expected = parts[1].hexToBytes() ?: return false
        return MessageDigest.isEqual(expected, digest(salt, normalize(typed)))
    }

    private fun normalize(typed: String): String = typed.latinDigits().uppercase().filter { it in ALPHABET }

    private fun digest(salt: ByteArray, code: String): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            update(salt)
            digest(code.toByteArray(Charsets.UTF_8))
        }

    private fun ByteArray.toHex(): String =
        joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }

    private fun String.hexToBytes(): ByteArray? {
        if (length % 2 != 0) return null
        val bytes = ByteArray(length / 2)
        for (i in bytes.indices) {
            val value = substring(i * 2, i * 2 + 2).toIntOrNull(16) ?: return null
            bytes[i] = value.toByte()
        }
        return bytes
    }
}
