package com.openwatch.app

import com.openwatch.core.DailyWeather
import com.openwatch.core.WeatherCodes
import com.openwatch.core.WeatherSpec
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import kotlin.math.roundToInt

class CityNotFoundException : IOException("city not found")

data class WeatherFetch(
    val spec: WeatherSpec,
    val resolvedCity: String,
    val days: List<DailyWeather> = emptyList(),
)

/**
 * Keyless Open-Meteo client. Only the city name is sent to the geocoder and
 * coordinates are sent to the forecast endpoint; no account or device id.
 */
class WeatherRepository {
    suspend fun fetch(city: String): Result<WeatherFetch> = withContext(Dispatchers.IO) {
        runCatching {
            val query = URLEncoder.encode(city, "UTF-8")
            val language = java.util.Locale.getDefault().language.ifBlank { "en" }
            val geo = JSONObject(
                get("https://geocoding-api.open-meteo.com/v1/search?name=$query&count=1&language=$language&format=json"),
            )
            val results = geo.optJSONArray("results")
            if (results == null || results.length() == 0) {
                throw CityNotFoundException()
            }
            val place = results.getJSONObject(0)
            val latitude = place.getDouble("latitude")
            val longitude = place.getDouble("longitude")
            val resolvedCity = place.optString("name").ifBlank { city }

            val forecast = JSONObject(
                get(
                    "https://api.open-meteo.com/v1/forecast" +
                        "?latitude=$latitude&longitude=$longitude" +
                        "&current=temperature_2m,weather_code,is_day" +
                        "&daily=temperature_2m_min,temperature_2m_max,weather_code" +
                        "&timezone=auto&forecast_days=7",
                ),
            )
            val current = forecast.getJSONObject("current")
            val daily = forecast.getJSONObject("daily")
            val date = runCatching {
                LocalDate.parse(daily.getJSONArray("time").getString(0))
            }.getOrElse { LocalDate.now() }

            var minTemp = daily.getJSONArray("temperature_2m_min").getDouble(0).roundToInt()
            var maxTemp = daily.getJSONArray("temperature_2m_max").getDouble(0).roundToInt()
            if (minTemp > maxTemp) {
                val swap = minTemp
                minTemp = maxTemp
                maxTemp = swap
            }
            if (minTemp == maxTemp) minTemp -= 1
            val currentTemp = current.optDouble("temperature_2m", minTemp.toDouble()).roundToInt()
            val isDay = current.optInt("is_day", 1) == 1
            val wmo = current.optInt(
                "weather_code",
                daily.getJSONArray("weather_code").getInt(0),
            )
            val spec = WeatherSpec(
                year = date.year,
                month = date.monthValue,
                day = date.dayOfMonth,
                code = WeatherCodes.watchCode(wmo, isDay),
                minTemp = minTemp.coerceIn(-128, 127),
                maxTemp = maxTemp.coerceIn(-128, 127),
                currentTemp = currentTemp.coerceIn(-128, 127),
                city = resolvedCity,
            )
            val days = mutableListOf<DailyWeather>()
            val times = daily.optJSONArray("time")
            val mins = daily.optJSONArray("temperature_2m_min")
            val maxs = daily.optJSONArray("temperature_2m_max")
            val codes = daily.optJSONArray("weather_code")
            if (times != null && mins != null && maxs != null && codes != null) {
                for (i in 0 until minOf(times.length(), 7, mins.length(), maxs.length(), codes.length())) {
                    val dayDate = runCatching { LocalDate.parse(times.getString(i)) }.getOrNull()
                        ?: continue
                    var lo = mins.getDouble(i).roundToInt()
                    var hi = maxs.getDouble(i).roundToInt()
                    if (lo > hi) {
                        val swap = lo
                        lo = hi
                        hi = swap
                    }
                    days += DailyWeather(
                        year = dayDate.year,
                        month = dayDate.monthValue,
                        day = dayDate.dayOfMonth,
                        code = WeatherCodes.watchCode(codes.getInt(i), isDay = true),
                        minTemp = lo.coerceIn(-128, 127),
                        maxTemp = hi.coerceIn(-128, 127),
                    )
                }
            }
            WeatherFetch(spec, resolvedCity, days)
        }
    }

    private fun get(url: String): String {
        val connection = URL(url).openConnection() as HttpURLConnection
        return try {
            connection.connectTimeout = 10_000
            connection.readTimeout = 10_000
            connection.requestMethod = "GET"
            connection.setRequestProperty("User-Agent", "OpenWatch/0.1")
            if (connection.responseCode !in 200..299) {
                throw IOException("HTTP ${connection.responseCode}")
            }
            connection.inputStream.bufferedReader().use { it.readText() }
        } finally {
            connection.disconnect()
        }
    }
}
