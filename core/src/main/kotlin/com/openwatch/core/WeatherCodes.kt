package com.openwatch.core

/**
 * WMO weather codes from Open-Meteo to the five meaningful watch codes.
 * Watch codes: 0 sunny day, 1 cloudy night, 2 cloudy, 3 light clouds,
 * 4 snowy, 5 rainy, 6 lightning, 7 winter, 8 windy.
 */
object WeatherCodes {
    fun watchCode(wmoCode: Int, isDay: Boolean): Int = when (wmoCode) {
        0 -> if (isDay) 0 else 1
        1, 2 -> 3
        3, 45, 48 -> 2
        51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> 5
        71, 73, 75, 77, 85, 86 -> 4
        95, 96, 99 -> 6
        else -> 2
    }
}
