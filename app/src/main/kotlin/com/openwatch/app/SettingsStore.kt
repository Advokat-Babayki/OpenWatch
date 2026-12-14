package com.openwatch.app

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.openwatch.core.ActivityDay
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "openwatch_settings")

data class ActivityHistoryEntry(
    val date: String,
    val steps: Int,
    val distanceMeters: Int,
    val calories: Long,
)

data class PulseHistoryEntry(
    val at: Long,
    val bpm: Int,
)

data class AppSettings(
    val autoConnect: Boolean = true,
    val lastAddress: String? = null,
    val lastName: String? = null,
    val notificationsEnabled: Boolean = false,
    val disabledPackages: Set<String> = emptySet(),
    val languageCode: Int = 11,
    val use24Hour: Boolean = true,
    val metricUnits: Boolean = true,
    val stepGoal: Int = 8000,
    val weatherCity: String = "",
    val weatherLastSync: Long = 0L,
    val activityHistory: List<ActivityHistoryEntry> = emptyList(),
    val pulseHistory: List<PulseHistoryEntry> = emptyList(),
)

class SettingsStore(context: Context, scope: CoroutineScope) {
    private object Keys {
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val LAST_ADDRESS = stringPreferencesKey("last_address")
        val LAST_NAME = stringPreferencesKey("last_name")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val DISABLED_PACKAGES = stringSetPreferencesKey("disabled_packages")
        val LANGUAGE_CODE = intPreferencesKey("language_code")
        val USE_24_HOUR = booleanPreferencesKey("use_24_hour")
        val METRIC_UNITS = booleanPreferencesKey("metric_units")
        val STEP_GOAL = intPreferencesKey("step_goal")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val WEATHER_LAST_SYNC = longPreferencesKey("weather_last_sync")
        val ACTIVITY_HISTORY = stringPreferencesKey("activity_history")
        val PULSE_HISTORY = stringPreferencesKey("pulse_history")
    }

    private val dataStore = context.dataStore

    private val settingsFlow = dataStore.data.map { preferences ->
        AppSettings(
            autoConnect = preferences[Keys.AUTO_CONNECT] ?: true,
            lastAddress = preferences[Keys.LAST_ADDRESS],
            lastName = preferences[Keys.LAST_NAME],
            notificationsEnabled = preferences[Keys.NOTIFICATIONS_ENABLED] ?: false,
            disabledPackages = preferences[Keys.DISABLED_PACKAGES] ?: emptySet(),
            languageCode = preferences[Keys.LANGUAGE_CODE] ?: 11,
            use24Hour = preferences[Keys.USE_24_HOUR] ?: true,
            metricUnits = preferences[Keys.METRIC_UNITS] ?: true,
            stepGoal = preferences[Keys.STEP_GOAL] ?: 8000,
            weatherCity = preferences[Keys.WEATHER_CITY] ?: "",
            weatherLastSync = preferences[Keys.WEATHER_LAST_SYNC] ?: 0L,
            activityHistory = parseActivityHistory(preferences[Keys.ACTIVITY_HISTORY]),
            pulseHistory = parsePulseHistory(preferences[Keys.PULSE_HISTORY]),
        )
    }

    val settings: StateFlow<AppSettings> = settingsFlow
        .stateIn(scope, SharingStarted.Eagerly, AppSettings())

    suspend fun awaitSettings(): AppSettings = settingsFlow.first()

    suspend fun setLastDevice(address: String, name: String?) {
        dataStore.edit {
            it[Keys.LAST_ADDRESS] = address
            if (name != null) it[Keys.LAST_NAME] = name
        }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_CONNECT] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setPackageEnabled(packageName: String, enabled: Boolean) {
        dataStore.edit { preferences ->
            val current = preferences[Keys.DISABLED_PACKAGES] ?: emptySet()
            preferences[Keys.DISABLED_PACKAGES] = if (enabled) current - packageName else current + packageName
        }
    }

    suspend fun setLanguage(code: Int) {
        dataStore.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun set24Hour(enabled: Boolean) {
        dataStore.edit { it[Keys.USE_24_HOUR] = enabled }
    }

    suspend fun setMetricUnits(metric: Boolean) {
        dataStore.edit { it[Keys.METRIC_UNITS] = metric }
    }

    suspend fun recordActivity(day: ActivityDay) {
        recordActivityTotals(
            date = "%04d-%02d-%02d".format(day.year, day.month, day.day),
            steps = day.totalSteps,
            distanceMeters = day.totalDistanceMeters,
            calories = day.totalCalories,
        )
    }

    suspend fun recordActivity(date: String, steps: Int, distanceMeters: Int, calories: Long) {
        if (steps == 0 && distanceMeters == 0 && calories == 0L) return
        recordActivityTotals(date, steps, distanceMeters, calories)
    }

    private suspend fun recordActivityTotals(
        date: String,
        steps: Int,
        distanceMeters: Int,
        calories: Long,
    ) {
        dataStore.edit { preferences ->
            val current = parseActivityHistory(preferences[Keys.ACTIVITY_HISTORY])
            val entry = ActivityHistoryEntry(date, steps, distanceMeters, calories)
            val existing = current.firstOrNull { it.date == date }
            if (existing == entry) return@edit
            val updated = (current.filterNot { it.date == date } + entry).sortedBy { it.date }.takeLast(30)
            preferences[Keys.ACTIVITY_HISTORY] = JSONArray().apply {
                updated.forEach { item ->
                    put(JSONObject().apply {
                        put("date", item.date)
                        put("steps", item.steps)
                        put("distance", item.distanceMeters)
                        put("calories", item.calories)
                    })
                }
            }.toString()
        }
    }

    suspend fun recordPulse(bpm: Int) {
        dataStore.edit { preferences ->
            val current = parsePulseHistory(preferences[Keys.PULSE_HISTORY])
            val now = System.currentTimeMillis()
            val last = current.lastOrNull()
            if (last != null && last.bpm == bpm && now - last.at < 30_000) return@edit
            val updated = (current + PulseHistoryEntry(now, bpm)).takeLast(50)
            preferences[Keys.PULSE_HISTORY] = JSONArray().apply {
                updated.forEach { item ->
                    put(JSONObject().apply {
                        put("at", item.at)
                        put("bpm", item.bpm)
                    })
                }
            }.toString()
        }
    }

    private fun parseActivityHistory(raw: String?): List<ActivityHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                ActivityHistoryEntry(
                    date = item.optString("date"),
                    steps = item.optInt("steps"),
                    distanceMeters = item.optInt("distance"),
                    calories = item.optLong("calories"),
                )
            }.filter { it.date.isNotBlank() }.sortedBy { it.date }
        }.getOrDefault(emptyList())
    }

    private fun parsePulseHistory(raw: String?): List<PulseHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                PulseHistoryEntry(item.optLong("at"), item.optInt("bpm"))
            }.filter { it.bpm > 0 }
        }.getOrDefault(emptyList())
    }

    suspend fun setStepGoal(goal: Int) {
        dataStore.edit { it[Keys.STEP_GOAL] = goal }
    }

    suspend fun setWeatherCity(city: String) {
        dataStore.edit { it[Keys.WEATHER_CITY] = city }
    }

    suspend fun setWeatherLastSync(timestamp: Long) {
        dataStore.edit { it[Keys.WEATHER_LAST_SYNC] = timestamp }
    }
}
