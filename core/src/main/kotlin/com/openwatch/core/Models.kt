package com.openwatch.core

import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionStatus {
    IDLE,
    SCANNING,
    CONNECTING,
    DISCOVERING,
    READY,
    RECONNECTING,
    DISCONNECTED,
    BLUETOOTH_OFF,
    PERMISSION_REQUIRED,
    FAILED,
}

data class ConnectionState(
    val status: ConnectionStatus = ConnectionStatus.IDLE,
    val deviceName: String? = null,
    val address: String? = null,
    val reason: String? = null,
    val attempt: Int = 0,
    val nextRetryInMs: Long? = null,
)

data class ScannedWatch(
    val address: String,
    val name: String,
    val rssi: Int,
    val likelyHryFine: Boolean,
    val kind: WatchKind = WatchKind.HRYFINE,
)

data class GattDescriptorInfo(
    val uuid: String,
    val permissions: String,
)

data class GattCharacteristicInfo(
    val uuid: String,
    val properties: String,
    val permissions: String,
    val descriptors: List<GattDescriptorInfo> = emptyList(),
)

data class GattServiceInfo(
    val uuid: String,
    val type: String,
    val characteristics: List<GattCharacteristicInfo> = emptyList(),
)

data class BatteryState(
    val percent: Int? = null,
    val updatedAt: Long = 0L,
)

data class DeviceInfo(
    val name: String? = null,
    val address: String? = null,
    val manufacturer: String? = null,
    val model: String? = null,
    val firmware: String? = null,
    val hardware: String? = null,
    val serial: String? = null,
    val project: String? = null,
    val platform: String? = null,
)

/** Capability flags decoded from the vendor-specific 27-byte block (command 0x19 key 0x00). */
enum class Feature(
    val byteIndex: Int,
    val mask: Int,
    val inverted: Boolean = false,
) {
    BLE3(1, 0x80),
    CONTACTS(1, 0x40),
    TEMPERATURE(1, 0x10),
    HOUR_FORMAT_SWITCH(1, 0x08),
    UNIT_SWITCH(1, 0x04),
    LANGUAGE(1, 0x02),
    BLOOD_OXYGEN(1, 0x01),

    WATCHFACE_SET(2, 0x80),
    WATCHFACE_CUSTOM(2, 0x40),
    WATCHFACE_PUSH(2, 0x20),
    CHOOSE_PAPER(2, 0x10, inverted = true),

    VIBER(3, 0x40),

    HEART_RATE_UI(14, 0x80, inverted = true),
    BLOOD_PRESSURE_UI(14, 0x40, inverted = true),
    PUSH_CALL(14, 0x20),
    SOS(14, 0x10),
    CONTACTS_200(14, 0x08),
    ZALO(14, 0x01),

    RAISE_WAKE(15, 0x80, inverted = true),
    PAIR(15, 0x40),
    DEVICE_INFO(15, 0x20),
    SDK_DEVICE(15, 0x10),
    TAKE_MEDICINE(15, 0x08),
    DRINK_WATER(15, 0x04),
    NEW_MSG_SETTINGS(15, 0x02),
    WORKOUT(15, 0x01),

    SCAN_CONNECT(16, 0x80),
    OTA(16, 0x40),

    GLUCOSE_UI(18, 0x10, inverted = true),
    WEATHER_7DAY(18, 0x08),
    USER_NAME(18, 0x04),
    DIY_ONLINE_FACE(18, 0x02),
    DIY_DEFAULT_FACE(18, 0x01),
    BMP_565(18, 0x80),
    CODE_8BYTES(18, 0x40),
    BIN_PREVIEW(18, 0x20, inverted = true),

    SEDENTARY(19, 0x80),
    PAYMENT_CODE(19, 0x20),
    MAC_XOR55(19, 0x10),
    SOCIAL_CODE(19, 0x08),
    VIBRATE_DISABLE(19, 0x04),

    SCREEN_ON_TIME(23, 0x80),
    SLEEP_UI(23, 0x40, inverted = true),
    SLEEP_AWAKE_HIDE(23, 0x08),

    SEDENTARY_2(24, 0x20, inverted = true),

    ALL_DAY_LIGHT_UP(25, 0x02),
    POWER_SAVE_UI(25, 0x40, inverted = true),
    SOCIAL_TYPE(25, 0x01),

    HID(26, 0x01),
    ALL_DAY_DND(26, 0x08),
    POWER_SAVE_SWITCH(26, 0x40),
    PAYMENT_TYPE(26, 0x80),
    ;

    fun isEnabled(block: ByteArray): Boolean {
        if (block.size <= byteIndex) return false
        val bit = (block[byteIndex].toInt() and mask) != 0
        return if (inverted) !bit else bit
    }
}

data class Features(
    val rawHex: String,
    val enabled: Set<Feature>,
    /** Number of meaningful capability bytes after trimming a repeated header/trailer. */
    val byteCount: Int = 27,
    /** Optional repeated header or other uninterpreted bytes after the capability block. */
    val trailingHex: String = "",
) {
    operator fun contains(feature: Feature): Boolean = feature in enabled
}

data class WatchFaces(
    val count: Int,
    val activeCode: String,
    val codes: List<String>,
    val backgroundLimitBytes: Long?,
    val faceLimitBytes: Long?,
    val codeBytes: Int = 8,
)

sealed interface CommandOutcome {
    data class Acked(val command: Int, val key: Int) : CommandOutcome
    data class Data(val command: Int, val key: Int, val payload: ByteArray) : CommandOutcome
    data object Timeout : CommandOutcome
    data object NotConnected : CommandOutcome
    data class Failed(val message: String) : CommandOutcome

    val isSuccess: Boolean
        get() = this is Acked || this is Data
}

sealed interface WatchEvent {
    data object FindPhone : WatchEvent
    data object CameraOpen : WatchEvent
    data object CameraCapture : WatchEvent
    data object CameraClose : WatchEvent
    data object MediaNext : WatchEvent
    data object MediaPrevious : WatchEvent
    data object MediaPlayPause : WatchEvent
    data class RawFrame(val command: Int, val key: Int, val payloadHex: String) : WatchEvent
    data class HeartRateRaw(val hex: String) : WatchEvent
    data class Spo2Raw(val hex: String) : WatchEvent
    data class BloodPressureRaw(val hex: String) : WatchEvent
    data class ActivityDayData(val day: ActivityDay) : WatchEvent
    data class DailyActivityData(val total: ActivityTotal) : WatchEvent
    data class ActivityBlock(val hex: String) : WatchEvent
    data class SleepSummaryData(val summary: SleepSummary) : WatchEvent
}

data class LogEntry(
    val timestamp: Long,
    val direction: Direction,
    val label: String,
    val hex: String,
) {
    enum class Direction { TX, RX, SYSTEM }
}

interface WatchDevice {
    val state: StateFlow<ConnectionState>
    val battery: StateFlow<BatteryState?>
    val info: StateFlow<DeviceInfo?>
    val features: StateFlow<Features?>
    val faces: StateFlow<WatchFaces?>
    val snapshot: StateFlow<WatchSnapshot>
    val gatt: StateFlow<List<GattServiceInfo>?>
    val mtu: StateFlow<Int?>
    val events: SharedFlow<WatchEvent>
    val logs: SharedFlow<LogEntry>
    val lastSyncAt: StateFlow<Long?>

    suspend fun connect(address: String, name: String? = null)
    fun disconnect()
    suspend fun reconnect()

    suspend fun syncTime(): CommandOutcome
    suspend fun findWatch(): CommandOutcome
    suspend fun readDeviceInfo(): CommandOutcome
    suspend fun readFeatures(): CommandOutcome
    suspend fun readWatchFaces(): CommandOutcome
    suspend fun pushNotification(appType: Int, text: String): CommandOutcome
    suspend fun pushWeather(spec: WeatherSpec): CommandOutcome = CommandOutcome.NotConnected
    suspend fun pushCall(active: Boolean, caller: String): CommandOutcome
    suspend fun setLanguage(code: Int): CommandOutcome
    suspend fun set24Hour(enabled: Boolean): CommandOutcome
    suspend fun setStepGoal(steps: Int): CommandOutcome
    suspend fun setHeartRateSensor(enabled: Boolean): CommandOutcome
    suspend fun requestActivity(): CommandOutcome
    suspend fun refreshSnapshot(): List<QueryResult>
    suspend fun selectWatchFace(codeHex: String): CommandOutcome
    suspend fun setSedentary(
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        threshold: Int = 0,
        daysMask: Int = 0x7F,
        enabled: Boolean = true,
        lunchBreak: Boolean = false,
    ): CommandOutcome
    suspend fun setWaterReminder(
        enabled: Boolean,
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        daysMask: Int = 0x7F,
        lunchBreak: Boolean = false,
    ): CommandOutcome
    suspend fun writeAlarms(alarms: List<AlarmWrite>): CommandOutcome
    suspend fun setUnits(metric: Boolean): CommandOutcome
    suspend fun startSpo2(enabled: Boolean): CommandOutcome
    suspend fun startBloodPressure(enabled: Boolean): CommandOutcome
    suspend fun pushWeather7(days: List<DailyWeather>): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setRaiseWake(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setSleepMonitoring(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setDnd(enabled: Boolean, startMinutes: Int, endMinutes: Int): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setAutoHeart(
        enabled: Boolean,
        sleepHeart: Boolean,
        cycleMinutes: Int,
        startMinutes: Int,
        endMinutes: Int,
    ): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setVibration(enabled: Boolean): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setWearingLeft(left: Boolean): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setProfile(sex: Int, age: Int, heightCm: Int, weightKg: Int): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setUserName(name: String): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setPowerSave(enabled: Boolean): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setCameraMode(enabled: Boolean): CommandOutcome = CommandOutcome.NotConnected
    suspend fun setSos(name: String, number: String): CommandOutcome = CommandOutcome.NotConnected
    suspend fun syncContacts(contacts: List<Contact>): CommandOutcome = CommandOutcome.NotConnected
}

data class WatchLanguage(
    val code: Int,
    val tag: String,
    val displayName: String,
)

object WatchLanguages {
    /** Exact HryFine DeviceLanguageUtils table. English is 0, Russian is 11. */
    val all: List<WatchLanguage> = listOf(
        WatchLanguage(0, "en", "English"),
        WatchLanguage(1, "zh", "中文"),
        WatchLanguage(2, "zh-", "繁體中文"),
        WatchLanguage(3, "fr", "Français"),
        WatchLanguage(4, "es", "Español"),
        WatchLanguage(5, "pl", "Polski"),
        WatchLanguage(6, "pt", "Português"),
        WatchLanguage(7, "it", "Italiano"),
        WatchLanguage(8, "de", "Deutsch"),
        WatchLanguage(9, "nl", "Nederlands"),
        WatchLanguage(10, "tr", "Türkçe"),
        WatchLanguage(11, "ru", "Русский"),
        WatchLanguage(12, "cz", "Čeština"),
        WatchLanguage(13, "fa", "فارسی"),
        WatchLanguage(14, "hu", "Magyar"),
        WatchLanguage(15, "el", "Ελληνικά"),
        WatchLanguage(16, "ar", "العربية"),
        WatchLanguage(17, "tl", "Tagalog"),
        WatchLanguage(18, "ms", "Bahasa Melayu"),
        WatchLanguage(19, "in", "Bahasa Indonesia"),
        WatchLanguage(20, "vi", "Tiếng Việt"),
        WatchLanguage(21, "th", "ไทย"),
        WatchLanguage(22, "my", "မြန်မာ"),
        WatchLanguage(23, "hi", "हिन्दी"),
        WatchLanguage(24, "ko", "한국어"),
        WatchLanguage(25, "ja", "日本語"),
        WatchLanguage(26, "sv", "Svenska"),
        WatchLanguage(27, "iw", "עברית"),
        WatchLanguage(28, "fi", "Suomi"),
        WatchLanguage(29, "uk", "Українська"),
        WatchLanguage(30, "hr", "Hrvatski"),
        WatchLanguage(31, "km", "ខ្មែរ"),
        WatchLanguage(32, "bg", "Български"),
        WatchLanguage(33, "ur", "اردو"),
        WatchLanguage(34, "da", "Dansk"),
        WatchLanguage(35, "ro", "Română"),
        WatchLanguage(36, "sl", "Slovenščina"),
        WatchLanguage(37, "bn", "বাংলা"),
        WatchLanguage(38, "sk", "Slovenčina"),
    )

    fun byCode(code: Int): WatchLanguage? = all.firstOrNull { it.code == code }
}

/**
 * Notification app type ids accepted by command 0x02 key 0x12.
 *
 * Field-verified HryFine table (1-based): 1 SMS, 8 WhatsApp, 21 Telegram,
 * 22 VK. Type 0 is not a message type; type 13 ("other") was ACKed but did
 * not appear on this watch. Types 15/21/22 also rendered; 1 and 8 were
 * visually confirmed with their own icons on 2026-12-14.
 */
enum class NotificationApp(val id: Int, val label: String) {
    CALL(0, "Call"),
    SMS(1, "SMS"),
    QQ(2, "QQ"),
    WECHAT(3, "WeChat"),
    FACEBOOK(4, "Facebook"),
    TWITTER(5, "Twitter"),
    SKYPE(6, "Skype"),
    LINE(7, "LINE"),
    WHATSAPP(8, "WhatsApp"),
    KAKAO(9, "KakaoTalk"),
    INSTAGRAM(10, "Instagram"),
    VIBER(11, "Viber"),
    ZALO(12, "Zalo"),
    OTHER(13, "Other"),
    DINGDING(14, "DingTalk"),
    WEIBO(15, "Weibo"),
    ALIPAY(16, "Alipay"),
    TEAMS(17, "Teams"),
    SNAPCHAT(18, "Snapchat"),
    MESSENGER(19, "Messenger"),
    LINKEDIN(20, "LinkedIn"),
    TELEGRAM(21, "Telegram"),
    VK(22, "VK"),
    OUTLOOK(23, "Outlook"),
    MAX(27, "MAX"),
    ;
}
