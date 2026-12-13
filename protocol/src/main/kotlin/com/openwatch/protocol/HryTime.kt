package com.openwatch.protocol

import java.time.LocalDateTime

object HryTime {
    fun encode(dateTime: LocalDateTime): ByteArray {
        val year = dateTime.year - 2000
        require(year in 0..63) { "Year out of protocol range: ${dateTime.year}" }
        val month = dateTime.monthValue
        val day = dateTime.dayOfMonth
        val hour = dateTime.hour
        val minute = dateTime.minute
        val second = dateTime.second
        return byteArrayOf(
            (((year shl 2) + ((month and 0xFF) shr 2)) and 0xFF).toByte(),
            ((((month and 3) shl 6) + (day shl 1) + (hour shr 4)) and 0xFF).toByte(),
            ((((hour and 15) shl 4) + (minute shr 2)) and 0xFF).toByte(),
            ((((minute and 3) shl 6) + second) and 0xFF).toByte(),
        )
    }

    fun decode(bytes: ByteArray): LocalDateTime? {
        if (bytes.size != 4) return null
        val b0 = bytes[0].toInt() and 0xFF
        val b1 = bytes[1].toInt() and 0xFF
        val b2 = bytes[2].toInt() and 0xFF
        val b3 = bytes[3].toInt() and 0xFF
        val year = 2000 + (b0 shr 2)
        val month = ((b0 and 0x03) shl 2) or (b1 shr 6)
        val day = (b1 shr 1) and 0x1F
        val hour = ((b1 and 0x01) shl 4) or (b2 shr 4)
        val minute = ((b2 and 0x0F) shl 2) or (b3 shr 6)
        val second = b3 and 0x3F
        return runCatching { LocalDateTime.of(year, month, day, hour, minute, second) }.getOrNull()
    }
}
