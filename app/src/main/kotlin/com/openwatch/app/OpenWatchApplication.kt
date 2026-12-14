package com.openwatch.app

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.core.content.ContextCompat
import com.openwatch.core.LogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class OpenWatchApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        if (BuildConfig.DEBUG) {
            // Local-only test hooks used by the hardware harness. Not present in release builds.
            ContextCompat.registerReceiver(
                this,
                object : BroadcastReceiver() {
                    override fun onReceive(context: Context, intent: Intent) {
                        when (intent.action) {
                            ACTION_DEBUG_REFRESH -> container.scope.launch {
                                container.watch.refreshSnapshot()
                            }
                            ACTION_DEBUG_DUMP -> container.scope.launch {
                                val dump = buildString {
                                    appendLine("OpenWatch ${BuildConfig.VERSION_NAME} debug dump")
                                    appendLine("snapshot: ${container.watch.snapshot.value}")
                                    appendLine("lastNotification: ${NotificationInsights.lastSent.value}")
                                    appendLine("logs:")
                                    container.logs.value.forEach { entry ->
                                        appendLine("${entry.timestamp} ${entry.direction} ${entry.label} ${entry.hex}")
                                    }
                                }
                                runCatching {
                                    File(getExternalFilesDir(null), "openwatch-dump.txt").writeText(dump)
                                }
                            }
                            ACTION_DEBUG_NOTIFY_TYPE -> container.scope.launch {
                                val type = intent.getIntExtra(EXTRA_TYPE, 0)
                                val text = intent.getStringExtra(EXTRA_TEXT) ?: "OpenWatch debug type $type"
                                val outcome = runCatching {
                                    container.watch.pushNotification(type, text)
                                }.getOrElse { it.message ?: it.javaClass.simpleName }
                                NotificationInsights.noteResult(
                                    "com.openwatch.app.debug",
                                    type,
                                    text,
                                    outcome.toString(),
                                )
                            }
                            ACTION_DEBUG_SELECT_FACE -> container.scope.launch {
                                intent.getStringExtra(EXTRA_CODE)?.let { code ->
                                    container.watch.selectWatchFace(code)
                                }
                            }
                            ACTION_DEBUG_ENABLE_NOTIFICATIONS -> container.scope.launch {
                                val outcome = runCatching {
                                    container.watch.enableAllNotifications()
                                }.getOrElse { it.message ?: it.javaClass.simpleName }
                                runCatching {
                                    File(getExternalFilesDir(null), "openwatch-notify-filter.txt")
                                        .writeText(outcome.toString())
                                }
                            }
                        }
                    }
                },
                IntentFilter().apply {
                    addAction(ACTION_DEBUG_REFRESH)
                    addAction(ACTION_DEBUG_DUMP)
                    addAction(ACTION_DEBUG_NOTIFY_TYPE)
                    addAction(ACTION_DEBUG_SELECT_FACE)
                    addAction(ACTION_DEBUG_ENABLE_NOTIFICATIONS)
                },
                ContextCompat.RECEIVER_EXPORTED,
            )
        }
    }

    companion object {
        const val ACTION_DEBUG_REFRESH = "com.openwatch.app.DEBUG_REFRESH"
        const val ACTION_DEBUG_DUMP = "com.openwatch.app.DEBUG_DUMP"
        const val ACTION_DEBUG_NOTIFY_TYPE = "com.openwatch.app.DEBUG_NOTIFY_TYPE"
        const val ACTION_DEBUG_SELECT_FACE = "com.openwatch.app.DEBUG_SELECT_FACE"
        const val ACTION_DEBUG_ENABLE_NOTIFICATIONS = "com.openwatch.app.DEBUG_ENABLE_NOTIFICATIONS"
        const val EXTRA_TYPE = "type"
        const val EXTRA_TEXT = "text"
        const val EXTRA_CODE = "code"
    }
}

class AppContainer(application: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(application, scope)
    val watch = com.openwatch.bluetooth.WatchConnectionManager(application, scope)
    val weather = WeatherSyncManager(application, scope, settings, watch)
    val scanner = com.openwatch.bluetooth.WatchScanner(application)

    private val _logs = MutableStateFlow<List<LogEntry>>(emptyList())
    val logs: StateFlow<List<LogEntry>> = _logs.asStateFlow()

    init {
        scope.launch {
            watch.logs.collect { entry ->
                _logs.update { current -> (current + entry).takeLast(300) }
            }
        }
    }

    fun clearLogs() {
        _logs.value = emptyList()
    }
}
