package com.openwatch.protocol

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class HryRleTest {
    @Test
    fun `mixed pattern matches vendor RLE encoder`() {
        val a = 0xFF112233.toInt()
        val pixels = intArrayOf(
            a, a, a, a,
            0xFF102030.toInt(), 0xFF405060.toInt(), 0xFF708090.toInt(), 0xFFA0B0C0.toInt(),
            a, a, 0xFF445566.toInt(), 0xFF445566.toInt(),
            a, 0xFF445566.toInt(), a, 0xFF445566.toInt(),
        )
        assertEquals(
            "0A 00 00 00 04 00 04 00 19 00 00 00 00 00 00 00 " +
                "85 11 06 03 42 8C 74 12 A5 98 82 11 06 82 42 AC 04 11 06 42 AC 11 06 42 AC",
            Hry.hex(HryRle.encode(pixels, 4, 4)),
        )
    }

    @Test
    fun `common table and long common run match vendor encoder`() {
        val a = 0xFF112233.toInt()
        val b = 0xFF445566.toInt()
        val pixels = IntArray(511) { i ->
            when (i) {
                in 0..1 -> a
                2 -> b
                in 3..4 -> a
                5 -> 0xFF778899.toInt()
                in 6..7 -> a
                8 -> 0xFFAABBCC.toInt()
                in 9..10 -> a
                else -> b
            }
        }
        assertEquals(
            "0A 04 00 00 FF 01 01 00 13 00 00 00 00 00 00 00 " +
                "11 06 42 AC 42 01 42 AC 42 01 74 53 42 01 AD D9 42 C1 FF C1 7E C1 77",
            Hry.hex(HryRle.encode(pixels, 511, 1)),
        )
    }

    @Test
    fun `small repeated pattern matches vendor encoder`() {
        val pixels = intArrayOf(
            0xFF010203.toInt(), 0xFF010203.toInt(), 0xFF040506.toInt(), 0xFF070809.toInt(),
            0xFF010203.toInt(), 0xFF010203.toInt(), 0xFF010203.toInt(), 0xFF0A0B0C.toInt(),
            0xFF0D0E0F.toInt(), 0xFF010203.toInt(), 0xFF010203.toInt(), 0xFF101112.toInt(),
        )
        assertEquals(
            "0A 00 00 00 04 00 03 00 16 00 00 00 00 00 00 00 " +
                "82 00 00 02 00 20 00 41 83 00 00 02 08 41 08 61 " +
                "82 00 00 01 10 82",
            Hry.hex(HryRle.encode(pixels, 4, 3)),
        )
    }

    @Test
    fun `240x240 uniform and gradient match vendor output sizes and hashes`() {
        val uniform = HryRle.encode(IntArray(240 * 240) { 0xFF0A141E.toInt() }, 240, 240)
        assertEquals(472, uniform.size)
        assertEquals("627653e976d6f1e33603d202b0a9b43da0236f17f11b10c75dea5cf1f5d0cb69", sha256(uniform))

        val gradient = IntArray(240 * 240)
        var i = 0
        for (y in 0 until 240) {
            for (x in 0 until 240) {
                val r = x * 255 / 239
                val g = y * 255 / 239
                val b = (x + y) * 255 / 478
                gradient[i++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        val gradientRle = HryRle.encode(gradient, 240, 240)
        assertEquals(32896, gradientRle.size)
        assertEquals("14ecfeda0d6c4c1c4710d3c157ad50225554250ee1674a1543f292ea7c5b38c7", sha256(gradientRle))
    }

    @Test
    fun `37x23 mixed pattern matches vendor output hash`() {
        val w = 37
        val h = 23
        val pixels = IntArray(w * h)
        var i = 0
        for (y in 0 until h) {
            for (x in 0 until w) {
                pixels[i++] = when {
                    (x / 3 + y / 2) % 5 == 0 -> 0xFF102030.toInt()
                    (x + y) % 7 == 0 -> 0xFF405060.toInt()
                    y % 3 == 0 -> 0xFF708090.toInt()
                    else -> (0xFF shl 24) or (((x * 37) and 0xFF) shl 16) or
                        (((y * 53) and 0xFF) shl 8) or ((x * y) and 0xFF)
                }
            }
        }
        val rle = HryRle.encode(pixels, w, h)
        assertEquals(1180, rle.size)
        assertEquals("de46d857db0bcc884c3063cbd21660e30e6879a3933b75b46b79be93d5e32f13", sha256(rle))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
