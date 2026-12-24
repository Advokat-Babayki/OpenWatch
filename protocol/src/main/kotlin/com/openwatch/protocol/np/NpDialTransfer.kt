package com.openwatch.protocol

/**
 * Загрузка своего фона циферблата на V Band / U77Plus (живой захват 2026-12-25, docs/vband-custom-dial.md).
 *
 * Картинка: width×height (обычно 240×240) RGB565, row-major, каждый пиксель little-endian.
 * Чанк (20 байт, Write Command в FC20): [0x68][idx_hi][idx_lo][16 байт данных][0x00].
 * ACK на чанки часы не шлют — темп ~60 чанков/с. Конец: [0x68, 0xFF, 0xFF, 0x00] → notify
 * [0xE8, 0xFF, 0xFF, 0x01]; затем [0x69, style, dateSwitch] → notify [0xE9, 0x01].
 */
object NpDialTransfer {
    const val CHUNK_DATA_BYTES = 16
    const val SEND_INTERVAL_MS = 17L

    fun chunkCount(rgb565Size: Int): Int = (rgb565Size + CHUNK_DATA_BYTES - 1) / CHUNK_DATA_BYTES

    /** Один 20-байтный чанк; хвост последнего чанка дополняется нулями. */
    fun chunk(index: Int, rgb565: ByteArray): ByteArray {
        val out = ByteArray(20)
        out[0] = 0x68
        out[1] = (index shr 8).toByte()
        out[2] = index.toByte()
        val start = index * CHUNK_DATA_BYTES
        val len = minOf(CHUNK_DATA_BYTES, rgb565.size - start).coerceAtLeast(0)
        if (len > 0) System.arraycopy(rgb565, start, out, 3, len)
        return out
    }

    fun endFrame(): ByteArray = byteArrayOf(0x68, 0xFF.toByte(), 0xFF.toByte(), 0x00)

    /** 69 <style: 0 number/1 point> <dateSwitch>. */
    fun styleFrame(style: Int, dateSwitch: Boolean): ByteArray =
        byteArrayOf(0x69, style.toByte(), (if (dateSwitch) 1 else 0).toByte())

    fun isEndAck(frame: ByteArray): Boolean =
        frame.size >= 4 && (frame[0].toInt() and 0xFF) == 0xE8 &&
            (frame[1].toInt() and 0xFF) == 0xFF && (frame[2].toInt() and 0xFF) == 0xFF &&
            (frame[3].toInt() and 0xFF) == 0x01

    fun isStyleAck(frame: ByteArray): Boolean =
        frame.size >= 2 && (frame[0].toInt() and 0xFF) == 0xE9 && (frame[1].toInt() and 0xFF) == 0x01

    /** ARGB-пиксели (как из Bitmap.getPixels) → RGB565 little-endian. */
    fun rgb565Le(pixels: IntArray): ByteArray {
        val out = ByteArray(pixels.size * 2)
        for (i in pixels.indices) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val v = ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
            out[i * 2] = (v and 0xFF).toByte()
            out[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        return out
    }
}
