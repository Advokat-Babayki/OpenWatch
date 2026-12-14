package com.openwatch.app

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

private val Context.dataStore by preferencesDataStore(name = "openwatch_settings")

data class AppSettings(
    val autoConnect: Boolean = true,
    val lastAddress: String? = null,
    val lastName: String? = null,
    val notificationsEnabled: Boolean = false,
    val disabledPackages: Set<String> = emptySet(),
    val languageCode: Int = 33,
    val use24Hour: Boolean = true,
    val stepGoal: Int = 8000,
    val weatherCity: String = "",
    val weatherLastSync: Long = 0L,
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
        val STEP_GOAL = intPreferencesKey("step_goal")
        val WEATHER_CITY = stringPreferencesKey("weather_city")
        val WEATHER_LAST_SYNC = longPreferencesKey("weather_last_sync")
    }

    private val dataStore = context.dataStore

    private val settingsFlow = dataStore.data.map { preferences ->
        AppSettings(
            autoConnect = preferences[Keys.AUTO_CONNECT] ?: true,
            lastAddress = preferences[Keys.LAST_ADDRESS],
            lastName = preferences[Keys.LAST_NAME],
            notificationsEnabled = preferences[Keys.NOTIFICATIONS_ENABLED] ?: false,
            disabledPackages = preferences[Keys.DISABLED_PACKAGES] ?: emptySet(),
            languageCode = preferences[Keys.LANGUAGE_CODE] ?: 33,
            use24Hour = preferences[Keys.USE_24_HOUR] ?: true,
            stepGoal = preferences[Keys.STEP_GOAL] ?: 8000,
            weatherCity = preferences[Keys.WEATHER_CITY] ?: "",
            weatherLastSync = preferences[Keys.WEATHER_LAST_SYNC] ?: 0L,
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
