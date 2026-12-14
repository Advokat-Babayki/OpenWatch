package com.openwatch.core

/**
 * Maps Android package names to the watch's notification type ids.
 *
 * HryFine type ids are 1-based: 1 SMS, 8 WhatsApp, 21 Telegram, 22 VK.
 * Field test 2026-12-14: types 1 and 8 render with the correct icons;
 * type 13 ("other") was ACKed but did not appear on this watch.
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

    fun isSupported(type: NotificationApp): Boolean = type.id in 0..27

    /**
     * Type actually sent to the watch. Only types whose icon was confirmed on
     * this watch keep their native id: SMS, WhatsApp, Telegram and VK. Every
     * other app is delivered as SMS(1) with its label in the text; type 13
     * (the HryFine "other" id) was not displayed by this firmware.
     */
    fun supportedType(packageName: String): NotificationApp = when (map(packageName)) {
        NotificationApp.SMS,
        NotificationApp.WHATSAPP,
        NotificationApp.TELEGRAM,
        NotificationApp.VK -> map(packageName)
        else -> NotificationApp.SMS
    }

    /** True when a non-SMS app is delivered through the generic SMS channel. */
    fun needsLabel(packageName: String): Boolean =
        supportedType(packageName) == NotificationApp.SMS && map(packageName) != NotificationApp.SMS
}
