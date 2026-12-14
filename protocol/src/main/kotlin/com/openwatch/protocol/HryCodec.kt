package com.openwatch.protocol

import java.util.Locale

object Hry {
    const val MAGIC: Int = 0xDF
    const val ACK_MAGIC: Int = 0xFD
    const val VERSION: Int = 0x01

    const val CMD_SETTINGS = 0x02
    const val CMD_ACTIVITY = 0x05
    const val CMD_CONTROL = 0x0C
    const val CMD_FACE = 0x0F
    const val CMD_FEATURES = 0x19
    const val CMD_INFO = 0xF3
    const val CMD_FUNCTION = 0x1A

    const val KEY_TIME = 0x01
    const val KEY_ALARM = 0x02
    const val KEY_PROFILE = 0x04
    const val KEY_WEARING = 0x06
    const val KEY_VIBRATION = 0x08
    const val KEY_RAISE_WAKE = 0x09
    const val KEY_FIND_WATCH = 0x0B
    const val KEY_CAMERA = 0x0C
    const val KEY_HEART_RATE = 0x0D
    const val KEY_SLEEP_MONITOR = 0x0F
    const val KEY_CALL = 0x11
    const val KEY_NOTIFICATION = 0x12
    const val KEY_DND = 0x14
    const val KEY_AUTO_HEART = 0x16
    const val KEY_HOUR_FORMAT = 0x1A
    const val KEY_WEATHER = 0x1D
    const val KEY_SOS = 0x1F
    const val KEY_LANGUAGE = 0x15
    const val KEY_WATER = 0x21
    const val KEY_WEATHER_7 = 0x23
    const val KEY_USER_NAME = 0x24
    const val KEY_STEP_GOAL = 0x03
    const val KEY_POWER_SAVE_QUERY = 0x07
    const val KEY_POWER_SAVE_SET = 0x09
    /** HryFine KEY_SETTING_SEDENTARY_REMIND = 5 (decimal). */
    const val KEY_SEDENTARY = 0x05
    /** Read-only sedentary query, HryFine command 20 (0x14). */
    const val KEY_SEDENTARY_QUERY = 0x14
    /** HryFine KEY_SETTING_NEW_REMIND = 34 (0x22). */
    const val KEY_NOTIFICATION_FILTER = 0x22

    fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

    fun hexCompact(bytes: ByteArray): String =
        bytes.joinToString("") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

    fun parseHex(text: String): ByteArray {
        val clean = text.replace(" ", "").replace("\n", "").replace("\r", "")
        require(clean.length % 2 == 0) { "Hex string must have even length" }
        return ByteArray(clean.length / 2) { i ->
            clean.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
    }
}

data class HryFrame(
    val command: Int,
    val key: Int,
    val payload: ByteArray = ByteArray(0),
    val version: Int = Hry.VERSION,
    val lengthAnomaly: Boolean = false,
)

data class HryAck(
    val command: Int,
    val key: Int,
    val auxiliary: Int,
    val status: Int,
) {
    val isSuccess: Boolean get() = status == 0x01
}

object HryCodec {
    fun encode(
        command: Int,
        key: Int,
        payload: ByteArray = ByteArray(0),
        version: Int = Hry.VERSION,
    ): ByteArray {
        require(payload.size <= 0xFFFF) { "Payload too large" }
        require(command in 0..0xFF && key in 0..0xFF && version in 0..0xFF)
        val length = payload.size + 5
        val frame = ByteArray(9 + payload.size)
        frame[0] = Hry.MAGIC.toByte()
        frame[1] = (length shr 8).toByte()
        frame[2] = length.toByte()
        frame[3] = 0
        frame[4] = command.toByte()
        frame[5] = version.toByte()
        frame[6] = key.toByte()
        frame[7] = (payload.size shr 8).toByte()
        frame[8] = payload.size.toByte()
        payload.copyInto(frame, 9)
        frame[3] = checksum(frame, skipIndex = 3).toByte()
        return frame
    }

    fun encode(frame: HryFrame): ByteArray = encode(frame.command, frame.key, frame.payload, frame.version)

    fun checksum(bytes: ByteArray, skipIndex: Int = 3): Int {
        var sum = 0
        for (i in bytes.indices) {
            if (i == skipIndex) continue
            sum += bytes[i].toInt() and 0xFF
        }
        return sum and 0xFF
    }

    fun decode(bytes: ByteArray): HryFrame? {
        if (bytes.size < 9 || (bytes[0].toInt() and 0xFF) != Hry.MAGIC) return null
        val declaredLength = ((bytes[1].toInt() and 0xFF) shl 8) or (bytes[2].toInt() and 0xFF)
        if (declaredLength + 4 != bytes.size) return null
        if (checksum(bytes) != (bytes[3].toInt() and 0xFF)) return null

        val payloadLength = ((bytes[7].toInt() and 0xFF) shl 8) or (bytes[8].toInt() and 0xFF)
        val actualPayloadLength = bytes.size - 9
        val anomaly = payloadLength != actualPayloadLength
        val payload = bytes.copyOfRange(9, bytes.size)
        return HryFrame(
            command = bytes[4].toInt() and 0xFF,
            version = bytes[5].toInt() and 0xFF,
            key = bytes[6].toInt() and 0xFF,
            payload = payload,
            lengthAnomaly = anomaly,
        )
    }

    fun decodeAck(bytes: ByteArray): HryAck? {
        if (bytes.size != 9 || (bytes[0].toInt() and 0xFF) != Hry.ACK_MAGIC) return null
        if (checksum(bytes) != (bytes[3].toInt() and 0xFF)) return null
        return HryAck(
            command = bytes[4].toInt() and 0xFF,
            key = bytes[5].toInt() and 0xFF,
            auxiliary = ((bytes[6].toInt() and 0xFF) shl 8) or (bytes[7].toInt() and 0xFF),
            status = bytes[8].toInt() and 0xFF,
        )
    }

    /**
     * Query replies often use a different key than the request:
     * 09/00 -> 09/09, 08/00 -> 08/10, 0F/01 -> 0F/09, 05/0A -> 05/02.
     * Matching by command alone can consume an unsolicited frame from a
     * different query; these are the known request/reply pairs.
     */
    fun expectedResponseKeys(command: Int, key: Int): Set<Int> = when (command to key) {
        // Captured: F3/00 -> F3/F3, 11/00 -> 11/11.
        0xF3 to 0x00 -> setOf(0xF3)
        0x19 to 0x00 -> setOf(0x00)
        0x09 to 0x00 -> setOf(0x09)
        0x08 to 0x00 -> setOf(0x10)
        0x05 to 0x0A -> setOf(0x02)
        0x05 to 0x01 -> setOf(0x07, 0x02, 0x08)
        0x05 to 0x04 -> setOf(0x04)
        0x05 to 0x0D -> setOf(0x04)
        0x0F to 0x01 -> setOf(0x09)
        0x0F to 0x04 -> setOf(0x05)
        0x13 to 0x01 -> setOf(0x01, 0x13)
        0x11 to 0x00 -> setOf(0x11)
        0x20 to 0x00 -> setOf(0x20)
        0x12 to 0x00 -> setOf(0x12, 0x00)
        0x14 to 0x00 -> setOf(0x14, 0x00)
        0x1A to 0x07 -> setOf(0x08, 0x09, 0x07)
        else -> setOf(key)
    }

    fun encodeAck(command: Int, key: Int, status: Int = 1, auxiliary: Int = 0): ByteArray {
        val ack = byteArrayOf(
            Hry.ACK_MAGIC.toByte(),
            0,
            0x05,
            0,
            command.toByte(),
            key.toByte(),
            (auxiliary shr 8).toByte(),
            auxiliary.toByte(),
            status.toByte(),
        )
        ack[3] = checksum(ack).toByte()
        return ack
    }
}
