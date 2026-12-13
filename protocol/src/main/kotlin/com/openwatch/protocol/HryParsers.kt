package com.openwatch.protocol

import com.openwatch.core.DeviceInfo
import com.openwatch.core.Feature
import com.openwatch.core.Features
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import java.util.Locale

object HryParsers {
    fun features(payload: ByteArray): Features? {
        if (payload.size < 27) return null
        val block = payload.copyOfRange(0, 27)
        return Features(
            rawHex = Hry.hex(block),
            enabled = Feature.entries.filter { it.isEnabled(block) }.toSet(),
        )
    }

    fun deviceInfo(payload: ByteArray): DeviceInfo? {
        if (payload.size < 3) return null
        var offset = 0
        val versionLength = payload[offset].toInt() and 0xFF
        offset += 1
        if (offset + versionLength > payload.size) return null
        val version = String(payload, offset, versionLength, Charsets.UTF_8)
        offset += versionLength
        if (offset >= payload.size) return DeviceInfo(firmware = version)

        // Some firmwares put a length byte before the project, some start the project directly.
        // The captured V1.38 firmware starts with 'E' (0x45), which is not a valid length here.
        val remaining = payload.size - offset
        val candidateLength = payload[offset].toInt() and 0xFF
        val project = if (candidateLength in 1 until remaining) {
            String(payload, offset + 1, candidateLength, Charsets.UTF_8)
        } else {
            String(payload, offset, remaining, Charsets.UTF_8)
        }
        return DeviceInfo(firmware = version, project = project.ifBlank { null })
    }

    fun watchFaces(payload: ByteArray): WatchFaces? {
        if (payload.size < 9) return null
        val count = payload[0].toInt() and 0xFF
        val active = payload.copyOfRange(1, 9).toHex()
        val codes = mutableListOf<String>()
        var offset = 9
        while (codes.size < 5 && offset + 8 <= payload.size) {
            codes += payload.copyOfRange(offset, offset + 8).toHex()
            offset += 8
        }
        val backgroundLimit = if (payload.size >= offset + 4) payload.copyOfRange(offset, offset + 4).toUnsignedLong() else null
        val faceLimit = if (payload.size >= offset + 8) payload.copyOfRange(offset + 4, offset + 8).toUnsignedLong() else null
        return WatchFaces(
            count = count,
            activeCode = active,
            codes = codes,
            backgroundLimitBytes = backgroundLimit,
            faceLimitBytes = faceLimit,
        )
    }

    fun event(frame: HryFrame): WatchEvent {
        return when (frame.command) {
            Hry.CMD_CONTROL -> when (frame.key) {
                0x01 -> WatchEvent.FindPhone
                0x02 -> WatchEvent.CameraCapture
                0x03 -> WatchEvent.CameraOpen
                0x04 -> WatchEvent.CameraClose
                0x0A, 0x0B -> WatchEvent.MediaPlayPause
                0x0C -> WatchEvent.MediaPrevious
                0x0D -> WatchEvent.MediaNext
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            Hry.CMD_ACTIVITY -> when (frame.key) {
                0x02 -> WatchEvent.ActivityBlock(Hry.hex(frame.payload))
                0x08 -> WatchEvent.RawFrame(frame.command, frame.key, "")
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            Hry.CMD_SETTINGS -> when (frame.key) {
                Hry.KEY_HEART_RATE -> WatchEvent.HeartRateRaw(Hry.hex(frame.payload))
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
        }
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

    private fun ByteArray.toUnsignedLong(): Long {
        var value = 0L
        for (byte in this) value = (value shl 8) or (byte.toLong() and 0xFF)
        return value
    }
}
