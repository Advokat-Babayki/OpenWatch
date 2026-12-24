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
import com.openwatch.core.BloodPressureSample
import com.openwatch.core.Contact
import com.openwatch.core.HeartRateSample
import com.openwatch.core.SleepSummary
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

data class HeartRateHistoryEntry(
    val date: String,
    val timeSeconds: Int,
    val bpm: Int,
)

data class BloodPressureHistoryEntry(
    val date: String,
    val timeSeconds: Int,
    val systolic: Int,
    val diastolic: Int,
)

data class Spo2HistoryEntry(
    val date: String,
    val timeSeconds: Int,
    val percent: Int,
)

data class SleepHistoryEntry(
    val date: String,
    val startMinutes: Int,
    val lightMinutes: Int,
    val deepMinutes: Int,
    val endMinutes: Int,
    val awakeMinutes: Int,
)

data class UserProfile(
    val name: String = "",
    val sex: Int = 1,
    val age: Int = 22,
    val heightCm: Int = 170,
    val weightKg: Int = 65,
)

data class AppSettings(
    val autoConnect: Boolean = true,
    val lastAddress: String? = null,
    val lastName: String? = null,
    val watchKind: com.openwatch.core.WatchKind = com.openwatch.core.WatchKind.HRYFINE,
    val notificationsEnabled: Boolean = false,
    val noDuplicateNotifications: Boolean = true,
    val disabledPackages: Set<String> = emptySet(),
    val languageCode: Int = 11,
    val use24Hour: Boolean = true,
    val metricUnits: Boolean = true,
    val powerSaveEnabled: Boolean = false,
    val stepGoal: Int = 8000,
    val weatherCity: String = "",
    val weatherLastSync: Long = 0L,
    val activityHistory: List<ActivityHistoryEntry> = emptyList(),
    val pulseHistory: List<PulseHistoryEntry> = emptyList(),
    val heartRateHistory: List<HeartRateHistoryEntry> = emptyList(),
    val bloodPressureHistory: List<BloodPressureHistoryEntry> = emptyList(),
    val spo2History: List<Spo2HistoryEntry> = emptyList(),
    val sleepHistory: List<SleepHistoryEntry> = emptyList(),
    val profile: UserProfile = UserProfile(),
    val contacts: List<Contact> = emptyList(),
)

class SettingsStore(context: Context, scope: CoroutineScope) {
    private object Keys {
        val AUTO_CONNECT = booleanPreferencesKey("auto_connect")
        val LAST_ADDRESS = stringPreferencesKey("last_address")
        val LAST_NAME = stringPreferencesKey("last_name")
        val WATCH_KIND = stringPreferencesKey("watch_kind")
        val NOTIFICATIONS_ENABLED = booleanPreferencesKey("notifications_enabled")
        val NO_DUPLICATE_NOTIFICATIONS = booleanPreferencesKey("no_duplicate_notifications")
        val DISABLED_PACKAGES = stringSetPreferencesKey("disabled_packages")
        val LANGUAGE_CODE = intPreferencesKey("language_code")
        val USE_24_HOUR = booleanPreferencesKey("use_24_hour")
        val METRIC_UNITS = booleanPreferencesKey("metric_units")
        val POWER_SAVE = booleanPreferencesKey("power_save")
        val STEP_GOAL = intPreferencesKey("step_goal")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val WEATHER_LAST_SYNC = longPreferencesKey("weather_last_sync")
        val ACTIVITY_HISTORY = stringPreferencesKey("activity_history")
        val PULSE_HISTORY = stringPreferencesKey("pulse_history")
        val HEART_RATE_HISTORY = stringPreferencesKey("heart_rate_history")
        val BLOOD_PRESSURE_HISTORY = stringPreferencesKey("blood_pressure_history")
        val SPO2_HISTORY = stringPreferencesKey("spo2_history")
        val SLEEP_HISTORY = stringPreferencesKey("sleep_history")
        val PROFILE = stringPreferencesKey("user_profile")
        val CONTACTS = stringPreferencesKey("contacts")
    }

    private val dataStore = context.dataStore

    private val settingsFlow = dataStore.data.map { preferences ->
        AppSettings(
            autoConnect = preferences[Keys.AUTO_CONNECT] ?: true,
            lastAddress = preferences[Keys.LAST_ADDRESS],
            lastName = preferences[Keys.LAST_NAME],
            watchKind = runCatching {
                com.openwatch.core.WatchKind.valueOf(preferences[Keys.WATCH_KIND] ?: "")
            }.getOrDefault(com.openwatch.core.WatchKind.HRYFINE),
            notificationsEnabled = preferences[Keys.NOTIFICATIONS_ENABLED] ?: false,
            noDuplicateNotifications = preferences[Keys.NO_DUPLICATE_NOTIFICATIONS] ?: true,
            disabledPackages = preferences[Keys.DISABLED_PACKAGES] ?: emptySet(),
            languageCode = preferences[Keys.LANGUAGE_CODE] ?: 11,
            use24Hour = preferences[Keys.USE_24_HOUR] ?: true,
            metricUnits = preferences[Keys.METRIC_UNITS] ?: true,
            powerSaveEnabled = preferences[Keys.POWER_SAVE] ?: false,
            stepGoal = preferences[Keys.STEP_GOAL] ?: 8000,
            weatherCity = preferences[Keys.WEATHER_CITY] ?: "",
            weatherLastSync = preferences[Keys.WEATHER_LAST_SYNC] ?: 0L,
            activityHistory = parseActivityHistory(preferences[Keys.ACTIVITY_HISTORY]),
            pulseHistory = parsePulseHistory(preferences[Keys.PULSE_HISTORY]),
            heartRateHistory = parseHeartRateHistory(preferences[Keys.HEART_RATE_HISTORY]),
            bloodPressureHistory = parseBloodPressureHistory(preferences[Keys.BLOOD_PRESSURE_HISTORY]),
            spo2History = parseSpo2History(preferences[Keys.SPO2_HISTORY]),
            sleepHistory = parseSleepHistory(preferences[Keys.SLEEP_HISTORY]),
            profile = parseProfile(preferences[Keys.PROFILE]),
            contacts = parseContacts(preferences[Keys.CONTACTS]),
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

    suspend fun setWatchKind(kind: com.openwatch.core.WatchKind) {
        dataStore.edit { it[Keys.WATCH_KIND] = kind.name }
    }

    suspend fun setAutoConnect(enabled: Boolean) {
        dataStore.edit { it[Keys.AUTO_CONNECT] = enabled }
    }

    suspend fun setNotificationsEnabled(enabled: Boolean) {
        dataStore.edit { it[Keys.NOTIFICATIONS_ENABLED] = enabled }
    }

    suspend fun setNoDuplicateNotifications(enabled: Boolean) {
        dataStore.edit { it[Keys.NO_DUPLICATE_NOTIFICATIONS] = enabled }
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

    suspend fun setPowerSave(enabled: Boolean) {
        dataStore.edit { it[Keys.POWER_SAVE] = enabled }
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
            val updated = (current.filterNot { it.date == date } + entry).sortedBy { it.date }.takeLast(365)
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

    suspend fun recordHeartRate(date: String, samples: List<HeartRateSample>) {
        if (samples.isEmpty()) return
        dataStore.edit { preferences ->
            val current = parseHeartRateHistory(preferences[Keys.HEART_RATE_HISTORY])
            val added = samples.map {
                HeartRateHistoryEntry(date, it.timeRaw.toInt().coerceIn(0, 86399), it.bpm)
            }
            val keys = added.map { it.date to (it.timeSeconds to it.bpm) }.toSet()
            val merged = (current.filterNot { (it.date to (it.timeSeconds to it.bpm)) in keys } + added)
                .groupBy { it.date to it.timeSeconds to it.bpm }
                .map { (_, values) -> values.first() }
                .sortedWith(compareBy<HeartRateHistoryEntry> { it.date }.thenBy { it.timeSeconds })
            val cutoff = java.time.LocalDate.now().minusDays(30).toString()
            val updated = merged.filter { it.date >= cutoff }.takeLast(5000)
            preferences[Keys.HEART_RATE_HISTORY] = JSONArray().apply {
                updated.forEach { item ->
                    put(JSONObject().apply {
                        put("date", item.date)
                        put("time", item.timeSeconds)
                        put("bpm", item.bpm)
                    })
                }
            }.toString()
        }
    }

    suspend fun recordBloodPressure(date: String, samples: List<BloodPressureSample>) {
        if (samples.isEmpty()) return
        dataStore.edit { preferences ->
            val current = parseBloodPressureHistory(preferences[Keys.BLOOD_PRESSURE_HISTORY])
            val added = samples.map {
                BloodPressureHistoryEntry(
                    date,
                    it.timeSeconds.coerceIn(0, 86399),
                    it.systolic,
                    it.diastolic,
                )
            }
            val keys = added.map { it.date to (it.timeSeconds to (it.systolic to it.diastolic)) }.toSet()
            val merged = (current.filterNot {
                (it.date to (it.timeSeconds to (it.systolic to it.diastolic))) in keys
            } + added)
                .groupBy { it.date to it.timeSeconds to it.systolic to it.diastolic }
                .map { (_, values) -> values.first() }
                .sortedWith(compareBy<BloodPressureHistoryEntry> { it.date }.thenBy { it.timeSeconds })
            val cutoff = java.time.LocalDate.now().minusDays(30).toString()
            val updated = merged.filter { it.date >= cutoff }.takeLast(2000)
            preferences[Keys.BLOOD_PRESSURE_HISTORY] = JSONArray().apply {
                updated.forEach { item ->
                    put(JSONObject().apply {
                        put("date", item.date)
                        put("time", item.timeSeconds)
                        put("systolic", item.systolic)
                        put("diastolic", item.diastolic)
                    })
                }
            }.toString()
        }
    }

    suspend fun recordSpo2(date: String, timeSeconds: Int, percent: Int) {
        if (percent !in 50..100) return
        dataStore.edit { preferences ->
            val current = parseSpo2History(preferences[Keys.SPO2_HISTORY])
            val entry = Spo2HistoryEntry(date, timeSeconds.coerceIn(0, 86399), percent)
            val updated = (current.filterNot {
                it.date == entry.date && it.timeSeconds == entry.timeSeconds && it.percent == entry.percent
            } + entry)
                .sortedWith(compareBy<Spo2HistoryEntry> { it.date }.thenBy { it.timeSeconds })
            val cutoff = java.time.LocalDate.now().minusDays(30).toString()
            val pruned = updated.filter { it.date >= cutoff }.takeLast(1000)
            preferences[Keys.SPO2_HISTORY] = JSONArray().apply {
                pruned.forEach { item ->
                    put(JSONObject().apply {
                        put("date", item.date)
                        put("time", item.timeSeconds)
                        put("percent", item.percent)
                    })
                }
            }.toString()
        }
    }

    suspend fun recordSleep(summary: SleepSummary) {
        val date = "%04d-%02d-%02d".format(summary.year, summary.month, summary.day)
        dataStore.edit { preferences ->
            val current = parseSleepHistory(preferences[Keys.SLEEP_HISTORY])
            val entry = SleepHistoryEntry(
                date = date,
                startMinutes = summary.startMinutes,
                lightMinutes = summary.lightMinutes,
                deepMinutes = summary.deepMinutes,
                endMinutes = summary.endMinutes,
                awakeMinutes = summary.awakeMinutes,
            )
            val updated = (current.filterNot { it.date == date } + entry)
                .sortedBy { it.date }
            val cutoff = java.time.LocalDate.now().minusDays(90).toString()
            val pruned = updated.filter { it.date >= cutoff }.takeLast(90)
            preferences[Keys.SLEEP_HISTORY] = JSONArray().apply {
                pruned.forEach { item ->
                    put(JSONObject().apply {
                        put("date", item.date)
                        put("start", item.startMinutes)
                        put("light", item.lightMinutes)
                        put("deep", item.deepMinutes)
                        put("end", item.endMinutes)
                        put("awake", item.awakeMinutes)
                    })
                }
            }.toString()
        }
    }

    suspend fun setProfile(profile: UserProfile) {
        dataStore.edit { preferences ->
            preferences[Keys.PROFILE] = JSONObject().apply {
                put("name", profile.name)
                put("sex", profile.sex)
                put("age", profile.age)
                put("height", profile.heightCm)
                put("weight", profile.weightKg)
            }.toString()
        }
    }

    private fun parseHeartRateHistory(raw: String?): List<HeartRateHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                HeartRateHistoryEntry(
                    date = item.optString("date"),
                    timeSeconds = item.optInt("time"),
                    bpm = item.optInt("bpm"),
                )
            }.filter { it.date.isNotBlank() && it.bpm in 30..220 }
        }.getOrDefault(emptyList())
    }

    private fun parseBloodPressureHistory(raw: String?): List<BloodPressureHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                BloodPressureHistoryEntry(
                    date = item.optString("date"),
                    timeSeconds = item.optInt("time"),
                    systolic = item.optInt("systolic"),
                    diastolic = item.optInt("diastolic"),
                )
            }.filter { it.date.isNotBlank() && it.systolic > 0 && it.diastolic > 0 }
        }.getOrDefault(emptyList())
    }

    private fun parseSpo2History(raw: String?): List<Spo2HistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                Spo2HistoryEntry(
                    date = item.optString("date"),
                    timeSeconds = item.optInt("time"),
                    percent = item.optInt("percent"),
                )
            }.filter { it.date.isNotBlank() && it.percent in 50..100 }
        }.getOrDefault(emptyList())
    }

    private fun parseSleepHistory(raw: String?): List<SleepHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                SleepHistoryEntry(
                    date = item.optString("date"),
                    startMinutes = item.optInt("start"),
                    lightMinutes = item.optInt("light"),
                    deepMinutes = item.optInt("deep"),
                    endMinutes = item.optInt("end"),
                    awakeMinutes = item.optInt("awake"),
                )
            }.filter { it.date.isNotBlank() }
        }.getOrDefault(emptyList())
    }

    suspend fun setContacts(contacts: List<Contact>) {
        dataStore.edit { preferences ->
            preferences[Keys.CONTACTS] = JSONArray().apply {
                contacts.forEach { contact ->
                    put(JSONObject().apply {
                        put("name", contact.name)
                        put("number", contact.number)
                    })
                }
            }.toString()
        }
    }

    private fun parseContacts(raw: String?): List<Contact> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { i ->
                val item = array.optJSONObject(i) ?: return@mapNotNull null
                val name = item.optString("name")
                val number = item.optString("number")
                if (name.isBlank() || number.isBlank()) null else Contact(name, number)
            }
        }.getOrDefault(emptyList())
    }

    private fun parseProfile(raw: String?): UserProfile {
        if (raw.isNullOrBlank()) return UserProfile()
        return runCatching {
            val item = JSONObject(raw)
            UserProfile(
                name = item.optString("name"),
                sex = item.optInt("sex", 1),
                age = item.optInt("age", 22),
                heightCm = item.optInt("height", 170),
                weightKg = item.optInt("weight", 65),
            )
        }.getOrDefault(UserProfile())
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
