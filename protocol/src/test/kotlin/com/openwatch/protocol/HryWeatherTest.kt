package com.openwatch.protocol

import com.openwatch.core.WeatherSpec
import kotlin.test.Test
import kotlin.test.assertEquals

class HryWeatherTest {
    @Test
    fun `builds captured Ultra3 weather payload`() {
        val frame = HryCommands.weather(
            WeatherSpec(
                year = 2026,
                month = 6,
                day = 19,
                code = 8,
                minTemp = 10,
                maxTemp = 44,
                currentTemp = 41,
                city = "Cairo Egypt",
            ),
        )
        assertEquals(Hry.CMD_SETTINGS, frame.command)
        assertEquals(Hry.KEY_WEATHER, frame.key)
        assertEquals(
            Hry.parseHex(
                "07EA 06 13 00 08 0A 2C 0B 43 61 69 72 6F 20 45 67 79 70 74 29",
            ).toList(),
            frame.payload.toList(),
        )
    }

    @Test
    fun `keeps temperatures signed and truncates city to 50 bytes`() {
        val city = "A".repeat(80)
        val frame = HryCommands.weather(
            WeatherSpec(2026, 12, 14, code = 4, minTemp = -15, maxTemp = -2, currentTemp = -7, city = city),
        )
        assertEquals(0xF1.toByte(), frame.payload[6])
        assertEquals(0xFE.toByte(), frame.payload[7])
        assertEquals(0xF9.toByte(), frame.payload[9 + frame.payload[8].toInt()])
        assertEquals(50, frame.payload[8].toInt() and 0xFF)
        assertEquals(9 + 50 + 1, frame.payload.size)
    }
}
