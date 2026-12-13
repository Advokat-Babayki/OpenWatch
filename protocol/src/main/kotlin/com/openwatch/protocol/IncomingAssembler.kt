package com.openwatch.protocol

sealed interface Incoming {
    data class Frame(val frame: HryFrame) : Incoming
    data class Ack(val ack: HryAck) : Incoming
}

/**
 * Reassembles DF/FD frames from BLE notifications. Handles split frames, concatenated frames,
 * noise before a magic byte and invalid checksums (resynchronises one byte at a time).
 */
class IncomingAssembler(private val maxFrameSize: Int = 1024) {
    private var buffer = ByteArray(0)

    fun feed(data: ByteArray): List<Incoming> {
        if (data.isNotEmpty()) {
            val merged = ByteArray(buffer.size + data.size)
            buffer.copyInto(merged)
            data.copyInto(merged, buffer.size)
            buffer = merged
        }
        val result = mutableListOf<Incoming>()
        while (buffer.isNotEmpty()) {
            val start = buffer.indexOfFirst { (it.toInt() and 0xFF) == Hry.MAGIC || (it.toInt() and 0xFF) == Hry.ACK_MAGIC }
            if (start < 0) {
                buffer = ByteArray(0)
                break
            }
            if (start > 0) buffer = buffer.copyOfRange(start, buffer.size)
            if (buffer.size < 4) break

            val declared = ((buffer[1].toInt() and 0xFF) shl 8) or (buffer[2].toInt() and 0xFF)
            val total = declared + 4
            if (total < 9 || total > maxFrameSize) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            if (buffer.size < total) break

            val candidate = buffer.copyOfRange(0, total)
            if (HryCodec.checksum(candidate) != (candidate[3].toInt() and 0xFF)) {
                buffer = buffer.copyOfRange(1, buffer.size)
                continue
            }
            when (candidate[0].toInt() and 0xFF) {
                Hry.MAGIC -> HryCodec.decode(candidate)?.let { result += Incoming.Frame(it) }
                Hry.ACK_MAGIC -> HryCodec.decodeAck(candidate)?.let { result += Incoming.Ack(it) }
            }
            buffer = buffer.copyOfRange(total, buffer.size)
        }
        return result
    }

    fun reset() {
        buffer = ByteArray(0)
    }
}
