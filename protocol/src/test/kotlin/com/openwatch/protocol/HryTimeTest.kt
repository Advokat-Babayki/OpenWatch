package com.openwatch.protocol

import java.time.LocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class HryTimeTest {
    @Test
    fun `round-trips a date time`() {
        val value = LocalDateTime.of(2026, 12, 13, 23, 7, 42)
        val encoded = HryTime.encode(value)
        assertEquals(4, encoded.size)
        assertEquals(value, HryTime.decode(encoded))
    }

    @Test
    fun `round-trips month and day boundaries`() {
        for (value in listOf(
            LocalDateTime.of(2000, 1, 1, 0, 0, 0),
            LocalDateTime.of(2024, 2, 29, 12, 59, 59),
            LocalDateTime.of(2063, 12, 31, 23, 59, 59),
        )) {
            assertEquals(value, HryTime.decode(HryTime.encode(value)))
        }
    }

    @Test
    fun `rejects invalid byte count`() {
        assertNull(HryTime.decode(byteArrayOf(1, 2, 3)))
    }

    @Test
    fun `decodes known bytes`() {
        val decoded = HryTime.decode(byteArrayOf(0x69, 0xA7.toByte(), 0x4A, 0x5E))
        assertNotNull(decoded)
        assertEquals(LocalDateTime.of(2026, 6, 19, 20, 41, 30), decoded)
    }
}
