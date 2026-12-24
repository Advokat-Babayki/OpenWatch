package com.openwatch.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import com.openwatch.core.ScannedWatch
import com.openwatch.core.WatchKind
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch

class WatchScanner(private val context: Context) {

    @SuppressLint("MissingPermission")
    fun scan(durationMs: Long = 12_000): Flow<ScannedWatch> = callbackFlow {
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val scanner = manager?.adapter?.bluetoothLeScanner
        if (scanner == null) {
            close(IllegalStateException("Bluetooth LE scanner unavailable"))
            return@callbackFlow
        }
        val seen = mutableSetOf<String>()

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device
                val record = result.scanRecord
                val name = runCatching { device.name }.getOrNull()
                    ?: record?.deviceName
                if (name.isNullOrBlank()) return
                if (!seen.add(device.address)) return
                val vband = isVBand(name, record?.serviceUuids?.map { it.uuid }, record?.bytes)
                trySend(
                    ScannedWatch(
                        address = device.address,
                        name = name,
                        rssi = result.rssi,
                        likelyHryFine = !vband && isLikelyHryFine(name),
                        kind = if (vband) WatchKind.VBAND else WatchKind.HRYFINE,
                    ),
                )
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("Scan failed: $errorCode"))
            }
        }

        try {
            scanner.startScan(null, ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build(), callback)
        } catch (error: SecurityException) {
            close(error)
            return@callbackFlow
        }
        val timeout = launch {
            delay(durationMs)
            close()
        }
        awaitClose {
            timeout.cancel()
            runCatching { scanner.stopScan(callback) }
        }
    }

    /** U77Plus: service 6E40FC00 в scan response, manufacturer data с company id 0x0016 (`FF 16 00`), имя U77*. */
    private fun isVBand(name: String, serviceUuids: List<java.util.UUID>?, raw: ByteArray?): Boolean {
        if (serviceUuids?.any { it.toString().startsWith("6e40fc00") } == true) return true
        if (raw != null) {
            for (i in 0 until raw.size - 2) {
                if (raw[i].toInt() and 0xFF == 0xFF && raw[i + 1].toInt() and 0xFF == 0x16 && raw[i + 2].toInt() == 0x00) return true
            }
        }
        val upper = name.uppercase()
        return upper.startsWith("U77") || upper.contains("V BAND")
    }

    private fun isLikelyHryFine(name: String): Boolean {
        val lower = name.lowercase()
        return listOf("watch", "band", "fit", "hry", "smart").any { lower.contains(it) }
    }
}
