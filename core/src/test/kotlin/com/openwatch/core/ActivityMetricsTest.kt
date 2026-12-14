package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals

class ActivityMetricsTest {
    private fun day(vararg nonzero: Pair<Int, ActivityHour>) = ActivityDay(
        rawHex = "",
        year = 2026,
        month = 12,
        day = 14,
        hours = (0 until 24).map { hour ->
            nonzero.firstOrNull { it.first == hour }?.second
                ?: ActivityHour(hour, 0, 0, 0)
        },
    )

    @Test
    fun `sums live captured hourly increments`() {
        val captured = day(
            0 to ActivityHour(0, 10, 7, 269),
            6 to ActivityHour(6, 20, 13, 499),
            8 to ActivityHour(8, 53, 35, 1344),
            10 to ActivityHour(10, 361, 238, 9139),
            11 to ActivityHour(11, 2683, 1771, 68006),
            12 to ActivityHour(12, 1155, 762, 29261),
        )

        assertEquals(4282, captured.totalSteps)
        assertEquals(2826, captured.totalDistanceMeters)
        assertEquals(108518L, captured.totalCalories)
        assertEquals("2.83", formatKilometers(captured.totalDistanceMeters))
        assertEquals("108.5", formatKilocalories(captured.totalCalories))
    }

    @Test
    fun `empty day is zero and formats without a crash`() {
        val empty = day()
        assertEquals(0, empty.totalSteps)
        assertEquals(0, empty.totalDistanceMeters)
        assertEquals(0L, empty.totalCalories)
        assertEquals("0.00", formatKilometers(0))
        assertEquals("0.0", formatKilocalories(0))
    }
}
