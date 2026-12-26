package com.openwatch.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class HryFaceTest {
    @Test
    fun `background encoder follows is565Bmp capability`() {
        val pixels = IntArray(16) { 0xFF0A141E.toInt() }
        assertEquals(
            Hry.hex(HryPar.encode(pixels, 4, 4)),
            Hry.hex(HryFace.encodeBackground(pixels, 4, 4, is565Bmp = true)),
        )
        assertEquals(
            Hry.hex(HryRle.encode(pixels, 4, 4)),
            Hry.hex(HryFace.encodeBackground(pixels, 4, 4, is565Bmp = false)),
        )
    }

    @Test
    fun `captured 2A28 resolution ratio maps to official screen size`() {
        val features = HryParsers.features(
            Hry.parseHex("AACFE0819FB7BC0000000000000030664108CF100000AACFE081"),
        )
        assertEquals(240 to 298, HryFace.screenSize(features))
        assertEquals(240 to 240, HryFace.screenSize(null))
    }

    @Test
    fun `default layout centers the 127x90 block and clamping keeps it on screen`() {
        val default = HryFace.defaultLayout(240, 298)
        assertEquals(56, default.timeX)
        assertEquals(104, default.timeY)
        assertEquals(0xFFFF, default.color)
        assertEquals(4, default.aboveTime)
        assertEquals(1, default.belowTime)
        assertEquals(
            HryFaceLayout(timeX = 0, timeY = 208, color = 0xFFFF, aboveTime = 4, belowTime = 4),
            HryFaceLayout(-5, 999, 0x1FFFF, 9, 4).clampTo(240, 298),
        )
        assertEquals(
            HryFaceLayout(timeX = 0, timeY = 0, color = 0xFFFF, aboveTime = 0, belowTime = 0),
            HryFaceLayout(-5, -1, -1, -1, -1).clampTo(80, 60),
        )
    }

    @Test
    fun `builds 17-byte custom face frame for 8-byte codes`() {
        val frame = HryFace.setCustomFace(
            faceCode = Hry.parseHex("0000000100000000"),
            timeX = 30,
            timeY = 30,
            color = 0xFFFF,
            aboveTime = 4,
            belowTime = 1,
            bgUpdate = 1,
        )
        assertEquals(Hry.CMD_FACE, frame.command)
        assertEquals(0x05, frame.key)
        assertEquals(
            "00 00 00 01 00 00 00 00 00 1E 00 1E FF FF 04 01 01",
            Hry.hex(frame.payload),
        )
        val encoded = HryCodec.encode(frame)
        assertEquals(frame.payload.toList(), HryCodec.decode(encoded)!!.payload.toList())
    }

    @Test
    fun `jpeg quality steps shrink PAR background until it fits`() {
        val checker = IntArray(16) { if (it % 2 == 0) 0xFF0A141E.toInt() else 0xFF6496C8.toInt() }
        val solid = IntArray(16) { 0xFF0A141E.toInt() }
        val limit = HryPar.encode(solid, 4, 4).size.toLong()
        assertTrue(HryPar.encode(checker, 4, 4).size.toLong() > limit)
        val qualities = mutableListOf<Int>()
        val fitted = HryFace.encodeBackgroundWithinLimit(checker, 4, 4, true, limit) { px, quality ->
            qualities += quality
            if (quality <= 90) solid else px
        }
        assertEquals(listOf(95, 90), qualities)
        assertTrue(fitted.contentEquals(HryPar.encode(solid, 4, 4)))
    }

    @Test
    fun `RLE background is not recompressed by PAR limit loop`() {
        val pixels = IntArray(16) { if (it % 2 == 0) 0xFF0A141E.toInt() else 0xFF6496C8.toInt() }
        val encoded = HryFace.encodeBackgroundWithinLimit(pixels, 4, 4, false, 1L) { _, _ ->
            error("RLE branch must not compress")
        }
        assertTrue(encoded.contentEquals(HryRle.encode(pixels, 4, 4)))
    }

    @Test
    fun `240x298 target screen matches vendor PAR and RLE encoders`() {
        val width = 240
        val height = 298
        val pixels = IntArray(width * height) { i ->
            val x = i % width
            val y = i / width
            val r = x * 255 / (width - 1)
            val g = y * 255 / (height - 1)
            val b = (x + y) * 255 / (width + height - 2)
            (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        assertEquals(
            "10d0a06fbf46848245e1a79f5cbba7e85c7d06601957286faa43a54ad739852e",
            sha256(HryPar.encode(pixels, width, height)),
        )
        assertEquals(
            "e37b8ee3d18be649fe1fde04db9432dd21569a08f0befcf7dd2c5a1445c11216",
            sha256(HryRle.encode(pixels, width, height)),
        )
    }

    private fun sha256(bytes: ByteArray): String =
        java.security.MessageDigest.getInstance("SHA-256").digest(bytes)
            .joinToString("") { "%02x".format(it) }

    @Test
    fun `builds 11-byte frame and parses custom face for 2-byte codes`() {
        val payload = Hry.parseHex("0102 001E 001E FFFF 04 01 01".replace(" ", ""))
        val info = HryParsers.customFace(payload, codeBytes = 2)
        assertEquals("0102", info!!.faceCode)
        assertEquals(30, info.x)
        assertEquals(30, info.y)
        assertEquals(0xFFFF, info.color)
        assertEquals(4, info.aboveTimeRaw)
        assertEquals(1, info.belowTimeRaw)
        assertEquals(1, info.backgroundUpdateRaw)
        val frame = HryFace.setCustomFace(
            Hry.parseHex("0102"), info.x, info.y, info.color,
            info.aboveTimeRaw, info.belowTimeRaw, info.backgroundUpdateRaw, codeBytes = 2,
        )
        assertEquals(11, frame.payload.size)
        assertTrue(frame.payload.contentEquals(payload))
    }
}
