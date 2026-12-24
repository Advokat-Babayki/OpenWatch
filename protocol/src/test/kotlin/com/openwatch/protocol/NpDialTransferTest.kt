package com.openwatch.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NpDialTransferTest {
    @Test
    fun `chunk layout matches live capture`() {
        // Живой кадр: 68 00 00 e4 d8 x8 00; байты e4 d8 = RGB565 LE 0xD8E4.
        val raw = ByteArray(32) { if (it % 2 == 0) 0xE4.toByte() else 0xD8.toByte() }
        val c0 = NpDialTransfer.chunk(0, raw)
        assertEquals(20, c0.size)
        assertEquals("68 00 00 E4 D8 E4 D8 E4 D8 E4 D8 E4 D8 E4 D8 E4 D8 E4 D8 00", Np.hex(c0))
        val c1 = NpDialTransfer.chunk(0x1C1F, raw)
        assertEquals(0x68, c1[0].toInt())
        assertEquals(0x1C, c1[1].toInt())
        assertEquals(0x1F, c1[2].toInt())
        assertEquals(0, c1[19].toInt())
    }

    @Test
    fun `240x240 rgb565 takes 7200 chunks`() {
        val bytes = 240 * 240 * 2
        assertEquals(115200, bytes)
        assertEquals(7200, NpDialTransfer.chunkCount(bytes))
        assertEquals(0x1C1F, 7199)
    }

    @Test
    fun `short last chunk is zero padded`() {
        val raw = ByteArray(20) { 0x7F }
        // 20 байт = 16 + 4: второй чанк несёт 4 байта и 12 нулей
        val c1 = NpDialTransfer.chunk(1, raw)
        assertEquals(0x7F.toByte(), c1[3]); assertEquals(0x7F.toByte(), c1[6])
        assertEquals(0, c1[7].toInt()); assertEquals(0, c1[18].toInt())
        assertEquals(0, c1[19].toInt())
        assertEquals(2, NpDialTransfer.chunkCount(raw.size))
    }

    @Test
    fun `end and style frames`() {
        assertContentEquals(byteArrayOf(0x68, -1, -1, 0), NpDialTransfer.endFrame())
        assertContentEquals(byteArrayOf(0x69, 0, 0), NpDialTransfer.styleFrame(0, false))
        assertContentEquals(byteArrayOf(0x69, 1, 1), NpDialTransfer.styleFrame(1, true))
        assertTrue(NpDialTransfer.isEndAck(Np.parseHex("E8 FF FF 01")))
        assertFalse(NpDialTransfer.isEndAck(Np.parseHex("E8 FF FF 00")))
        assertTrue(NpDialTransfer.isStyleAck(Np.parseHex("E9 01")))
        assertFalse(NpDialTransfer.isStyleAck(Np.parseHex("E9 00")))
    }

    @Test
    fun `pixels become little endian rgb565`() {
        // 0xFFFF (белый) → FF FF; 0x0000 (чёрный) → 00 00; чистый красный 0xFF0000 → 0xF800 → 00 F8
        val packed = NpDialTransfer.rgb565Le(intArrayOf(0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFF0000))
        assertContentEquals(byteArrayOf(-1, -1, 0, 0, 0, -8), packed)
    }
}

private fun Np.parseHex(text: String): ByteArray =
    text.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()
