package com.openwatch.core

/**
 * Maps Android package names to the watch's notification type ids.
 *
 * The watch settings block exposes 22 channels (ids 0..21). OTHER/OUTLOOK/MAX
 * are outside that range and were ignored in the live test, so callers must
 * use [supportedType] as the actual BLE type.
 */
object NotificationTypeMapper {
    fun map(packageName: String): NotificationApp {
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

    // Field test 2026-12-14: type 15 (VK), 21 (Telegram) and 22 (OTHER) were displayed.
    // Type 0 (SMS) was acknowledged but did not appear, so unverified types are not used.
    fun isSupported(type: NotificationApp): Boolean = type.id in 0..22

    /**
     * Type actually sent to the watch. Only confirmed display types are used:
     * Telegram/VK keep their native ids; every other app uses generic OTHER(22)
     * with its label in the text. This is a delivery policy, not an app whitelist.
     */
    fun supportedType(packageName: String): NotificationApp = when (map(packageName)) {
        NotificationApp.TELEGRAM -> NotificationApp.TELEGRAM
        NotificationApp.VK -> NotificationApp.VK
        else -> NotificationApp.OTHER
    }

    /** True when the app label should be prepended to the text. */
    fun needsLabel(packageName: String): Boolean =
        supportedType(packageName) == NotificationApp.OTHER
}
