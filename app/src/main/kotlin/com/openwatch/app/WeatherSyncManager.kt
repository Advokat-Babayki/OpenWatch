package com.openwatch.app

import android.content.Context
import com.openwatch.core.WatchDevice
import com.openwatch.core.CommandOutcome
import com.openwatch.core.ConnectionStatus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class WeatherStatus(
    val syncing: Boolean = false,
    val message: String? = null,
)

/**
 * Fetches weather on connect and at most once an hour while the process lives.
 * Weather is sent only after a successful fetch; stale data is never pushed.
 */
class WeatherSyncManager(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settings: SettingsStore,
    private val watch: WatchDevice,
) {
    private companion object {
        const val REFRESH_AFTER_MS = 60 * 60_000L
        const val CHECK_EVERY_MS = 30 * 60_000L
    }

    private val repository = WeatherRepository()
    private val _status = MutableStateFlow(WeatherStatus())
    val status: StateFlow<WeatherStatus> = _status.asStateFlow()

    private var syncing = false

    init {
        scope.launch {
            watch.state.collect { state ->
                if (state.status == ConnectionStatus.READY) syncIfDue()
            }
        }
        scope.launch {
            while (isActive) {
                delay(CHECK_EVERY_MS)
                syncIfDue()
            }
        }
    }

    fun saveCity(city: String) {
        scope.launch { settings.setWeatherCity(city.trim()) }
    }

    fun syncNow(city: String? = null) {
        scope.launch {
            if (city != null) settings.setWeatherCity(city.trim())
            sync(force = true, cityOverride = city)
        }
    }

    private fun syncIfDue() {
        scope.launch { sync(force = false) }
    }

    private suspend fun sync(force: Boolean, cityOverride: String? = null) {
        if (syncing) return
        val current = settings.settings.value
        val city = (cityOverride ?: current.weatherCity).trim()
        if (city.isEmpty()) {
            if (force) _status.value = WeatherStatus(message = context.getString(R.string.weather_city_required))
            return
        }
        if (!force &&
            current.weatherLastSync > 0 &&
            System.currentTimeMillis() - current.weatherLastSync < REFRESH_AFTER_MS
        ) {
            return
        }
        if (watch.state.value.status != ConnectionStatus.READY) {
            if (force) _status.value = WeatherStatus(message = context.getString(R.string.weather_not_connected))
            return
        }

        syncing = true
        _status.value = WeatherStatus(syncing = true)
        try {
            val fetch = repository.fetch(city).getOrElse { error ->
                val reason = if (error is CityNotFoundException) {
                    context.getString(R.string.weather_city_not_found)
                } else {
                    error.message ?: error.javaClass.simpleName
                }
                _status.value = WeatherStatus(
                    message = context.getString(R.string.weather_error, reason),
                )
                return
            }
            val outcome = watch.pushWeather(fetch.spec)
            if (outcome.isSuccess) {
                if (fetch.days.isNotEmpty()) {
                    val forecast = watch.pushWeather7(fetch.days)
                    if (!forecast.isSuccess) {
                        FileLog.append("WEATHER7 failed ${describe(forecast)}")
                    }
                }
                settings.setWeatherLastSync(System.currentTimeMillis())
                _status.value = WeatherStatus(
                    message = context.getString(R.string.weather_sent, fetch.resolvedCity),
                )
            } else {
                _status.value = WeatherStatus(
                    message = context.getString(R.string.weather_error, describe(outcome)),
                )
            }
        } finally {
            syncing = false
        }
    }

    private fun describe(outcome: CommandOutcome): String = when (outcome) {
        is CommandOutcome.Failed -> outcome.message
        CommandOutcome.NotConnected -> context.getString(R.string.weather_not_connected)
        CommandOutcome.Timeout -> context.getString(R.string.msg_timeout)
        else -> outcome.toString()
    }
}
