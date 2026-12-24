package com.openwatch.core

/** Parsed result of command 09/00. Unknown records are preserved in [extraRecords]. */
data class WatchSettingsInfo(
    val rawHex: String,
    val stepGoal: Int? = null,
    val languageCode: Int? = null,
    val hour24: Boolean? = null,
    val wearOnLeft: Boolean? = null,
    val androidFlag: Boolean? = null,
    val vibration: Boolean? = null,
    val sleep: WindowSetting? = null,
    val raiseWake: WindowSetting? = null,
    val autoHeart: WindowSetting? = null,
    val dnd: WindowSetting? = null,
    val sedentary: SedentaryReminderInfo? = null,
    val temperatureUnit: Int? = null,
    val metricUnits: Boolean? = null,
    val legacyNotificationFlags: List<Int> = emptyList(),
    val extraRecords: Map<Int, String> = emptyMap(),
    val unparsedTailHex: String? = null,
)

data class WindowSetting(
    val switchRaw: Int,
    val startMinutes: Int,
    val endMinutes: Int,
    val cycleMinutes: Int? = null,
    val heartSleepRaw: Int? = null,
) {
    val enabled: Boolean get() = switchRaw != 0
}

data class SedentaryReminderInfo(
    val rawHex: String,
    val lunchBreakRaw: Int,
    val switchRaw: Int,
    val threshold: Int,
    val intervalMinutes: Int,
    val startHour: Int,
    val endHour: Int,
    val repeatMask: Int,
) {
    val enabled: Boolean get() = switchRaw != 0
}

data class WaterReminderInfo(
    val rawHex: String,
    val lunchBreakRaw: Int,
    val switchRaw: Int,
    val intervalMinutes: Int,
    val startHour: Int,
    val endHour: Int,
    val repeatMask: Int,
) {
    val enabled: Boolean get() = switchRaw != 0
}

/** Writable five-byte alarm record. HryFine uses the creation date plus a day mask. */
data class AlarmWrite(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val id: Int,
    val daysMask: Int,
)

/** A five-byte alarm record: packed time + repeat mask. */
data class WatchAlarm(
    val index: Int,
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int,
    val serialId: Int,
    val repeatMask: Int,
    val rawHex: String,
) {
    val enabled: Boolean get() = repeatMask != 0
}

data class AlarmList(
    val rawHex: String,
    val alarms: List<WatchAlarm>,
)

data class ActivityHour(
    val hour: Int,
    val steps: Int,
    val distanceRaw: Int,
    val caloriesRaw: Long,
)

/**
 * 194-byte 05/02 block: date + 24 hourly slots.
 *
 * Live capture 2026-12-14: 4282 steps, 2826 raw distance, 108518 raw calories.
 * The watch's physical step count matches the sum, so these are hourly increments.
 * Raw distance is metres (2826 -> 2.826 km at 4282 steps); raw calories are
 * small calories (108518 -> 108.518 kcal). Both units still need a visual check
 * against the watch screen.
 */
data class ActivityDay(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val hours: List<ActivityHour>,
) {
    val totalSteps: Int get() = hours.sumOf { it.steps }
    val totalDistanceMeters: Int get() = hours.sumOf { it.distanceRaw }
    val totalCalories: Long get() = hours.sumOf { it.caloriesRaw }
}

/** 05/0C realtime daily total: steps, distance in metres, calories. */
data class ActivityTotal(
    val rawHex: String,
    val steps: Int,
    val distanceMeters: Int,
    val calories: Long,
)

/** Exact 02/1D payload fields; the watch stores one current day. */
data class WeatherSpec(
    val year: Int,
    val month: Int,
    val day: Int,
    val code: Int,
    val minTemp: Int,
    val maxTemp: Int,
    val currentTemp: Int,
    val city: String,
)

data class HeartRateSample(
    val timeRaw: Long,
    val bpm: Int,
    val type: Int = 0,
)

/** Candidate 05/04 layout: date, count, then count × (u32 time/offset, u32 bpm). */
data class HeartRateHistory(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val samples: List<HeartRateSample>,
)

/** 05/0E SpO2 reading, same header as heart-rate samples. */
data class SpO2Reading(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val percent: Int,
    val timeSeconds: Int = 0,
)

/** 05/05 blood-pressure reading: last sample carries systolic and diastolic bytes. */
data class BloodPressureReading(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val systolic: Int,
    val diastolic: Int,
)

data class BloodPressureSample(
    val timeSeconds: Int,
    val systolic: Int,
    val diastolic: Int,
)

data class BloodPressureHistory(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val samples: List<BloodPressureSample>,
)

/** 05/09 sleep summary: date, start offset, light, deep, end offset, awake (minutes). */
data class SleepSummary(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val startMinutes: Int,
    val lightMinutes: Int,
    val deepMinutes: Int,
    val endMinutes: Int,
    val awakeMinutes: Int,
)

/** One phone-book entry synced to the watch (name <= 30 UTF-8 bytes, number <= 20 chars). */
data class Contact(
    val name: String,
    val number: String,
)

/** One day of the 02/23 seven-day weather forecast. */
data class DailyWeather(
    val year: Int,
    val month: Int,
    val day: Int,
    val code: Int,
    val minTemp: Int,
    val maxTemp: Int,
)

data class NotificationChannelSetting(
    val name: String,
    val show: Boolean,
    val enabled: Boolean,
    val rawNibble: Int,
)

data class NotificationSettingsInfo(
    val rawHex: String,
    val channels: List<NotificationChannelSetting>,
    val maxShow: Boolean? = null,
    val maxEnabled: Boolean? = null,
    val trailingHex: String = "",
)

/** 0F/04 custom-face configuration, 17 bytes on the confirmed Jieli layout. */
data class CustomFaceInfo(
    val rawHex: String,
    val faceCode: String,
    val x: Int,
    val y: Int,
    val color: Int,
    val aboveTimeRaw: Int,
    val belowTimeRaw: Int,
    val backgroundUpdateRaw: Int,
)

/** 13/01 update identity: four opaque bytes followed by the F3-style identity strings. */
data class OtaIdentityInfo(
    val rawHex: String,
    val opaquePrefixHex: String,
    val firmware: String? = null,
    val project: String? = null,
)

data class ProductIdentityInfo(
    val rawHex: String,
    val text: String? = null,
)

/** Snapshot of all read-only vendor data, filled by explicit queries. */
data class WatchSnapshot(
    val settings: WatchSettingsInfo? = null,
    val alarms: AlarmList? = null,
    val activity: ActivityDay? = null,
    val water: WaterReminderInfo? = null,
    val faces: WatchFaces? = null,
    val notifications: NotificationSettingsInfo? = null,
    val sedentary: SedentaryReminderInfo? = null,
    val customFace: CustomFaceInfo? = null,
    val otaIdentity: OtaIdentityInfo? = null,
    val productIdentity: ProductIdentityInfo? = null,
    val rawResults: Map<String, String> = emptyMap(),
    val vband: VbandSnapshot? = null,
    val updatedAt: Long = 0L,
    /** Time of the last 05/02 activity frame, not the time of the last generic query. */
    val activityUpdatedAt: Long? = null,
)

data class QueryResult(
    val id: String,
    val outcome: CommandOutcome,
    val payloadHex: String? = null,
)

