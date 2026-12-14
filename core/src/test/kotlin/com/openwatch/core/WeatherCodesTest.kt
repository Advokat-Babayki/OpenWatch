package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals

class WeatherCodesTest {
    @Test
    fun `maps clear day and night`() {
        assertEquals(0, WeatherCodes.watchCode(0, isDay = true))
        assertEquals(1, WeatherCodes.watchCode(0, isDay = false))
    }

    @Test
    fun `maps clouds and precipitation`() {
        assertEquals(3, WeatherCodes.watchCode(2, isDay = true))
        assertEquals(2, WeatherCodes.watchCode(3, isDay = true))
        assertEquals(5, WeatherCodes.watchCode(61, isDay = true))
        assertEquals(4, WeatherCodes.watchCode(71, isDay = true))
        assertEquals(6, WeatherCodes.watchCode(95, isDay = true))
    }
}
