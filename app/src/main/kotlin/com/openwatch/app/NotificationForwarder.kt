package com.openwatch.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationCompat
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

object NotificationInsights {
    private val _apps = MutableStateFlow<Map<String, String>>(emptyMap())
    val apps: StateFlow<Map<String, String>> = _apps.asStateFlow()

    fun note(packageName: String, label: String) {
        _apps.update { current -> if (current[packageName] == label) current else current + (packageName to label) }
    }
}

class NotificationForwarder : NotificationListenerService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val recent = mutableMapOf<String, Long>()
    private val lastBodies = mutableMapOf<String, String>()
    private val activeCalls = mutableSetOf<String>()

    private val container: AppContainer
        get() = (application as OpenWatchApplication).container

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

        sendNotification(NotificationTypeMapper.supportedType(packageName), body)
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

    private fun sendNotification(type: com.openwatch.core.NotificationApp, text: String) {
        val watch = container.watch
        if (watch.state.value.status != com.openwatch.core.ConnectionStatus.READY) return
        scope.launch {
            runCatching { watch.pushNotification(type.id, text) }
        }
    }

    private fun sendCall(active: Boolean, caller: String) {
        val watch = container.watch
        if (watch.state.value.status != com.openwatch.core.ConnectionStatus.READY) return
        scope.launch {
            runCatching { watch.pushCall(active, caller) }
        }
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
