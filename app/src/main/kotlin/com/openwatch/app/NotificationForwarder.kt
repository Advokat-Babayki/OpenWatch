package com.openwatch.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.NotificationApp
import com.openwatch.core.NotificationText
import com.openwatch.core.NotificationTypeMapper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

data class LastNotification(
    val at: Long,
    val packageName: String,
    val typeId: Int,
    val text: String,
    val result: String,
)

object NotificationInsights {
    private val _apps = MutableStateFlow<Map<String, String>>(emptyMap())
    val apps: StateFlow<Map<String, String>> = _apps.asStateFlow()

    private val _lastSent = MutableStateFlow<LastNotification?>(null)
    val lastSent: StateFlow<LastNotification?> = _lastSent.asStateFlow()

    fun note(packageName: String, label: String) {
        _apps.update { current -> if (current[packageName] == label) current else current + (packageName to label) }
    }

    fun noteResult(packageName: String, typeId: Int, text: String, result: String) {
        _lastSent.value = LastNotification(System.currentTimeMillis(), packageName, typeId, text, result)
        FileLog.append("NOTIFY pkg=$packageName type=$typeId result=$result text=${text.take(120)}")
    }
}

class NotificationForwarder : NotificationListenerService() {
    private data class PendingNotification(
        val packageName: String,
        val type: NotificationApp,
        val text: String,
        val at: Long = System.currentTimeMillis(),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recent = mutableMapOf<String, Long>()
    private val lastBodies = mutableMapOf<String, String>()
    private val activeCalls = mutableSetOf<String>()
    private val pending = ConcurrentLinkedQueue<PendingNotification>()
    private val connecting = AtomicBoolean(false)
    private val flushMutex = Mutex()

    private val container: AppContainer
        get() = (application as OpenWatchApplication).container

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            container.watch.state.collect { state ->
                if (state.status == ConnectionStatus.READY) {
                    flushPending()
                }
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val packageName = sbn.packageName ?: return
        if (packageName == this.packageName) return
        if (notification.flags and Notification.FLAG_GROUP_SUMMARY != 0) return

        val settings = container.settings.settings.value
        val label = runCatching {
            val info = packageManager.getApplicationInfo(packageName, 0)
            packageManager.getApplicationLabel(info).toString()
        }.getOrDefault(packageName)
        NotificationInsights.note(packageName, label)

        if (!settings.notificationsEnabled) return
        if (packageName in settings.disabledPackages) return

        val isCall = notification.category == Notification.CATEGORY_CALL
        val key = sbn.key ?: packageName
        val now = System.currentTimeMillis()
        if (isCall) {
            if (key in activeCalls) return
            activeCalls += key
            sendCall(true, extractContent(notification))
            return
        }
        // Music players, navigation and foreground services must not become permanent watch spam.
        if (notification.flags and Notification.FLAG_ONGOING_EVENT != 0) return

        var body = extractContent(notification)
        if (body.isBlank()) return
        if (NotificationTypeMapper.needsLabel(packageName)) {
            body = "$label: $body"
        }

        val lastBody = lastBodies[key]
        if (lastBody == body) return
        val last = recent[key]
        if (last != null && now - last < 3_000) return
        recent[key] = now
        lastBodies[key] = body
        if (recent.size > 100) {
            recent.entries.removeIf { now - it.value > 60_000 }
            lastBodies.keys.retainAll(recent.keys)
        }

        sendNotification(packageName, NotificationTypeMapper.supportedType(packageName), body)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        if (activeCalls.remove(key)) sendCall(false, "")
    }

    private fun extractContent(notification: Notification): String {
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString().orEmpty()
        val lines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.joinToString("\n") { it.toString() }
            .orEmpty()
        val messaging = runCatching {
            NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
        }.getOrNull()
        val lastMessage = messaging?.messages?.lastOrNull()
        val sender = lastMessage?.person?.name?.toString().orEmpty()
        val messageText = lastMessage?.text?.toString().orEmpty()
        val body = NotificationText.body(messageText, sender, bigText, text, lines)
        return NotificationText.titleAndBody(title, body)
    }

    private fun sendNotification(
        packageName: String,
        type: NotificationApp,
        text: String,
    ) {
        val watch = container.watch
        NotificationInsights.noteResult(packageName, type.id, text, "Android → BLE queued")
        if (watch.state.value.status != ConnectionStatus.READY) {
            while (pending.size >= 10) pending.poll()
            pending.add(PendingNotification(packageName, type, text))
            NotificationInsights.noteResult(packageName, type.id, text, "reconnecting")
            requestConnection()
            return
        }
        scope.launch { pushOne(PendingNotification(packageName, type, text)) }
    }

    private fun requestConnection() {
        if (!connecting.compareAndSet(false, true)) return
        scope.launch {
            try {
                val saved = container.settings.awaitSettings()
                val address = saved.lastAddress ?: return@launch
                val status = container.watch.state.value.status
                if (status == ConnectionStatus.READY || status == ConnectionStatus.CONNECTING) return@launch
                runCatching { WatchService.start(applicationContext) }
                runCatching { container.watch.connect(address, saved.lastName) }
            } finally {
                connecting.set(false)
            }
        }
    }

    private suspend fun pushOne(item: PendingNotification) {
        if (System.currentTimeMillis() - item.at > 60_000) return
        val outcome = runCatching {
            container.watch.pushNotification(item.type.id, item.text)
        }.getOrElse { com.openwatch.core.CommandOutcome.Failed(it.message ?: it.javaClass.simpleName) }
        val phase = when (outcome) {
            is com.openwatch.core.CommandOutcome.Data -> "ACK + data"
            is com.openwatch.core.CommandOutcome.Acked -> "ACK"
            com.openwatch.core.CommandOutcome.Timeout -> "timeout"
            com.openwatch.core.CommandOutcome.NotConnected -> "not connected"
            is com.openwatch.core.CommandOutcome.Failed -> "failed: ${outcome.message}"
        }
        NotificationInsights.noteResult(item.packageName, item.type.id, item.text, phase)
    }

    private fun flushPending() {
        scope.launch {
            flushMutex.withLock {
                if (container.watch.state.value.status != ConnectionStatus.READY) return@withLock
                while (true) {
                    val item = pending.poll() ?: break
                    pushOne(item)
                }
            }
        }
    }

    private fun sendCall(active: Boolean, caller: String) {
        val watch = container.watch
        if (watch.state.value.status != ConnectionStatus.READY) {
            if (active) requestConnection()
            return
        }
        scope.launch {
            runCatching { watch.pushCall(active, caller) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
