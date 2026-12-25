package com.openwatch.protocol

import java.nio.charset.StandardCharsets
import java.security.MessageDigest

/** HryFine file channel frames used for contacts and watch-face uploads (FF00/FF01/FF02). */
object HryOta {
    const val CMD_HEADER = 0xD5
    const val DATA_HEADER = 0xD6
    const val MAIN_CONTACT = 4
    const val MAIN_PAPER = 2
    const val MAIN_FACE = 5
    const val STAGE_START = 1
    const val STAGE_GROUP_CRC = 2
    const val STAGE_FILE_CRC = 3
    const val STAGE_REBOOT = 4

    /** CRC-8 with polynomial 0x31 as used by HryFine file uploads. */
    fun crc8(data: ByteArray): Int = crc8Update(0, data)

    fun crc8Update(initial: Int, data: ByteArray): Int {
        var crc = initial and 0xFF
        for (b in data) {
            crc = crc xor (b.toInt() and 0xFF)
            repeat(8) {
                crc = if ((crc and 0x80) != 0) {
                    ((crc shl 1) xor 0x31) and 0xFF
                } else {
                    (crc shl 1) and 0xFF
                }
            }
        }
        return crc and 0xFF
    }

    fun command(main: Int, second: Int, stage: Int, payload: ByteArray = ByteArray(0)): ByteArray {
        val frame = ByteArray(9 + payload.size)
        frame[0] = CMD_HEADER.toByte()
        frame[1] = main.toByte()
        frame[2] = second.toByte()
        frame[3] = stage.toByte()
        frame[6] = (payload.size shr 8).toByte()
        frame[7] = payload.size.toByte()
        payload.copyInto(frame, 8)
        var sum = 0
        for (b in frame) sum = (sum + (b.toInt() and 0xFF)) and 0xFF
        frame[frame.lastIndex] = sum.toByte()
        return frame
    }

    fun startFile(main: Int, second: Int, chunkMtu: Int, fileSize: Int): ByteArray {
        val mtu = chunkMtu.coerceIn(0, 0xFFFF)
        val payload = byteArrayOf(
            (mtu shr 8).toByte(),
            mtu.toByte(),
            (fileSize ushr 24).toByte(),
            (fileSize ushr 16).toByte(),
            (fileSize ushr 8).toByte(),
            fileSize.toByte(),
        )
        return command(main, second, STAGE_START, payload)
    }

    fun dataFrame(chunk: ByteArray): ByteArray {
        val frame = ByteArray(1 + chunk.size)
        frame[0] = DATA_HEADER.toByte()
        chunk.copyInto(frame, 1)
        return frame
    }

    /**
     * CRC-8 of one OTA group (reset for every group) and the cumulative file CRC-8,
     * as HryFine OTAUtils.sendData: `02` carries its own group's CRC, `03` the whole file.
     */
    fun groupCrcs(fileCrc: Int, chunks: List<ByteArray>): Pair<Int, Int> {
        var group = 0
        var file = fileCrc
        for (chunk in chunks) {
            group = crc8Update(group, chunk)
            file = crc8Update(file, chunk)
        }
        return group to file
    }

    fun groupCrc(main: Int, second: Int, crc: Int): ByteArray =
        command(main, second, STAGE_GROUP_CRC, byteArrayOf(crc.toByte()))

    fun fileCrc(main: Int, second: Int, crc: Int): ByteArray =
        command(main, second, STAGE_FILE_CRC, byteArrayOf(crc.toByte()))

    fun reboot(main: Int, second: Int): ByteArray = command(main, second, STAGE_REBOOT)

    /**
     * Contact file accepted by HryFine: MD5(body) followed by the contact table.
     * Body: count, three zero bytes, then four bytes per contact (offset/name/number
     * lengths), then UTF-8 "name+number" strings. An empty list sends a clear file.
     */
    fun buildContactsFile(contacts: List<Pair<String, String>>): ByteArray {
        require(contacts.size <= 50) { "At most 50 contacts are supported" }
        val names = contacts.map { it.first.toByteArray(StandardCharsets.UTF_8) }
        val numbers = contacts.map { it.second.toByteArray(StandardCharsets.UTF_8) }
        names.forEach { require(it.size <= 30) { "Contact name is longer than 30 bytes" } }
        numbers.forEach { require(it.size <= 20) { "Phone number is longer than 20 bytes" } }

        if (contacts.isEmpty()) {
            val body = byteArrayOf(0)
            return MessageDigest.getInstance("MD5").digest(body) + body
        }
        val count = contacts.size
        val headerSize = count * 4 + 2
        val strings = contacts.mapIndexed { i, _ ->
            String(names[i], StandardCharsets.UTF_8) + String(numbers[i], StandardCharsets.UTF_8)
        }.joinToString("").toByteArray(StandardCharsets.UTF_8)
        val body = ByteArray(headerSize + strings.size)
        body[0] = count.toByte()
        body[4] = names[0].size.toByte()
        body[5] = numbers[0].size.toByte()
        var offset = 0
        for (i in 1 until count) {
            offset += names[i - 1].size + numbers[i - 1].size
            val base = i * 4
            body[base + 2] = (offset and 0xFF).toByte()
            body[base + 3] = ((offset shr 8) and 0xFF).toByte()
            body[base + 4] = names[i].size.toByte()
            body[base + 5] = numbers[i].size.toByte()
        }
        strings.copyInto(body, headerSize)
        val digest = MessageDigest.getInstance("MD5").digest(body)
        return digest + body
    }
}

data class OtaStartParameters(
    val deviceMtu: Int,
    val sendIntervalMs: Int,
    val groupPackets: Int,
    val timeoutMs: Int,
)

sealed interface OtaResponse {
    data class Start(val parameters: OtaStartParameters) : OtaResponse
    data class Group(val ok: Boolean, val error: Int) : OtaResponse
    data class Finish(val ok: Boolean, val error: Int) : OtaResponse
    data class Error(val code: Int) : OtaResponse
    data class Unknown(val rawHex: String) : OtaResponse
}

class OtaResponseAssembler {
    private var buffer = ByteArray(0)

    fun feed(chunk: ByteArray): List<OtaResponse> {
        buffer += chunk
        val result = mutableListOf<OtaResponse>()
        while (buffer.isNotEmpty()) {
            if ((buffer[0].toInt() and 0xFF) != HryOta.CMD_HEADER) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            if (buffer.size < 8) break
            val payloadLength = ((buffer[6].toInt() and 0xFF) shl 8) or (buffer[7].toInt() and 0xFF)
            val total = payloadLength + 9
            if (buffer.size < total) break
            val frame = buffer.copyOfRange(0, total)
            buffer = buffer.copyOfRange(total, buffer.size)
            result += parse(frame)
        }
        return result
    }

    fun reset() {
        buffer = ByteArray(0)
    }

    private fun parse(frame: ByteArray): OtaResponse {
        val subtype = frame[3].toInt() and 0xFF
        return when (subtype) {
            0x81 -> {
                if (frame.size < 14) {
                    return OtaResponse.Error(frame.getOrNull(5)?.toInt()?.and(0xFF) ?: -1)
                }
                OtaResponse.Start(
                    OtaStartParameters(
                        deviceMtu = ((frame[8].toInt() and 0xFF) shl 8) or (frame[9].toInt() and 0xFF),
                        sendIntervalMs = ((frame[10].toInt() and 0xFF) shl 8) or (frame[11].toInt() and 0xFF),
                        groupPackets = frame[12].toInt() and 0xFF,
                        timeoutMs = (frame[13].toInt() and 0xFF) * 5000,
                    ),
                )
            }
            0x82 -> OtaResponse.Group(ok = (frame[5].toInt() and 0xFF) == 0, error = frame[5].toInt() and 0xFF)
            0x83 -> OtaResponse.Finish(ok = (frame[5].toInt() and 0xFF) == 0, error = frame[5].toInt() and 0xFF)
            else -> OtaResponse.Unknown(frame.joinToString(" ") { "%02X".format(it.toInt() and 0xFF) })
        }
    }
}
