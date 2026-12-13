package com.openwatch.protocol

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

class IncomingAssemblerTest {
    private val frame = HryCodec.encode(HryCommands.timeSync(java.time.LocalDateTime.of(2026, 12, 13, 23, 7, 42)))

    @Test
    fun `reassembles a split frame`() {
        val assembler = IncomingAssembler()
        assertTrue(assembler.feed(frame.copyOfRange(0, 5)).isEmpty())
        val result = assembler.feed(frame.copyOfRange(5, frame.size))
        assertEquals(1, result.size)
        assertIs<Incoming.Frame>(result[0])
    }

    @Test
    fun `handles two concatenated frames`() {
        val assembler = IncomingAssembler()
        val result = assembler.feed(frame + frame)
        assertEquals(2, result.size)
    }

    @Test
    fun `skips leading noise`() {
        val assembler = IncomingAssembler()
        val result = assembler.feed(byteArrayOf(0x00, 0x11, 0x22) + frame)
        assertEquals(1, result.size)
    }

    @Test
    fun `resynchronises after a corrupted frame`() {
        val assembler = IncomingAssembler()
        val corrupted = frame.copyOf()
        corrupted[3] = (corrupted[3] + 7).toByte()
        val result = assembler.feed(corrupted + frame)
        assertEquals(1, result.size)
    }

    @Test
    fun `parses ack frames`() {
        val assembler = IncomingAssembler()
        val result = assembler.feed(Hry.parseHex("FD0005250212000E01"))
        assertEquals(1, result.size)
        assertIs<Incoming.Ack>(result[0])
    }

    @Test
    fun `rejects absurd declared length`() {
        val assembler = IncomingAssembler()
        val bad = byteArrayOf(0xDF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x00)
        assertTrue(assembler.feed(bad).isEmpty())
    }
}
