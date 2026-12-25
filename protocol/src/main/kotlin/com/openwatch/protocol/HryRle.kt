package com.openwatch.protocol

/**
 * Bluetrum RLE image encoder for HryFine DIY watch-face backgrounds on devices
 * without `is565Bmp` (`bmp_rle_getpic_len` / `bmp_rle_getpic_data` from `libbmp_rle.so`).
 *
 * The output is the `watchBg.bin` payload: 16-byte header (`0x0A`, `2 * commonCount`,
 * 0, 0, u16 width, u16 height, u32 stream length, 0), a table of common RGB565 colors
 * (big-endian), then a stream of literal (`0x01..0x3F` + n colors), run (`0x80|n` + color),
 * common-short (`0x40|(idx<<4)|n`) and common-long (`0xC0|idx` + length) tokens.
 * Common colors are the most frequent run colors (count >= 4, at most 64).
 */
object HryRle {
    private const val HEADER = 16

    /** [pixels] are ARGB ints (`0xAARRGGBB`) in row-major order. */
    fun encode(pixels: IntArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "Width and height must be positive" }
        require(pixels.size >= width * height) { "Pixel buffer is smaller than width * height" }
        val count = width * height
        val rgb565 = ByteArray(count * 2)
        for (i in 0 until count) {
            val p = pixels[i]
            val r = (p shr 16) and 0xFF
            val g = (p shr 8) and 0xFF
            val b = p and 0xFF
            val v = ((r shr 3) shl 11) or ((g shr 2) shl 5) or (b shr 3)
            rgb565[i * 2] = (v shr 8).toByte()
            rgb565[i * 2 + 1] = v.toByte()
        }

        val stats = RunStats()
        val raw = saveData(rgb565, count, stats)
        stats.sortDescending()
        val commonCount = stats.commonCount()
        val stream = replaceCommon(raw, stats, commonCount)

        val out = ByteArray(HEADER + commonCount * 2 + stream.size)
        out[0] = 0x0A
        out[1] = (commonCount * 2).toByte()
        putU16(out, 4, width)
        putU16(out, 6, height)
        putU32(out, 8, stream.size)
        var pos = HEADER
        for (i in 0 until commonCount) {
            out[pos++] = stats.hi[i].toByte()
            out[pos++] = stats.lo[i].toByte()
        }
        stream.copyInto(out, pos)
        return out
    }

    /** Reproduces the vendor `bmp_rle_compress` pass and its preliminary token stream. */
    private fun saveData(px: ByteArray, count: Int, stats: RunStats): ByteArray {
        val out = ByteSink()
        var base = 0
        var mode = 0x80
        var lit = 0
        fun save(mode: Int, n: Int, from: Int) {
            var remaining = n
            var offset = 0
            while (remaining != 0) {
                val ptr = from + offset
                val chunk: Int
                if (remaining >= 128) {
                    if (mode != 0) stats.add(px[ptr], px[ptr + 1]) else offset += 254
                    chunk = 127
                } else {
                    if (mode != 0) stats.add(px[ptr], px[ptr + 1])
                    chunk = remaining
                }
                remaining -= chunk
                out.add(mode or chunk)
                if (mode != 0) {
                    out.add(px[ptr].toInt())
                    out.add(px[ptr + 1].toInt())
                } else {
                    for (j in 0 until chunk * 2) out.add(px[ptr + j].toInt())
                }
            }
        }

        if (count * 2 < 3) {
            save(0x80, 1, 0)
            return out.toByteArray()
        }
        var prevHi = px[0].toInt() and 0xFF
        var prevLo = px[1].toInt() and 0xFF
        for (i in 1 until count) {
            val hi = px[i * 2].toInt() and 0xFF
            val lo = px[i * 2 + 1].toInt() and 0xFF
            if (hi == prevHi && lo == prevLo) {
                if (mode != 0x80) {
                    if (lit != 0) {
                        save(mode, lit, base)
                        base += lit * 2
                    }
                    lit = 0
                    mode = 0x80
                }
                lit++
            } else {
                val wasLit = lit
                lit++
                if (wasLit != 0 && mode != 0) {
                    save(mode, lit, base)
                    base += lit * 2
                    lit = 0
                }
                prevHi = hi
                prevLo = lo
                mode = 0
            }
        }
        save(mode, lit + 1, base)
        return out.toByteArray()
    }

    /** Reproduces `bmp_rle_replace_common_pixel`: splits tokens, merges runs, applies common table. */
    private fun replaceCommon(input: ByteArray, stats: RunStats, commonCount: Int): ByteArray {
        val len = input.size
        val out = ByteSink()
        var idx = 0
        while (idx < len) {
            val b = input[idx].toInt() and 0xFF
            val n = b and 0x7F
            if ((b and 0x80) == 0) {
                idx++
                if (n == 0) continue
                var remaining = n
                if (remaining >= 0x40) {
                    while (remaining > 0x3F) {
                        out.add(0x3F)
                        for (j in 0 until 126) out.add(input[idx + j].toInt())
                        idx += 126
                        remaining -= 63
                    }
                }
                out.add(remaining)
                for (j in 0 until remaining * 2) out.add(input[idx + j].toInt())
                idx += remaining * 2
            } else {
                var total = n
                val pixelOff = idx + 1
                val hi = input[pixelOff].toInt() and 0xFF
                val lo = input[pixelOff + 1].toInt() and 0xFF
                var scan = idx + 3
                // Vendor merge loop stops at len - 3, so the final token is never merged.
                while (scan < len - 3) {
                    val next = input[scan].toInt() and 0xFF
                    if ((next and 0x80) == 0) break
                    if ((input[scan + 1].toInt() and 0xFF) != hi ||
                        (input[scan + 2].toInt() and 0xFF) != lo
                    ) break
                    total += next and 0x7F
                    scan += 3
                }
                idx = scan
                var commonIndex = -1
                for (c in 0 until commonCount) {
                    if (stats.count[c] > 3 && stats.hi[c] == hi && stats.lo[c] == lo) {
                        commonIndex = c
                        break
                    }
                }
                if (commonIndex >= 0) {
                    if (commonIndex <= 3 && total < 16) {
                        out.add(0x40 or (commonIndex shl 4) or total)
                    } else {
                        var remaining = total
                        while (true) {
                            out.add(0xC0 or commonIndex)
                            if (remaining > 0xFF) {
                                out.add(0xFF)
                                remaining -= 255
                                if (commonIndex <= 3 && remaining <= 0x0F) {
                                    out.add(0x40 or (commonIndex shl 4) or remaining)
                                    break
                                }
                            } else {
                                out.add(remaining)
                                break
                            }
                        }
                    }
                } else {
                    var remaining = total
                    while (remaining > 0) {
                        val chunk = minOf(remaining, 0x3F)
                        out.add(0x80 or chunk)
                        out.add(hi)
                        out.add(lo)
                        remaining -= chunk
                    }
                }
            }
        }
        return out.toByteArray()
    }

    private class RunStats {
        val count = ArrayList<Int>()
        val hi = ArrayList<Int>()
        val lo = ArrayList<Int>()
        private val index = HashMap<Int, Int>()

        fun add(hiByte: Byte, loByte: Byte) {
            val h = hiByte.toInt() and 0xFF
            val l = loByte.toInt() and 0xFF
            val key = (h shl 8) or l
            val existing = index[key]
            if (existing != null) {
                count[existing] = count[existing] + 1
            } else {
                index[key] = count.size
                count.add(1)
                hi.add(h)
                lo.add(l)
            }
        }

        fun sortDescending() {
            val n = count.size
            var end = n - 1
            if (end == 0) return
            for (pass in 1 until n) {
                var i = 0
                while (true) {
                    if (count[i] < count[i + 1]) {
                        val c = count[i]; count[i] = count[i + 1]; count[i + 1] = c
                        val h = hi[i]; hi[i] = hi[i + 1]; hi[i + 1] = h
                        val l = lo[i]; lo[i] = lo[i + 1]; lo[i + 1] = l
                    }
                    i++
                    if (i == end) break
                }
                end--
                if (end == 0) break
            }
        }

        fun commonCount(): Int {
            var n = 0
            for (c in count) {
                if (c >= 4 && n <= 0x3F) n++ else if (c < 4) break
            }
            return n
        }
    }

    private class ByteSink {
        private var data = ByteArray(256)
        private var size = 0

        fun add(value: Int) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value.toByte()
        }

        fun toByteArray(): ByteArray = data.copyOf(size)
    }

    private fun putU16(out: ByteArray, pos: Int, value: Int) {
        out[pos] = value.toByte()
        out[pos + 1] = (value shr 8).toByte()
    }

    private fun putU32(out: ByteArray, pos: Int, value: Int) {
        out[pos] = value.toByte()
        out[pos + 1] = (value shr 8).toByte()
        out[pos + 2] = (value shr 16).toByte()
        out[pos + 3] = (value shr 24).toByte()
    }
}
