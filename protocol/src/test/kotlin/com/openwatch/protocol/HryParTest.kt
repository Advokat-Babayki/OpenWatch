package com.openwatch.protocol

import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertEquals

class HryParTest {
    @Test
    fun `solid row matches vendor encoder`() {
        val pixels = IntArray(16) { 0xFF0A141E.toInt() }
        val par = HryPar.encode(pixels, 4, 4)
        assertEquals(
            "50 41 00 00 04 00 04 00 00 01 02 00 00 00 00 00 " +
                "00 01 02 03 04 " +
                "84 A3 08 84 A3 08 84 A3 08 84 A3 08",
            Hry.hex(par),
        )
    }

    @Test
    fun `mixed pattern matches vendor encoder byte for byte`() {
        // Golden output of libabpartool.so raw_to_par(rawRGBA, 4, 4, false, false, false).
        val pixels = intArrayOf(
            0xFF0A141E.toInt(), 0xFF0A141E.toInt(), 0xFF0A141E.toInt(), 0xFF0A141E.toInt(),
            0xFF0B161F.toInt(), 0xFF0C1820.toInt(), 0xFF0C1820.toInt(), 0xFF0C1820.toInt(),
            0xFF6496C8.toInt(), 0xFF6598C9.toInt(), 0xFF6598C9.toInt(), 0xFFFFFFFF.toInt(),
            0xC814283C.toInt(), 0xB4C86432.toInt(), 0xB4C86432.toInt(), 0xB4C86432.toInt(),
        )
        val expected =
            "50 41 00 00 04 00 04 00 00 01 04 00 00 00 00 00 " +
                "00 FF 01 05 07 " +
                "84 A3 08 C1 A3 08 83 C4 08 C1 B9 64 56 52 C1 FF FF C1 E5 08 83 24 8A"
        assertEquals(expected, Hry.hex(HryPar.encode(pixels, 4, 4)))
    }

    @Test
    fun `240x240 uniform and gradient match vendor output sizes and hashes`() {
        val uniform = IntArray(240 * 240) { 0xFF0A141E.toInt() }
        val uniformPar = HryPar.encode(uniform, 240, 240)
        assertEquals(3378, uniformPar.size)
        assertEquals("40a770bf6034ae8f7d34134b5d1437eb0422538a2d6270f3c69b782c3b073af2", sha256(uniformPar))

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
        val gradientPar = HryPar.encode(gradient, 240, 240)
        assertEquals(30495, gradientPar.size)
        assertEquals("5e81403737a8012073d4fc78b54e67c6669890140b4fe218fbc8bc7eaf23fed8", sha256(gradientPar))
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
