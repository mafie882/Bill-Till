package com.billtill.app.data

import net.lingala.zip4j.exception.ZipException
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

class BackupZipTest {
    private val json = "{\"parts\":[\"SALES\"],\"note\":\"৳ বাংলা\"}".toByteArray()
    private val photo = ByteArray(100_000) { (it % 251).toByte() }

    private fun zip(password: String?): ByteArray {
        val out = ByteArrayOutputStream()
        BackupZip.Writer(out, password).use { w ->
            w.entry("billtill-backup.json") { it.write(json) }
            w.entry("files/product_images/a.jpg") { it.write(photo) }
        }
        return out.toByteArray()
    }

    private fun unzip(bytes: ByteArray, password: String?): Map<String, ByteArray> {
        val found = LinkedHashMap<String, ByteArray>()
        BackupZip.read(ByteArrayInputStream(bytes), password) { name, stream ->
            found[name] = stream.readBytes()
            true
        }
        return found
    }

    private fun check(password: String?) {
        val found = unzip(zip(password), password)
        assertEquals(listOf("billtill-backup.json", "files/product_images/a.jpg"), found.keys.toList())
        assertArrayEquals(json, found["billtill-backup.json"])
        assertArrayEquals(photo, found["files/product_images/a.jpg"])
    }

    @Test fun plainZipRoundTrips() = check(null)

    @Test fun passwordZipRoundTrips() = check("secret 123 ৳")

    @Test fun onlyThePasswordZipIsMarkedEncrypted() {
        assertTrue(BackupZip.isZip(zip(null)))
        assertFalse(BackupZip.isEncrypted(zip(null)))
        assertTrue(BackupZip.isEncrypted(zip("secret1")))
    }

    @Test fun wrongPasswordIsReported() {
        val error = assertThrows(ZipException::class.java) { unzip(zip("secret1"), "secret2") }
        assertEquals(ZipException.Type.WRONG_PASSWORD, error.type)
    }
}
