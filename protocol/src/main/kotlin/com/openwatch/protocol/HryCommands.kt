package com.openwatch.protocol

import com.openwatch.core.WeatherSpec
import java.time.LocalDateTime

data class AlarmSpec(
    val year: Int,
    val month: Int,
    /** Calendar day of month (5 packed bits), not a weekday. */
    val day: Int,
    val hour: Int,
    val minute: Int,
    val id: Int,
    val daysMask: Int,
)

object HryCommands {
    const val EVERYDAY_MASK = 0x7F
    const val DAY_SUNDAY = 0x40
    const val DAY_MONDAY = 0x01
    const val DAY_TUESDAY = 0x02
    const val DAY_WEDNESDAY = 0x04
    const val DAY_THURSDAY = 0x08
    const val DAY_FRIDAY = 0x10
    const val DAY_SATURDAY = 0x20

    fun timeSync(dateTime: LocalDateTime): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, Hry.KEY_TIME, HryTime.encode(dateTime))

    fun findWatch(enabled: Boolean = true): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, Hry.KEY_FIND_WATCH, byteArrayOf(if (enabled) 1 else 0))

    fun notification(appType: Int, text: String): HryFrame {
        val textBytes = truncateUtf8(text, 196)
        val payload = ByteArray(3 + textBytes.size)
        payload[0] = appType.toByte()
        textBytes.copyInto(payload, 3)
        return HryFrame(Hry.CMD_SETTINGS, Hry.KEY_NOTIFICATION, payload)
    }

    fun incomingCall(active: Boolean, callerName: String = ""): HryFrame {
        val nameBytes = truncateUtf8(callerName, 64)
        val payload = ByteArray(2 + nameBytes.size)
        payload[0] = if (active) 1 else 0
        nameBytes.copyInto(payload, 2)
        return HryFrame(Hry.CMD_SETTINGS, Hry.KEY_CALL, payload)
    }

    fun setLanguage(code: Int): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, Hry.KEY_LANGUAGE, byteArrayOf(code.toByte()))

    /**
     * Payload 0x00 selects 24-hour format according to the APK-derived generator.
     * The Polosmart research claims the opposite; the setting is exposed as experimental.
     */
    fun set24Hour(enabled: Boolean): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, Hry.KEY_HOUR_FORMAT, byteArrayOf(if (enabled) 0 else 1))

    /**
     * 02/1D weather payload:
     * year hi, year lo, month, day, 0, code, min temp, max temp,
     * city byte length, city UTF-8 (max 50), current temp.
     * Temperatures are signed bytes.
     */
    fun weather(spec: WeatherSpec): HryFrame {
        val cityBytes = truncateUtf8(spec.city, 50)
        val payload = ByteArray(9 + cityBytes.size + 1)
        payload[0] = (spec.year ushr 8).toByte()
        payload[1] = spec.year.toByte()
        payload[2] = spec.month.toByte()
        payload[3] = spec.day.toByte()
        payload[4] = 0
        payload[5] = spec.code.toByte()
        payload[6] = spec.minTemp.coerceIn(-128, 127).toByte()
        payload[7] = spec.maxTemp.coerceIn(-128, 127).toByte()
        payload[8] = cityBytes.size.toByte()
        cityBytes.copyInto(payload, 9)
        payload[9 + cityBytes.size] = spec.currentTemp.coerceIn(-128, 127).toByte()
        return HryFrame(Hry.CMD_SETTINGS, Hry.KEY_WEATHER, payload)
    }

    fun setStepGoal(steps: Int): HryFrame {
        val v = steps.coerceIn(0, 0x7FFFFFFF)
        return HryFrame(
            Hry.CMD_SETTINGS,
            Hry.KEY_STEP_GOAL,
            byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte()),
        )
    }

    fun setHeartRate(enabled: Boolean): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, Hry.KEY_HEART_RATE, byteArrayOf(if (enabled) 1 else 0))

    fun waterReminder(
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        daysMask: Int = EVERYDAY_MASK,
        enabled: Boolean = true,
    ): HryFrame {
        val bucket = (intervalMinutes / 15).coerceIn(1, 15)
        return HryFrame(
            Hry.CMD_SETTINGS,
            Hry.KEY_WATER,
            byteArrayOf(
                0,
                if (enabled) 1 else 0,
                bucket.toByte(),
                startHour.coerceIn(0, 23).toByte(),
                endHour.coerceIn(0, 23).toByte(),
                daysMask.toByte(),
            ),
        )
    }

    fun deleteAllAlarms(): HryFrame = HryFrame(Hry.CMD_SETTINGS, Hry.KEY_ALARM, ByteArray(0))

    fun setAlarms(alarms: List<AlarmSpec>): HryFrame {
        if (alarms.isEmpty()) return deleteAllAlarms()
        val payload = ByteArray(alarms.size * 5)
        alarms.forEachIndexed { index, alarm ->
            val offset = index * 5
            payload[offset] = ((((alarm.year - 2000) shl 2) + ((alarm.month and 15) shr 2)) and 0xFF).toByte()
            payload[offset + 1] =
                (((alarm.month and 3) shl 6) + (alarm.day shl 1) + (alarm.hour shr 4)).toByte()
            payload[offset + 2] = (((alarm.hour and 15) shl 4) + (alarm.minute shr 2)).toByte()
            payload[offset + 3] = (((alarm.minute and 3) shl 6) + (alarm.id shl 3)).toByte()
            payload[offset + 4] = alarm.daysMask.toByte()
        }
        return HryFrame(Hry.CMD_SETTINGS, Hry.KEY_ALARM, payload)
    }

    fun queryFeatures(): HryFrame = HryFrame(Hry.CMD_FEATURES, 0x00, ByteArray(0))
    fun queryDeviceInfo(): HryFrame = HryFrame(Hry.CMD_INFO, 0x00, ByteArray(0))
    fun queryWatchFaces(): HryFrame = HryFrame(Hry.CMD_FACE, 0x01, ByteArray(0))
    fun queryCustomFace(): HryFrame = HryFrame(Hry.CMD_FACE, 0x04, ByteArray(0))
    fun selectWatchFace(code: ByteArray): HryFrame = HryFrame(Hry.CMD_FACE, 0x03, code)
    fun queryAlarms(): HryFrame = HryFrame(0x08, 0x00, ByteArray(0))
    fun querySettings(): HryFrame = HryFrame(0x09, 0x00, ByteArray(0))
    fun queryTodayActivity(): HryFrame = HryFrame(Hry.CMD_ACTIVITY, 0x0A, ByteArray(0))
    fun startActivitySync(): HryFrame = HryFrame(Hry.CMD_ACTIVITY, 0x01, ByteArray(0))
    fun enableRealtimeActivity(enabled: Boolean): HryFrame =
        HryFrame(Hry.CMD_ACTIVITY, 0x06, byteArrayOf(if (enabled) 1 else 0))
    fun queryWaterReminder(): HryFrame = HryFrame(0x11, 0x00, ByteArray(0))
    /** HryFine command 18 decimal (0x12), not 0x18. */
    fun queryNotificationSettings(): HryFrame = HryFrame(Hry.KEY_NOTIFICATION, 0x00, ByteArray(0))
    fun querySedentaryReminder(): HryFrame = HryFrame(Hry.KEY_SEDENTARY_QUERY, 0x00, ByteArray(0))

    /** Enable show + enabled for every HryFine notification channel, including Other. */
    fun enableAllNotifications(): HryFrame {
        val payload = ByteArray(20)
        for (i in 0..11) payload[i] = 0x33
        payload[12] = 0x30 // MAX: show bit 4 + enabled bit 5
        return HryFrame(Hry.CMD_SETTINGS, Hry.KEY_NOTIFICATION_FILTER, payload)
    }
    fun queryOtaIdentity(): HryFrame = HryFrame(0x13, 0x01, ByteArray(0))
    fun queryProductIdentity(): HryFrame = HryFrame(0x20, 0x00, ByteArray(0))
    fun queryBtState(): HryFrame = HryFrame(Hry.CMD_SETTINGS, 0x3C, ByteArray(0))
    fun querySocialTypes(): HryFrame = HryFrame(0x1A, 0x03, ByteArray(0))
    fun queryPaymentTypes(): HryFrame = HryFrame(0x1A, 0x05, ByteArray(0))
    fun queryPowerSave(): HryFrame = HryFrame(0x1A, 0x07, ByteArray(0))
    fun queryMedication(): HryFrame = HryFrame(0x10, 0x00, ByteArray(0))
    fun setUnits(metric: Boolean = true): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, 0x1B, byteArrayOf(if (metric) 0 else 1))
    fun startSpo2(enabled: Boolean): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, 0x1C, byteArrayOf(if (enabled) 1 else 0))
    fun startBloodPressure(enabled: Boolean): HryFrame =
        HryFrame(Hry.CMD_SETTINGS, 0x0E, byteArrayOf(if (enabled) 1 else 0))

    fun setSedentary(
        startHour: Int,
        endHour: Int,
        intervalMinutes: Int,
        threshold: Int = 0,
        daysMask: Int = EVERYDAY_MASK,
        enabled: Boolean = true,
    ): HryFrame {
        val bucket = ((intervalMinutes - 30) / 15).coerceIn(1, 15)
        val th = threshold.coerceIn(0, 0xFFFF)
        return HryFrame(
            Hry.CMD_SETTINGS,
            Hry.KEY_SEDENTARY,
            byteArrayOf(
                0,
                if (enabled) 1 else 0,
                (th ushr 8).toByte(),
                th.toByte(),
                bucket.toByte(),
                startHour.coerceIn(0, 23).toByte(),
                endHour.coerceIn(0, 23).toByte(),
                daysMask.toByte(),
            ),
        )
    }

    private fun truncateUtf8(text: String, maxBytes: Int): ByteArray {
        val bytes = text.toByteArray(Charsets.UTF_8)
        if (bytes.size <= maxBytes) return bytes
        var end = maxBytes
        while (end > 0 && (bytes[end].toInt() and 0xC0) == 0x80) end--
        return bytes.copyOfRange(0, end)
    }
}
