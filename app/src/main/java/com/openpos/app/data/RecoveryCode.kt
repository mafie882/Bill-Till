package com.openpos.app.data

import com.openpos.app.util.latinDigits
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

    /** Makes a new code (the old one stops working) and returns it, formatted, to show once. */
    fun createNew(context: Context): String {
        val code = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })
        val salt = ByteArray(16).also { random.nextBytes(it) }
        SettingsPrefs.setRecoveryCodeHash(context, salt.toHex() + ":" + digest(salt, code).toHex())
        return code.chunked(4).joinToString("-")
    }

    /** True if [typed] is this phone's code. Case, spaces and dashes don't matter. */
    fun matches(context: Context, typed: String): Boolean {
        val stored = SettingsPrefs.recoveryCodeHash(context) ?: return false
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
