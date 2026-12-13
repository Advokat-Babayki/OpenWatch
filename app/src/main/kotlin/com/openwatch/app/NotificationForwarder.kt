package com.openwatch.app

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.openwatch.core.NotificationApp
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

        val title = notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        val body = when {
            title.isNotBlank() && text.isNotBlank() -> "$title: $text"
            text.isNotBlank() -> text
            else -> title
        }
        if (body.isBlank()) return

        val isCall = notification.category == Notification.CATEGORY_CALL
        val key = sbn.key ?: packageName
        val now = System.currentTimeMillis()
        if (isCall) {
            if (key in activeCalls) return
            activeCalls += key
            sendCall(true, title.ifBlank { body })
            return
        }
        val last = recent[key]
        if (last != null && now - last < 3_000) return
        recent[key] = now
        if (recent.size > 100) {
            recent.entries.removeIf { now - it.value > 60_000 }
        }
        sendNotification(NotificationForwarder.appType(packageName), body)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        val key = sbn?.key ?: return
        if (activeCalls.remove(key)) sendCall(false, "")
    }

    private fun sendNotification(appType: NotificationApp, text: String) {
        val watch = container.watch
        if (watch.state.value.status != com.openwatch.core.ConnectionStatus.READY) return
        scope.launch {
            runCatching { watch.pushNotification(appType.id, text) }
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

    companion object {
        fun appType(packageName: String): NotificationApp {
            val pkg = packageName.lowercase()
            return when {
                pkg.contains("messaging") || pkg.contains("mms") || pkg.contains("sms") -> NotificationApp.SMS
                pkg.contains("whatsapp") -> NotificationApp.WHATSAPP
                pkg.contains("telegram") -> NotificationApp.TELEGRAM
                pkg.contains("vkontakte") || pkg == "com.vk.android" -> NotificationApp.VK
                pkg.contains("instagram") -> NotificationApp.INSTAGRAM
                pkg.contains("facebook.orca") || pkg.contains("messenger") -> NotificationApp.MESSENGER
                pkg.contains("facebook") -> NotificationApp.FACEBOOK
                pkg.contains("twitter") -> NotificationApp.TWITTER
                pkg.contains("viber") -> NotificationApp.VIBER
                pkg.contains("snapchat") -> NotificationApp.SNAPCHAT
                pkg.contains("linkedin") -> NotificationApp.LINKEDIN
                pkg.contains("teams") -> NotificationApp.TEAMS
                pkg.contains("outlook") -> NotificationApp.OUTLOOK
                pkg.contains("line") -> NotificationApp.LINE
                pkg.contains("skype") -> NotificationApp.SKYPE
                pkg.contains("kakao") -> NotificationApp.KAKAO
                pkg.contains("wechat") || pkg.contains("tencent.mm") -> NotificationApp.WECHAT
                else -> NotificationApp.OTHER
            }
        }
    }
}
