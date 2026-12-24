package com.openwatch.core

/** Which BLE protocol family a watch speaks. */
enum class WatchKind(val label: String, val shortLabel: String) {
    HRYFINE("HryFine", "HryFine"),
    VBAND("V Band (Nopointer)", "V Band"),
}

/** Parsed `03 00` (devFunction) reply of a Nopointer / V Band watch. */
data class VbandFeatures(
    val rawHex: String,
    val name: String,
    val platform: Int,
    val model: Int,
    val heartRate: Boolean = false,
    val bloodPressure: Boolean = false,
    val spo2: Boolean = false,
    val ota: Boolean = false,
    val weather: Boolean = false,
    val clockCount: Int = 0,
    val remind: Boolean = false,
    val step: Boolean = false,
    val sleep: Boolean = false,
    val contacts: Boolean = false,
    val customDial: Boolean = false,
    val moreDial: Boolean = false,
    val unit: Boolean = false,
    val temperature: Boolean = false,
    val mtuChange: Boolean = false,
    val bloodSugar: Boolean = false,
    val telegram: Boolean = false,
)

/** A Nopointer alarm slot: 4 bytes `[enable, hour, minute, repeatMask]`. */
data class VbandAlarm(
    val index: Int,
    val enabled: Boolean,
    val hour: Int,
    val minute: Int,
    val daysMask: Int,
)

/** Settings read back from `62 02` (filter/light screen/HR cycle). */
data class VbandNotificationSettings(
    val rawHex: String,
    val call: Boolean = false,
    val sms: Boolean = false,
    val wechat: Boolean = false,
    val qq: Boolean = false,
    val facebook: Boolean = false,
    val twitter: Boolean = false,
    val whatsapp: Boolean = false,
    val linkedin: Boolean = false,
    val skype: Boolean = false,
    val line: Boolean = false,
    val kakao: Boolean = false,
    val viber: Boolean = false,
    val instagram: Boolean = false,
    val messenger: Boolean = false,
    val other: Boolean = false,
    val lightScreen: Boolean = false,
    val hrMeasureCycle: Boolean = false,
    val heartCycleMinutes: Int = 30,
)

/** Settings read back from `62 04` (sedentary, DND, water). Times are minutes since midnight. */
data class VbandReminders(
    val rawHex: String,
    val sedentaryEnabled: Boolean = false,
    val sedentaryIntervalMinutes: Int = 30,
    val sedentaryStartMinutes: Int = 540,
    val sedentaryEndMinutes: Int = 1320,
    val dndEnabled: Boolean = false,
    val dndStartMinutes: Int = 0,
    val dndEndMinutes: Int = 1439,
    val waterEnabled: Boolean = false,
    val waterIntervalMinutes: Int = 30,
    val waterStartMinutes: Int = 540,
    val waterEndMinutes: Int = 1260,
)

/** Dial info from `67` (`E7`). */
data class VbandDialInfo(
    val rawHex: String,
    val width: Int,
    val height: Int,
    val numberDial: Int,
    val pointDial: Int,
    val imageType: Int,
    val hadCustomBg: Boolean,
    val currentCustomType: Int,
    val moreDialBinSizeMax: Int? = null,
)

/** Current dial index from `62 05` (`E2 05`). */
data class VbandDialSelection(
    val rawHex: String,
    val current: Int,
    val total: Int,
    val tempIndex: Int = 0,
    val dlhIndex: Int = 0,
)

/** One sleep record (hourly buckets reported by `95`). */
data class VbandSleepRecord(
    val timeRaw: Long,
    val minutes: Int,
    val type: Int,
)

data class VbandSleepDay(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val records: List<VbandSleepRecord>,
) {
    val deepMinutes: Int get() = records.filter { it.type == 1 }.sumOf { it.minutes }
    val lightMinutes: Int get() = records.filter { it.type == 2 }.sumOf { it.minutes }
    val awakeMinutes: Int get() = records.filter { it.type == 3 }.sumOf { it.minutes }
    val remMinutes: Int get() = records.filter { it.type == 4 }.sumOf { it.minutes }
    val totalMinutes: Int get() = records.sumOf { it.minutes }
}

/** Health sample from `96` / `97`: HR, BP, SpO2 at one timestamp. */
data class VbandHealthRecord(
    val timeRaw: Long,
    val heartRate: Int,
    val bpHigh: Int,
    val bpLow: Int,
    val spo2: Int,
)

data class VbandHealthDay(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val records: List<VbandHealthRecord>,
)

data class VbandTemperatureRecord(
    val timeRaw: Long,
    val celsius: Double,
)

data class VbandTemperatureDay(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val records: List<VbandTemperatureRecord>,
)

/** Live measurement state from `E0` (type, running) and `E1`/`97` results. */
data class VbandMeasurement(
    val type: Int? = null,
    val running: Boolean = false,
    val heartRate: Int? = null,
    val bpHigh: Int? = null,
    val bpLow: Int? = null,
    val spo2: Int? = null,
    val avgHeartRate: Int? = null,
    val maxHeartRate: Int? = null,
    val minHeartRate: Int? = null,
    val rawHex: String = "",
)

/** Everything the V Band protocol decodes; filled by NpWatchConnectionManager. */
data class VbandSnapshot(
    val features: VbandFeatures? = null,
    val firmware: String? = null,
    val firmwareVersion: String? = null,
    val profile: VbandProfile? = null,
    val stepsToday: VbandStepsTotal? = null,
    val stepsDay: VbandStepsDay? = null,
    val sleepDay: VbandSleepDay? = null,
    val healthDay: VbandHealthDay? = null,
    val temperatureDay: VbandTemperatureDay? = null,
    val notificationSettings: VbandNotificationSettings? = null,
    val alarms: List<VbandAlarm> = emptyList(),
    val reminders: VbandReminders? = null,
    val dialInfo: VbandDialInfo? = null,
    val dialSelection: VbandDialSelection? = null,
    val measurement: VbandMeasurement? = null,
    val metricUnits: Boolean? = null,
    val disconnectReminder: Boolean? = null,
    val temperatureMonitoring: Boolean? = null,
    val alarmNames: Map<Int, String> = emptyMap(),
    val updatedAt: Long = 0L,
)

data class VbandProfile(
    val rawHex: String,
    val weightKg: Double? = null,
    val age: Int? = null,
    val heightCm: Int? = null,
    val sex: Int? = null,
    val goalSteps: Int? = null,
)

data class VbandStepsTotal(
    val rawHex: String,
    val steps: Int,
    val calories: Int,
    val distanceMeters: Int,
    val activeMinutes: Int,
)

data class VbandStepsDay(
    val rawHex: String,
    val year: Int,
    val month: Int,
    val day: Int,
    val records: List<VbandStepsRecord>,
) {
    val totalSteps: Int get() = records.sumOf { it.steps }
    val totalCalories: Int get() = records.sumOf { it.calories }
    val totalDistanceMeters: Int get() = records.sumOf { it.distanceMeters }
    val totalActiveMinutes: Int get() = records.sumOf { it.activeMinutes }
}

data class VbandStepsRecord(
    val hour: Int?,
    val steps: Int,
    val calories: Int,
    val distanceMeters: Int,
    val activeMinutes: Int,
)
