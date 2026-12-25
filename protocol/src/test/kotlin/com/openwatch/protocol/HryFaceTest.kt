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
