package com.openwatch.protocol

/**
 * Bluetrum PAR image encoder for the HryFine DIY watch-face background
 * (`ParTool.rawToPar(rawRGBA, width, height, false, false, false)`).
 *
 * Header: "PA", u8 0, u8 alpha=0, u16 width, u16 height, u8 tile=0,
 * u8 tableWidth, u16 average, u32 0. Then height+1 signed little-endian row offsets
 * (delta from average*i), then one row stream per scanline: RGB565 runs (0x80|n + color),
 * literals (0xC0|n + n colors) and diff opcodes (0x00..0x7F).
 */
object HryPar {
    private const val HEADER = 16
    private const val RUN_THRESHOLD = 3

    /** Opaque untiled PAR. [pixels] are ARGB ints (`0xAARRGGBB`) in row-major order. */
    fun encode(pixels: IntArray, width: Int, height: Int): ByteArray {
        require(width > 0 && height > 0) { "Width and height must be positive" }
        require(pixels.size >= width * height) { "Pixel buffer is smaller than width * height" }
        val chunks = Array(height) { y -> encodeRow(pixels, y * width, width) }
        val offsets = LongArray(chunks.size + 1)
        for (i in chunks.indices) offsets[i + 1] = offsets[i] + chunks[i].size
        val count = offsets.size
        val average = minOf(offsets.last() / count, 0xFFFFL).toInt()
        val deltas = LongArray(count) { offsets[it] - average.toLong() * it }
        val lo = deltas.min()
        val hi = deltas.max()
        val tableWidth = when {
            lo >= -128 && hi <= 127 -> 1
            lo >= -0x8000 && hi < 0x8000 -> 2
            lo >= -0x800000 && hi < 0x800000 -> 3
            else -> 4
        }
        val out = ByteArray(HEADER + count * tableWidth + offsets.last().toInt())
        var pos = 0
        out[pos++] = 'P'.code.toByte()
        out[pos++] = 'A'.code.toByte()
        out[pos++] = 0
        out[pos++] = 0
        pos = putU16(out, pos, width)
        pos = putU16(out, pos, height)
        out[pos++] = 0
        out[pos++] = tableWidth.toByte()
        pos = putU16(out, pos, average)
        repeat(4) { out[pos++] = 0 }
        for (d in deltas) {
            for (b in 0 until tableWidth) out[pos++] = (d shr (8 * b)).toByte()
        }
        for (chunk in chunks) {
            chunk.copyInto(out, pos)
            pos += chunk.size
        }
        return out
    }

    private fun encodeRow(px: IntArray, from: Int, n: Int): ByteArray {
        val ca = IntArray(n)
        val cr = IntArray(n)
        val cg = IntArray(n)
        val cb = IntArray(n)
        val c565 = IntArray(n)
        for (i in 0 until n) {
            val p = px[from + i]
            val a = p ushr 24
            val r = ((p shr 16) and 0xFF) * a * 0x8081 ushr 23
            val g = ((p shr 8) and 0xFF) * a * 0x8081 ushr 23
            val b = (p and 0xFF) * a * 0x8081 ushr 23
            ca[i] = 0
            cr[i] = r shr 3
            cg[i] = g shr 2
            cb[i] = b shr 3
            c565[i] = (cr[i] shl 11) or (cg[i] shl 5) or cb[i]
        }
        val out = ByteBuffer(n * 2 + 8)
        var pa = 0
        var pr = 0
        var pg = 0
        var pb = 0
        var prgb = 0
        var run = 0
        var lastDiff = false
        var diffByte = 0
        var lit = 0
        var litPos = 0

        fun flushRun() {
            if (lastDiff && run < RUN_THRESHOLD) {
                out.add(diffByte)
                repeat(run - 1) { out.add(0x52) }
                diffByte = 0x52
            } else {
                out.add(0x80 or run)
                out.add(prgb and 0xFF)
                out.add((prgb shr 8) and 0xFF)
            }
        }

        fun closeLiteral() {
            if (lit > 0) {
                out.set(litPos, 0xC0 or lit)
                lit = 0
            }
        }

        for (i in 0 until n) {
            val a = ca[i]
            val r = cr[i]
            val g = cg[i]
            val b = cb[i]
            val c = c565[i]
            if (run > 0) {
                if (run <= 62 && a == pa && c == prgb) {
                    run++
                    continue
                }
                flushRun()
                run = 0
            }
            if (a == pa) {
                val sameNext = i + 1 < n && c == c565[i + 1]
                val dr = r - pr
                val dg = g - pg
                val db = b - pb
                if (dr in -2..1 && dg in -4..3 && db in -2..1) {
                    diffByte = (((dr + 2) shl 5) and 0x60) or (((dg + 4) shl 2) and 0x1C) or (db + 2)
                    if (sameNext) run = 1 else out.add(diffByte)
                    lastDiff = true
                    closeLiteral()
                    pa = a
                    pr = r
                    pg = g
                    pb = b
                    prgb = c
                    continue
                }
                if (!sameNext) {
                    if (lit == 0) {
                        litPos = out.size
                        out.add(0)
                    }
                    out.add(c and 0xFF)
                    out.add((c shr 8) and 0xFF)
                    lit++
                    lastDiff = false
                    if (lit >= 63) closeLiteral()
                    pa = a
                    pr = r
                    pg = g
                    pb = b
                    prgb = c
                    continue
                }
            }
            lastDiff = false
            run = 1
            closeLiteral()
            pa = a
            pr = r
            pg = g
            pb = b
            prgb = c
        }
        if (run > 0) flushRun()
        closeLiteral()
        return out.toByteArray()
    }

    private fun putU16(out: ByteArray, pos: Int, value: Int): Int {
        out[pos] = value.toByte()
        out[pos + 1] = (value shr 8).toByte()
        return pos + 2
    }

    private class ByteBuffer(capacity: Int) {
        private var data = ByteArray(capacity)
        var size = 0
            private set

        fun add(value: Int) {
            if (size == data.size) data = data.copyOf(data.size * 2)
            data[size++] = value.toByte()
        }

        fun set(index: Int, value: Int) {
            data[index] = value.toByte()
        }

        fun toByteArray(): ByteArray = data.copyOf(size)
    }
}
