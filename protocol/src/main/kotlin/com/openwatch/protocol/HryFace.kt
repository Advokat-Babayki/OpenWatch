package com.openwatch.protocol

import com.openwatch.core.Features

/** Раскладка своего циферблата HryFine: блок 127×90 в точке (timeX, timeY), цвет RGB565, виджеты 0..4. */
data class HryFaceLayout(
    val timeX: Int,
    val timeY: Int,
    val color: Int,
    val aboveTime: Int,
    val belowTime: Int,
) {
    fun clampTo(width: Int, height: Int): HryFaceLayout = copy(
        timeX = timeX.coerceIn(0, (width - HryFace.BLOCK_WIDTH).coerceAtLeast(0)),
        timeY = timeY.coerceIn(0, (height - HryFace.BLOCK_HEIGHT).coerceAtLeast(0)),
        color = color and 0xFFFF,
        aboveTime = aboveTime.coerceIn(0, 4),
        belowTime = belowTime.coerceIn(0, 4),
    )
}

/**
 * HryFine DIY watch-face background helpers (docs/protocol-research.md §16.1).
 *
 * Backgrounds are encoded as PAR when 2A28 advertises `is565Bmp`, otherwise as the
 * RLE `watchBg.bin` format. `0F/05` saves the face code and time layout and tells
 * the watch a new background should be pushed (`bgUpdate=1`); the watch then asks
 * for it with `0F/06 <01>`, and the app uploads the file over FF00 (main=2, second=1).
 */
object HryFace {
    const val BLOCK_WIDTH = 127
    const val BLOCK_HEIGHT = 90

    fun defaultLayout(width: Int, height: Int): HryFaceLayout = HryFaceLayout(
        timeX = ((width - BLOCK_WIDTH) / 2).coerceAtLeast(0),
        timeY = ((height - BLOCK_HEIGHT) / 2).coerceAtLeast(0),
        color = 0xFFFF,
        aboveTime = 4,
        belowTime = 1,
    ).clampTo(width, height)

    fun encodeBackground(
        pixels: IntArray,
        width: Int,
        height: Int,
        is565Bmp: Boolean,
    ): ByteArray =
        if (is565Bmp) HryPar.encode(pixels, width, height) else HryRle.encode(pixels, width, height)

    /**
     * Official HryFine compresses PAR photos as JPEG in 5-point steps (95..5) until the
     * encoded background fits 0F/09; RLE is sent as-is.
     */
    fun encodeBackgroundWithinLimit(
        pixels: IntArray,
        width: Int,
        height: Int,
        is565Bmp: Boolean,
        limitBytes: Long?,
        recompressJpeg: (pixels: IntArray, quality: Int) -> IntArray,
    ): ByteArray {
        var current = pixels
        var encoded = encodeBackground(current, width, height, is565Bmp)
        if (!is565Bmp || limitBytes == null) return encoded
        var quality = 100
        while (encoded.size.toLong() > limitBytes && quality > 5) {
            quality = (quality - 5).coerceAtLeast(5)
            current = recompressJpeg(current, quality)
            encoded = encodeBackground(current, width, height, is565Bmp)
        }
        return encoded
    }

    /** Official HryFine 3.8.26 size table for the 2A28 resolution ratio. */
    fun screenSize(features: Features?): Pair<Int, Int> {
        val raw = features?.rawHex?.let { runCatching { Hry.parseHex(it) }.getOrNull() } ?: return 240 to 240
        val ratio = if (raw.size >= 17 && (raw[16].toInt() and 0x3F) != 0) {
            (raw[16].toInt() and 0x3F) + 15
        } else if (raw.size >= 3) {
            raw[2].toInt() and 0x0F
        } else {
            0
        }
        return when (ratio) {
            1 -> 240 to 240
            2 -> 80 to 160
            3 -> 128 to 128
            4 -> 240 to 280
            7 -> 160 to 80
            8 -> 128 to 160
            9 -> 172 to 320
            10 -> 240 to 286
            11 -> 240 to 284
            12 -> 240 to 283
            13 -> 240 to 297
            14 -> 240 to 288
            15 -> 240 to 292
            16 -> 240 to 298
            17 -> 360 to 360
            19 -> 200 to 320
            else -> 240 to 240
        }
    }

    /**
     * `0F/05` payload: [faceCode][timeX u16 BE][timeY u16 BE][color u16 BE]
     * [aboveTime][belowTime][bgUpdate]. 8-byte codes give 17 bytes, 2-byte codes 11.
     */
    fun setCustomFace(
        faceCode: ByteArray,
        timeX: Int,
        timeY: Int,
        color: Int,
        aboveTime: Int,
        belowTime: Int,
        bgUpdate: Int,
        codeBytes: Int = 8,
    ): HryFrame {
        require(codeBytes == 2 || codeBytes == 8) { "Face code must be 2 or 8 bytes" }
        require(faceCode.size == codeBytes) { "Face code length does not match codeBytes" }
        val payload = ByteArray(codeBytes + 9)
        faceCode.copyInto(payload, 0)
        payload[codeBytes] = (timeX shr 8).toByte()
        payload[codeBytes + 1] = timeX.toByte()
        payload[codeBytes + 2] = (timeY shr 8).toByte()
        payload[codeBytes + 3] = timeY.toByte()
        payload[codeBytes + 4] = (color shr 8).toByte()
        payload[codeBytes + 5] = color.toByte()
        payload[codeBytes + 6] = aboveTime.toByte()
        payload[codeBytes + 7] = belowTime.toByte()
        payload[codeBytes + 8] = bgUpdate.toByte()
        return HryFrame(Hry.CMD_FACE, 0x05, payload)
    }
}
