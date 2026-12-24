package com.billtill.app.util

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothSocket
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

/**
 * Talks to a thermal receipt printer over classic Bluetooth SPP (the
 * profile almost every cheap receipt printer speaks). No network, no
 * pairing flow of our own — the user pairs the printer once in Android's
 * Bluetooth settings, and we just pick it from the already-bonded list.
 */
object BtPrinter {
    // Standard Serial Port Profile UUID — the same one every ESC/POS
    // Bluetooth printer and every "generic" SPP app uses.
    private val SPP_UUID: UUID = UUID.fromString("00001101-0000-1000-8000-00805F9B34FB")

    private const val CHUNK = 2048

    data class PairedPrinter(val name: String, val address: String)

    /** Bluetooth is there but switched off, so no paired printer can be listed or reached. */
    @SuppressLint("MissingPermission") // caller checks BLUETOOTH_CONNECT first
    fun isOff(): Boolean = BluetoothAdapter.getDefaultAdapter()?.isEnabled == false

    @SuppressLint("MissingPermission") // caller checks BLUETOOTH_CONNECT first
    fun pairedDevices(context: Context): List<PairedPrinter> {
        val adapter = BluetoothAdapter.getDefaultAdapter() ?: return emptyList()
        if (!adapter.isEnabled) return emptyList()
        return try {
            adapter.bondedDevices
                .map { PairedPrinter(it.name ?: it.address, it.address) }
                .sortedBy { it.name }
        } catch (e: SecurityException) {
            emptyList()
        }
    }

    /**
     * Stops a Bluetooth scan that is running, so it can't slow the connection
     * down. On Android 12+ that needs BLUETOOTH_SCAN, which the app never asks
     * for (it doesn't scan; printers are paired in Android's own settings).
     * Without it the scan is left alone: asking anyway throws, and used to make
     * every print fail.
     */
    @SuppressLint("MissingPermission")
    private fun stopScan(context: Context, adapter: BluetoothAdapter) {
        if (Build.VERSION.SDK_INT >= 31 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) !=
            PackageManager.PERMISSION_GRANTED
        ) return
        try {
            adapter.cancelDiscovery()
        } catch (_: SecurityException) {
        }
    }

    @SuppressLint("MissingPermission")
    suspend fun print(context: Context, address: String, bytes: ByteArray): Result<Unit> =
        withContext(Dispatchers.IO) {
            var socket: BluetoothSocket? = null
            try {
                val adapter = BluetoothAdapter.getDefaultAdapter()
                    ?: return@withContext Result.failure(IOException("No Bluetooth adapter on this device"))
                val device: BluetoothDevice = adapter.getRemoteDevice(address)
                stopScan(context, adapter)
                socket = device.createRfcommSocketToServiceRecord(SPP_UUID)
                socket.connect()
                socket.outputStream.use { out ->
                    // A picture bill is tens of kilobytes: feed it in pieces and let the
                    // printer drain before closing, or its end gets cut off.
                    for (offset in bytes.indices step CHUNK) {
                        out.write(bytes, offset, minOf(CHUNK, bytes.size - offset))
                        out.flush()
                        if (bytes.size > CHUNK) delay(10)
                    }
                    delay((bytes.size / 16L).coerceIn(300L, 4000L))
                }
                Result.success(Unit)
            } catch (e: IOException) {
                Result.failure(e)
            } catch (e: SecurityException) {
                Result.failure(e)
            } finally {
                try {
                    socket?.close()
                } catch (_: IOException) {
                }
            }
        }
}
