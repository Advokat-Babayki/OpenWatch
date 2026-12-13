package com.openwatch.app

import android.app.Application
import com.openwatch.core.LogEntry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

class OpenWatchApplication : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }
}

class AppContainer(application: Application) {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    val settings = SettingsStore(application, scope)
    val watch = com.openwatch.bluetooth.WatchConnectionManager(application, scope)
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
