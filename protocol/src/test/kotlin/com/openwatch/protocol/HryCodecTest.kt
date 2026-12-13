package com.openwatch.protocol

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HryCodecTest {
    @Test
    fun `time sync frame matches hand-computed golden vector`() {
        val frame = HryCommands.timeSync(java.time.LocalDateTime.of(2026, 6, 19, 20, 41, 30))
        val bytes = HryCodec.encode(frame)
        assertEquals("DF 00 09 A8 02 01 01 00 04 69 A7 4A 5E", Hry.hex(bytes))
        assertContentEquals(byteArrayOf(0x69, 0xA7.toByte(), 0x4A, 0x5E), frame.payload)
        assertNotNull(HryCodec.decode(bytes))
    }

    @Test
    fun `find watch frame is valid and round-trips`() {
        val bytes = HryCodec.encode(HryCommands.findWatch(true))
        assertEquals("DF 00 06 F5 02 01 0B 00 01 01", Hry.hex(bytes))
        val decoded = HryCodec.decode(bytes)
        assertNotNull(decoded)
        assertEquals(Hry.CMD_SETTINGS, decoded.command)
        assertEquals(Hry.KEY_FIND_WATCH, decoded.key)
        assertContentEquals(byteArrayOf(1), decoded.payload)
    }

    @Test
    fun `ack frame decodes status and auxiliary`() {
        val ack = HryCodec.decodeAck(Hry.parseHex("FD0005250212000E01"))
        assertNotNull(ack)
        assertEquals(2, ack.command)
        assertEquals(0x12, ack.key)
        assertEquals(0x0E, ack.auxiliary)
        assertEquals(1, ack.status)
        assertEquals(true, ack.isSuccess)
    }

    @Test
    fun `ack encoder produces valid checksum`() {
        val bytes = HryCodec.encodeAck(0x19, 0x00, 1, 9)
        assertEquals("FD 00 05 25 19 00 00 09 01", Hry.hex(bytes))
        assertEquals(0x19, HryCodec.decodeAck(bytes)?.command)
    }

    @Test
    fun `corrupted checksum is rejected`() {
        val bytes = HryCodec.encode(HryCommands.findWatch(true))
        bytes[3] = (bytes[3] + 1).toByte()
        assertNull(HryCodec.decode(bytes))
    }

    @Test
    fun `wrong declared length is rejected`() {
        val bytes = HryCodec.encode(HryCommands.findWatch(true))
        bytes[2] = (bytes[2] + 1).toByte()
        assertNull(HryCodec.decode(bytes))
    }

    @Test
    fun `notification payload truncates on utf8 boundary`() {
        val frame = HryCommands.notification(5, "Ж".repeat(150))
        assertEquals(Hry.CMD_SETTINGS, frame.command)
        assertEquals(Hry.KEY_NOTIFICATION, frame.key)
        assertEquals(5, frame.payload[0].toInt())
        assert(frame.payload.size <= 3 + 196)
        val text = String(frame.payload.copyOfRange(3, frame.payload.size), Charsets.UTF_8)
        assertEquals(196, text.toByteArray(Charsets.UTF_8).size)
        assertEquals("Ж".repeat(98), text)
    }

    @Test
    fun `step goal is big endian`() {
        val frame = HryCommands.setStepGoal(10000)
        assertContentEquals(byteArrayOf(0x00, 0x00, 0x27, 0x10), frame.payload)
    }

    @Test
    fun `delete all alarms uses empty alarm payload`() {
        val bytes = HryCodec.encode(HryCommands.deleteAllAlarms())
        assertEquals("DF 00 05 E9 02 01 02 00 00", Hry.hex(bytes))
    }
}
