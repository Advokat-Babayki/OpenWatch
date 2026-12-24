package com.openwatch.protocol

import java.time.LocalDate
import java.util.Locale

/**
 * Nopointer/Xincore — протокол вторых часов (V Band, BLE-имя U77Plus).
 * Транспорт: сервис 6E40FC00, запись 6E40FC20 (Write Command), notify 6E40FC21.
 * Восстановлено по APK V Band 1.2.1_68 и живым логам KM4 (docs/vband-protocol.md).
 * Кадр — сырые байты без заголовка, длины и CRC; числа big-endian.
 */
object Np {
    const val SERVICE = "6E40FC00-B5A3-F393-E0A9-E50E24DCCA9E"
    const val WRITE = "6E40FC20-B5A3-F393-E0A9-E50E24DCCA9E"
    const val NOTIFY = "6E40FC21-B5A3-F393-E0A9-E50E24DCCA9E"
    const val READ_NOTIFY = "6E40FC31-B5A3-F393-E0A9-E50E24DCCA9E"

    const val OP_TIME = 0x01
    const val OP_SETTINGS = 0x02
    const val OP_FUNCTIONS = 0x03
    const val OP_ENV = 0x04
    const val OP_WEATHER = 0x05
    const val OP_UNITS = 0x11
    const val OP_STEPS = 0x13
    const val OP_BATTERY = 0x14
    const val OP_SLEEP = 0x15
    const val OP_HEALTH = 0x16
    const val OP_TODAY = 0x17
    const val OP_TEMP_HISTORY = 0x1A
    const val OP_FIRMWARE = 0x1F
    const val OP_FIND = 0x51
    const val OP_CAMERA = 0x52
    const val OP_FIND_PHONE = 0x53
    const val OP_CALL_ACTION = 0x55
    const val OP_MEASURE = 0x60
    const val OP_CONTACTS = 0x66
    const val OP_READ_SETTINGS = 0x62
    const val OP_DIAL_INFO = 0x67
    const val OP_TEMP_MEASURE = 0x6A
    const val OP_TEMP_PERIODIC = 0x6E
    const val OP_DISCONNECT_REMINDER = 0x70
    const val OP_NOTIFICATION = 0x73
    const val OP_ALARM_NAME = 0x74

    const val RSP_TIME = 0x81
    const val RSP_SETTINGS_WRITE = 0x82
    const val RSP_FUNCTIONS = 0x83
    const val RSP_WEATHER_ACK = 0x85
    const val RSP_STEPS = 0x93
    const val RSP_BATTERY = 0x94
    const val RSP_SLEEP = 0x95
    const val RSP_HEALTH = 0x96
    const val RSP_MEASURE_DATA = 0x97
    const val RSP_TEMP_HISTORY = 0x9A
    const val RSP_FIRMWARE = 0x9F
    const val RSP_TODAY = 0xB3
    const val RSP_FIND_PHONE_ACK = 0xD3
    const val RSP_MEASURE_STATUS = 0xE0
    const val RSP_MEASURE_AVG = 0xE1
    const val RSP_SETTINGS = 0xE2
    const val RSP_DIAL_INFO = 0xE7
    const val RSP_TEMP_STATUS = 0xEA
    const val RSP_TEMP_VALUE = 0xEB

    const val MEASURE_HR = 0
    const val MEASURE_BP = 1
    const val MEASURE_SPO2 = 2
    const val MEASURE_COMBO = 3
    const val MEASURE_TRAIN = 4

    const val SETTING_PROFILE = 0x01
    const val SETTING_NOTIFICATIONS = 0x02
    const val SETTING_ALARMS = 0x03
    const val SETTING_SEDENTARY_DND_WATER = 0x04
    const val SETTING_DIAL = 0x05
    const val SETTING_ALARMS_2 = 0x06
    const val SETTING_SUGAR_BP = 0x08

    fun hex(bytes: ByteArray): String =
        bytes.joinToString(" ") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }
}

/** Будильник U77Plus: enable, hour, minute, repeat (битовая маска дней, bit0..bit6). */
data class NpAlarm(
    val enabled: Boolean = false,
    val hour: Int = 0,
    val minute: Int = 0,
    val repeatMask: Int = 0,
)

/** Фильтры уведомлений (E2 02 / 02 02): 15 флагов + lightScreen, hrCycle, hrDurationMin. */
data class NpNotificationSettings(
    val skype: Boolean = false,
    val line: Boolean = false,
    val call: Boolean = true,
    val sms: Boolean = true,
    val wechat: Boolean = false,
    val qq: Boolean = false,
    val kakao: Boolean = false,
    val facebook: Boolean = false,
    val twitter: Boolean = false,
    val whatsapp: Boolean = false,
    val linkedin: Boolean = false,
    val viber: Boolean = false,
    val instagram: Boolean = false,
    val messenger: Boolean = false,
    val other: Boolean = true,
    val lightScreen: Boolean = false,
    val hrCycle: Boolean = false,
    val hrDurationMin: Int = 30,
)

/** Сидячий режим, «не беспокоить» и напоминание о воде (E2 04 / 02 04). */
data class NpRemindSettings(
    val sedentaryEnabled: Boolean = false,
    val sedentaryIntervalMin: Int = 30,
    val sedentaryStartHour: Int = 9,
    val sedentaryStartMinute: Int = 0,
    val sedentaryEndHour: Int = 21,
    val sedentaryEndMinute: Int = 0,
    val dndEnabled: Boolean = false,
    val dndStartHour: Int = 0,
    val dndStartMinute: Int = 0,
    val dndEndHour: Int = 23,
    val dndEndMinute: Int = 59,
    val waterEnabled: Boolean = false,
    val waterIntervalMin: Int = 30,
    val waterStartHour: Int = 9,
    val waterStartMinute: Int = 0,
    val waterEndHour: Int = 21,
    val waterEndMinute: Int = 0,
)

object NpCommands {
    private fun be16(v: Int) = byteArrayOf((v shr 8).toByte(), v.toByte())
    private fun be32(v: Long) = byteArrayOf(
        (v shr 24).toByte(), (v shr 16).toByte(), (v shr 8).toByte(), v.toByte(),
    )

    /** 13 байт: 01 + unix-секунды BE4 + смещение зоны (сек) BE4 + 24ч/12ч + язык + chainess + 01. */
    fun timeSync(
        epochSec: Long,
        tzOffsetSec: Int,
        is24h: Boolean,
        language: Int,
        chainess: Boolean = false,
    ): ByteArray = byteArrayOf(0x01) + be32(epochSec) + be32(tzOffsetSec.toLong()) +
        byteArrayOf((if (is24h) 1 else 2).toByte(), language.toByte(), (if (chainess) 1 else 0).toByte(), 1)

    fun battery(): ByteArray = byteArrayOf(0x14)
    fun firmware(): ByteArray = byteArrayOf(0x1F)
    fun functions(): ByteArray = byteArrayOf(0x03, 0x00)
    fun today(): ByteArray = byteArrayOf(0x17, 0x00, 0x00, 0x00)
    fun dialInfo(): ByteArray = byteArrayOf(0x67)
    fun findWatch(on: Boolean): ByteArray = byteArrayOf(0x51, if (on) 1 else 0)
    fun camera(on: Boolean): ByteArray = byteArrayOf(0x52, if (on) 1 else 0)
    fun measureTemp(on: Boolean): ByteArray = byteArrayOf(0x6A, if (on) 1 else 0)
    fun tempPeriodic(on: Boolean, intervalMin: Int = 30): ByteArray =
        byteArrayOf(0x6E, if (on) 1 else 0, intervalMin.toByte())
    fun units(index: Int): ByteArray = byteArrayOf(0x11, index.toByte(), 0, 0)
    fun disconnectReminder(on: Boolean): ByteArray = byteArrayOf(0x70, if (on) 1 else 0)
    fun callAction(accept: Boolean): ByteArray = byteArrayOf(0x55, (if (accept) 2 else 1).toByte(), 0, 0)
    fun findPhoneAck(byte: Int): ByteArray = byteArrayOf(0xD3.toByte(), byte.toByte())

    /** Профиль и цель шагов: 12 байт [02,01, weight×10 BE2, age, height, 76, sex, goal BE4]. */
    fun profile(weightKg: Int, age: Int, heightCm: Int, male: Boolean, goalSteps: Int): ByteArray =
        byteArrayOf(0x02, 0x01) + be16(weightKg * 10) +
            byteArrayOf(age.toByte(), heightCm.toByte(), 76.toByte(), (if (male) 1 else 0).toByte()) + be32(goalSteps.toLong())

    private fun dayCmd(op: Int, date: LocalDate): ByteArray =
        byteArrayOf(op.toByte(), (date.year % 100).toByte(), date.monthValue.toByte(), date.dayOfMonth.toByte())

    fun stepsDay(date: LocalDate): ByteArray = dayCmd(0x13, date)
    fun sleepDay(date: LocalDate): ByteArray = dayCmd(0x15, date)
    fun healthDay(date: LocalDate): ByteArray = dayCmd(0x16, date)
    fun tempDay(date: LocalDate): ByteArray = dayCmd(0x1A, date)

    fun readSettings(sub: Int): ByteArray = byteArrayOf(0x62, sub.toByte())
    fun startMeasure(type: Int): ByteArray = byteArrayOf(0x60, type.toByte(), 1)
    fun stopMeasure(type: Int): ByteArray = byteArrayOf(0x60, type.toByte(), 0)

    /** Будильники: 19 байт [02, 03|06, (enable,hour,minute,repeat) x 4, 0]. */
    fun alarms(alarms: List<NpAlarm>, sub: Int = Np.SETTING_ALARMS): ByteArray {
        val out = ByteArray(19)
        out[0] = 0x02; out[1] = sub.toByte()
        for (i in 0 until 4) {
            val a = alarms.getOrNull(i)
            val o = 2 + i * 4
            out[o] = if (a?.enabled == true) 1 else 0
            out[o + 1] = (a?.hour ?: 0).toByte()
            out[o + 2] = (a?.minute ?: 0).toByte()
            out[o + 3] = (a?.repeatMask ?: 0).toByte()
        }
        return out
    }

    /** Имя будильника: 74 <index> <UTF-8 до 18 байт>. */
    fun alarmName(index: Int, name: String): ByteArray =
        byteArrayOf(0x74, index.toByte()) + name.toByteArray(Charsets.UTF_8).take(18).toByteArray()

    /**
     * Контакт: 20-байтные пакеты [66, idx_hi, idx_lo, field, 0, до 15 байт UTF-8].
     * field: 0 — имя ч.1, 2 — имя ч.2, 3 — имя ч.3, 1 — телефон. Имя до 45 байт, телефон до 15.
     * После пакетов контакта часы отвечают [66, idx_hi, idx_lo, status]; status=1 — можно следующий.
     */
    fun contactPackets(index: Int, name: String, phone: String): List<ByteArray> {
        val packets = ArrayList<ByteArray>()
        val nameBytes = name.toByteArray(Charsets.UTF_8).take(45).toByteArray()
        fun pkt(field: Int, data: ByteArray, from: Int, len: Int): ByteArray {
            val p = ByteArray(20)
            p[0] = 0x66; p[1] = (index shr 8).toByte(); p[2] = index.toByte(); p[3] = field.toByte()
            data.copyInto(p, 5, from, from + len)
            return p
        }
        val n0 = minOf(15, nameBytes.size)
        packets.add(pkt(0, nameBytes, 0, n0))
        if (nameBytes.size > 15) packets.add(pkt(2, nameBytes, 15, minOf(15, nameBytes.size - 15)))
        if (nameBytes.size > 30) packets.add(pkt(3, nameBytes, 30, minOf(15, nameBytes.size - 30)))
        val phoneBytes = phone.toByteArray(Charsets.UTF_8).take(15).toByteArray()
        packets.add(pkt(1, phoneBytes, 0, phoneBytes.size))
        return packets
    }

    fun notificationSettings(cfg: NpNotificationSettings): ByteArray {
        val flags = intArrayOf(
            if (cfg.skype) 1 else 0, if (cfg.line) 1 else 0, if (cfg.call) 1 else 0, if (cfg.sms) 1 else 0,
            if (cfg.wechat) 1 else 0, if (cfg.qq) 1 else 0, if (cfg.kakao) 1 else 0, if (cfg.facebook) 1 else 0,
            if (cfg.twitter) 1 else 0, if (cfg.whatsapp) 1 else 0, if (cfg.linkedin) 1 else 0,
            if (cfg.viber) 1 else 0, if (cfg.instagram) 1 else 0, if (cfg.messenger) 1 else 0,
            if (cfg.other) 1 else 0, if (cfg.lightScreen) 1 else 0, if (cfg.hrCycle) 1 else 0,
            cfg.hrDurationMin,
        )
        return byteArrayOf(0x02, 0x02) + ByteArray(18) { flags[it].toByte() }
    }

    fun remindSettings(cfg: NpRemindSettings): ByteArray = byteArrayOf(0x02, 0x04) + byteArrayOf(
        (if (cfg.sedentaryEnabled) 1 else 0).toByte(), cfg.sedentaryIntervalMin.toByte(),
        cfg.sedentaryStartHour.toByte(), cfg.sedentaryStartMinute.toByte(),
        cfg.sedentaryEndHour.toByte(), cfg.sedentaryEndMinute.toByte(),
        (if (cfg.dndEnabled) 1 else 0).toByte(),
        cfg.dndStartHour.toByte(), cfg.dndStartMinute.toByte(),
        cfg.dndEndHour.toByte(), cfg.dndEndMinute.toByte(),
        (if (cfg.waterEnabled) 1 else 0).toByte(), cfg.waterIntervalMin.toByte(),
        cfg.waterStartHour.toByte(), cfg.waterStartMinute.toByte(),
        cfg.waterEndHour.toByte(), cfg.waterEndMinute.toByte(),
    )

    /** [02,05, last, temp, dlh] — выбрать циферблат/индексы. */
    fun dialSelect(last: Int, temp: Int = 0, dlh: Int = 0): ByteArray =
        byteArrayOf(0x02, 0x05, last.toByte(), temp.toByte(), dlh.toByte())

    /** 69 <style> <dateSwitch> — стиль циферблата и показ даты. */
    fun dialStyle(style: Int, dateSwitch: Boolean): ByteArray =
        byteArrayOf(0x69, style.toByte(), (if (dateSwitch) 1 else 0).toByte())

    /**
     * Погода: 18 байт [05, день0(7), день1(5), день2(5)]:
     * день0: code, signT, |t|, signMin, |min|, signMax, |max|; дни 1-2: code, signMin, |min|, signMax, |max|.
     */
    fun weather(days: List<NpWeatherDay>): ByteArray {
        val out = ByteArray(18)
        out[0] = 0x05
        var o = 1
        for (i in 0 until 3) {
            val d = days.getOrNull(i) ?: NpWeatherDay(0, 0, 0, 0)
            out[o++] = d.code.toByte()
            if (i == 0) {
                out[o++] = sign(d.temperature); out[o++] = absByte(d.temperature)
            }
            out[o++] = sign(d.min); out[o++] = absByte(d.min)
            out[o++] = sign(d.max); out[o++] = absByte(d.max)
        }
        return out
    }

    private fun sign(v: Int): Byte = (if (v > 0) 0 else 1).toByte()
    private fun absByte(v: Int) = (if (v < 0) -v else v).toByte()

    /** УФ/давление: [04, uvi×10, pressureHi, pressureLo, 0]. */
    fun uviPressure(uvi: Double, pressureHpa: Int): ByteArray =
        byteArrayOf(0x04, (uvi * 10).toInt().toByte(), (pressureHpa shr 8).toByte(), pressureHpa.toByte(), 0)

    /**
     * Уведомление: 20-байтные блоки [73, index, type, UTF-8 до 17 байт] (макс. 10) + финальный
     * [73, FF, type, 0...].
     */
    fun notification(text: String, type: Int): List<ByteArray> {
        val payload = text.toByteArray(Charsets.UTF_8).take(17 * 10).toByteArray()
        val packets = ArrayList<ByteArray>()
        var seq = 0
        var offset = 0
        while (offset < payload.size) {
            val chunk = payload.copyOfRange(offset, minOf(offset + 17, payload.size))
            val pkt = ByteArray(20)
            pkt[0] = 0x73; pkt[1] = seq.toByte(); pkt[2] = type.toByte()
            chunk.copyInto(pkt, 3)
            packets.add(pkt)
            offset += 17; seq++
        }
        if (payload.isEmpty()) {
            val pkt = ByteArray(20)
            pkt[0] = 0x73; pkt[1] = 0; pkt[2] = type.toByte()
            packets.add(pkt)
        }
        val term = ByteArray(20)
        term[0] = 0x73; term[1] = 0xFF.toByte(); term[2] = type.toByte()
        packets.add(term)
        return packets
    }
}

data class NpWeatherDay(val code: Int, val temperature: Int, val min: Int, val max: Int)

/** Коды типов уведомлений V Band (73 <index> <type> ...). */
object NpNotify {
    const val CALL = 0
    const val SMS = 1
    const val WECHAT = 2
    const val QQ = 3
    const val FACEBOOK = 5
    const val TWITTER = 6
    const val WHATSAPP = 7
    const val LINKEDIN = 8
    const val SKYPE = 9
    const val LINE = 10
    const val KAKAO = 11
    const val VIBER = 12
    const val INSTAGRAM = 13
    const val OTHER = 14
    const val MESSENGER = 15
    const val TELEGRAM = 16
}

/** WMO (Open-Meteo) → коды погоды V Band (AMap): 0阴 1晴 2多云 3阵雨 4雷阵雨 5雷雨 6大雨 7中雨 8小雨 9大雪 10中雪 11小雪 12雾 13霾. */
object NpWeatherCodes {
    fun code(wmo: Int): Int = when (wmo) {
        0 -> 1
        1, 2 -> 2
        3 -> 0
        45, 48 -> 12
        51, 53, 55, 56, 57 -> 8
        61, 63 -> 7
        65, 66, 67, 82 -> 6
        71 -> 11
        73 -> 10
        75, 77, 85, 86 -> 9
        80, 81 -> 3
        95, 96, 99 -> 4
        else -> 2
    }

    /** Коды HryFine (0 солнце, 1 облачно ночь, 2 облачно, 3 малооблачно, 4 снег, 5 дождь, 6 гроза, 7 зима, 8 ветер) → V Band. */
    fun fromHryFine(code: Int): Int = when (code) {
        0 -> 1
        1 -> 2
        2 -> 0
        3 -> 2
        4 -> 11
        5 -> 8
        6 -> 4
        7 -> 9
        8 -> 2
        else -> 2
    }
}

/** Ответ 83: функции устройства (docs/vband-protocol.md §4). */
data class NpFunctions(
    val deviceName: String = "",
    val firmPlatform: Int = 0,
    val firmModel: Int = 0,
    val hasHeartRate: Boolean = false,
    val hasBloodPressure: Boolean = false,
    val hasSpo2: Boolean = false,
    val hasOta: Boolean = false,
    val hasWeather: Boolean = false,
    val hasStressTest: Boolean = false,
    val hasPpgUpload: Boolean = false,
    val clockCount: Int = 0,
    val hasRemind: Boolean = false,
    val hasNavigation: Boolean = false,
    val hasRealBloodPressure: Boolean = false,
    val hasEbook: Boolean = false,
    val hasStep: Boolean = false,
    val hasSleep: Boolean = false,
    val hasRecording: Boolean = false,
    val hasEcg: Boolean = false,
    val hasBodyFat: Boolean = false,
    val hasSyncContacts: Boolean = false,
    val hasBleAudio: Boolean = false,
    val hasCustomDial: Boolean = false,
    val hasTemp: Boolean = false,
    val hasDeviceSport: Boolean = false,
    val hasMoreDial: Boolean = false,
    val hasWoman: Boolean = false,
    val hasUnit: Boolean = false,
    val hasMtuChange: Boolean = false,
    val hasReceiptCode: Boolean = false,
    val hasNfc: Boolean = false,
    val hasTelegram: Boolean = false,
    val hasBloodSugar: Boolean = false,
    val hasAiChat: Boolean = false,
) {
    companion object {
        fun parse(data: ByteArray): NpFunctions? {
            if (data.size < 12 || (data[0].toInt() and 0xFF) != Np.RSP_FUNCTIONS) return null
            fun b(i: Int) = if (i < data.size) data[i].toInt() and 0xFF else 0
            fun bit(i: Int, m: Int) = (b(i) and m) != 0
            val nameBytes = data.copyOfRange(1, minOf(9, data.size))
            val name = String(nameBytes, Charsets.US_ASCII).substringBefore('\u0000').trim()
            return NpFunctions(
                deviceName = name,
                firmPlatform = b(9),
                firmModel = b(10),
                hasHeartRate = bit(11, 0x01),
                hasBloodPressure = bit(11, 0x02),
                hasSpo2 = bit(11, 0x04),
                hasOta = bit(12, 0x01),
                hasWeather = bit(13, 0x01),
                hasStressTest = bit(13, 0x08),
                hasPpgUpload = bit(13, 0x20),
                clockCount = b(14),
                hasRemind = bit(15, 0x01),
                hasNavigation = bit(15, 0x04),
                hasRealBloodPressure = bit(15, 0x08),
                hasEbook = bit(15, 0x20),
                hasStep = bit(16, 0x01),
                hasSleep = bit(16, 0x02),
                hasRecording = bit(16, 0x20),
                hasEcg = bit(16, 0x40),
                hasBodyFat = bit(16, 0x80),
                hasSyncContacts = bit(17, 0x01),
                hasBleAudio = bit(17, 0x02),
                hasCustomDial = bit(17, 0x04),
                hasTemp = bit(17, 0x08),
                hasDeviceSport = bit(17, 0x20),
                hasMoreDial = bit(17, 0x40),
                hasWoman = bit(17, 0x80),
                hasUnit = bit(18, 0x01),
                hasMtuChange = bit(18, 0x20),
                hasReceiptCode = bit(18, 0x80),
                hasNfc = bit(19, 0x02) || bit(20, 0x04),
                hasTelegram = bit(19, 0x08),
                hasBloodSugar = bit(19, 0x20),
                hasAiChat = bit(19, 0x80),
            )
        }
    }
}

data class NpFirmware(val version: String, val release: String)

data class NpStepHour(
    val year: Int, val month: Int, val day: Int, val hour: Int,
    val steps: Int, val calories: Int, val distanceMeters: Long, val activeMinutes: Int,
)

data class NpTodayTotals(val steps: Int, val calories: Int, val distanceMeters: Long, val activeMinutes: Long)

data class NpSleepRecord(val timestamp: Long, val durationMin: Int, val type: Int)

/** Сон 95: [1..2]==FFFF — день закончен; две записи по 6 байт с [3]: ts BE4, duration, type (1 deep, 2 light, 3 awake, 4 REM). */
data class NpSleepDay(val records: List<NpSleepRecord>, val endOfDay: Boolean)

data class NpHealthRecord(val timestamp: Long, val heartRate: Int, val bpHigh: Int, val bpLow: Int, val spo2: Int)

data class NpHealthDay(val records: List<NpHealthRecord>, val endOfDay: Boolean)

data class NpTempRecord(val timestamp: Long, val temperatureC: Double)

data class NpTempDay(val records: List<NpTempRecord>, val endOfDay: Boolean)

/** Живой U77Plus: E0 <state> <type> (старт E0 01 01, стоп E0 00 01). */
data class NpMeasureStatus(val state: Int, val type: Int)

data class NpMeasureData(val heartRate: Int, val bpHigh: Int, val bpLow: Int, val spo2: Int)

data class NpMeasureAvg(
    val heartRate: Int, val bpHigh: Int, val bpLow: Int, val spo2: Int,
    val avgHeartRate: Int, val maxHeartRate: Int, val minHeartRate: Int,
)

data class NpDialInfo(
    val width: Int, val height: Int, val numberDial: Boolean, val pointDial: Boolean,
    val imageType: Int, val hadCustomBg: Boolean, val currentCustomType: Int,
    val supportDialMode: Int, val moreDialBinSizeMax: Long, val dialShape: Int, val wallpaperLocation: Int,
)

object NpParsers {
    private fun u(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun be16(b: ByteArray, o: Int) = (u(b, o) shl 8) or u(b, o + 1)
    private fun be32(b: ByteArray, o: Int): Long =
        ((u(b, o).toLong()) shl 24) or ((u(b, o + 1).toLong()) shl 16) or
            ((u(b, o + 2).toLong()) shl 8) or u(b, o + 3).toLong()

    fun parseBattery(data: ByteArray): Int? =
        if (data.size >= 2 && u(data, 0) == Np.RSP_BATTERY) u(data, 1) else null

    fun parseTimeAck(data: ByteArray): Boolean = data.isNotEmpty() && u(data, 0) == Np.RSP_TIME

    /** 66 <idx_hi> <idx_lo> <status> — ответ на контакт; 1 — принят, можно следующий. */
    fun parseContactAck(data: ByteArray): Int? =
        if (data.size >= 4 && u(data, 0) == Np.OP_CONTACTS) u(data, 3) else null

    fun parseWeatherAck(data: ByteArray): Boolean = data.isNotEmpty() && u(data, 0) == Np.RSP_WEATHER_ACK

    fun parseFirmware(data: ByteArray): NpFirmware? {
        if (data.size < 14 || u(data, 0) != Np.RSP_FIRMWARE) return null
        val release = String(data, 1, 11, Charsets.US_ASCII).trim()
        val version = be16(data, 12)
        return NpFirmware("${version shr 8}.${version and 0xFF}", release)
    }

    fun parseStepChunk(data: ByteArray): NpStepHour? {
        if (data.size < 17 || u(data, 0) != Np.RSP_STEPS) return null
        if (u(data, 4) == 0xFF) return null
        return NpStepHour(
            year = 2000 + u(data, 1), month = u(data, 2), day = u(data, 3), hour = u(data, 4),
            steps = be32(data, 5).toInt(), calories = be16(data, 9),
            distanceMeters = be32(data, 11), activeMinutes = be16(data, 15),
        )
    }

    fun parseToday(data: ByteArray): NpTodayTotals? {
        if (data.size < 16 || u(data, 0) != Np.RSP_TODAY) return null
        return NpTodayTotals(
            steps = be32(data, 2).toInt(), calories = be16(data, 6),
            distanceMeters = be32(data, 8), activeMinutes = be32(data, 12),
        )
    }

    fun parseSleep(data: ByteArray): NpSleepDay? {
        if (data.size < 3 || u(data, 0) != Np.RSP_SLEEP) return null
        val end = be16(data, 1) == 0xFFFF
        val records = ArrayList<NpSleepRecord>()
        // DevSleepUtil.receiveData разбирает записи и из финального пакета (перед проверкой FFFF).
        for (offset in intArrayOf(3, 9)) {
            if (data.size < offset + 6) break
            val ts = be32(data, offset)
            val dur = u(data, offset + 4)
            val type = u(data, offset + 5)
            if (ts != 0L && dur != 0 && type != 0) records.add(NpSleepRecord(ts, dur, type))
        }
        return NpSleepDay(records, end)
    }

    fun parseHealth(data: ByteArray): NpHealthDay? {
        if (data.size < 3 || u(data, 0) != Np.RSP_HEALTH) return null
        val end = be16(data, 1) == 0xFFFF
        val records = ArrayList<NpHealthRecord>()
        for (offset in intArrayOf(3, 11)) {
            if (data.size < offset + 8) break
            val ts = be32(data, offset)
            if (ts != 0L) records.add(
                NpHealthRecord(ts, u(data, offset + 4), u(data, offset + 5), u(data, offset + 6), u(data, offset + 7)),
            )
        }
        return NpHealthDay(records, end)
    }

    /** 9A <timestamp BE4><temp×10 BE2> ... — записи с [1]; [1..2]==FFFF — конец дня. */
    fun parseTemp(data: ByteArray): NpTempDay? {
        if (data.size < 3 || u(data, 0) != Np.RSP_TEMP_HISTORY) return null
        val end = be16(data, 1) == 0xFFFF
        val records = ArrayList<NpTempRecord>()
        if (end) return NpTempDay(records, true)
        var offset = 1
        while (data.size >= offset + 6) {
            val ts = be32(data, offset)
            if (ts != 0L) records.add(NpTempRecord(ts, be16(data, offset + 4) / 10.0))
            offset += 6
        }
        return NpTempDay(records, false)
    }

    /** E0 <state> <type>. */
    fun parseMeasureStatus(data: ByteArray): NpMeasureStatus? =
        if (data.size >= 3 && u(data, 0) == Np.RSP_MEASURE_STATUS) NpMeasureStatus(state = u(data, 1), type = u(data, 2)) else null

    /** E1 <hr> <bpH> <bpL> <spo2> <avgHr> <maxHr> <minHr>. */
    fun parseMeasureAvg(data: ByteArray): NpMeasureAvg? =
        if (data.size >= 8 && u(data, 0) == Np.RSP_MEASURE_AVG) NpMeasureAvg(
            heartRate = u(data, 1), bpHigh = u(data, 2), bpLow = u(data, 3), spo2 = u(data, 4),
            avgHeartRate = u(data, 5), maxHeartRate = u(data, 6), minHeartRate = u(data, 7),
        ) else null

    /** 97 <hr> <bpH> <bpL> <spo2>. */
    fun parseMeasureData(data: ByteArray): NpMeasureData? =
        if (data.size >= 5 && u(data, 0) == Np.RSP_MEASURE_DATA) NpMeasureData(
            heartRate = u(data, 1), bpHigh = u(data, 2), bpLow = u(data, 3), spo2 = u(data, 4),
        ) else null

    /** EB <hi> <lo> — температура ×10. */
    fun parseTempValue(data: ByteArray): Double? =
        if (data.size >= 3 && u(data, 0) == Np.RSP_TEMP_VALUE) be16(data, 1) / 10.0 else null

    fun parseTempStatus(data: ByteArray): Boolean = data.size >= 2 && u(data, 0) == Np.RSP_TEMP_STATUS

    /** E2 <sub> — настройки; возвращает sub или -1. */
    fun settingsSub(data: ByteArray): Int =
        if (data.size >= 2 && u(data, 0) == Np.RSP_SETTINGS) u(data, 1) else -1

    /** 82 <sub> <status> — подтверждение записи настроек. */
    fun parseSettingsWrite(data: ByteArray): Pair<Int, Int>? =
        if (data.size >= 3 && u(data, 0) == Np.RSP_SETTINGS_WRITE) Pair(u(data, 1), u(data, 2)) else null

    fun parseNotificationSettings(data: ByteArray): NpNotificationSettings? {
        if (data.size < 20 || settingsSub(data) != Np.SETTING_NOTIFICATIONS) return null
        fun f(i: Int) = u(data, i) != 0
        return NpNotificationSettings(
            skype = f(2), line = f(3), call = f(4), sms = f(5), wechat = f(6), qq = f(7),
            kakao = f(8), facebook = f(9), twitter = f(10), whatsapp = f(11), linkedin = f(12),
            viber = f(13), instagram = f(14), messenger = f(15), other = f(16),
            lightScreen = f(17), hrCycle = f(18), hrDurationMin = u(data, 19),
        )
    }

    fun parseAlarms(data: ByteArray): List<NpAlarm>? {
        val sub = settingsSub(data)
        if (data.size < 6 || (sub != Np.SETTING_ALARMS && sub != Np.SETTING_ALARMS_2)) return null
        val list = ArrayList<NpAlarm>()
        var o = 2
        while (data.size >= o + 4) {
            val a = NpAlarm(enabled = u(data, o) != 0, hour = u(data, o + 1), minute = u(data, o + 2), repeatMask = u(data, o + 3))
            if (a.hour < 24 && a.minute < 60) list.add(a)
            o += 4
        }
        return list
    }

    fun parseRemind(data: ByteArray): NpRemindSettings? {
        if (data.size < 19 || settingsSub(data) != Np.SETTING_SEDENTARY_DND_WATER) return null
        return NpRemindSettings(
            sedentaryEnabled = u(data, 2) != 0, sedentaryIntervalMin = u(data, 3),
            sedentaryStartHour = u(data, 4), sedentaryStartMinute = u(data, 5),
            sedentaryEndHour = u(data, 6), sedentaryEndMinute = u(data, 7),
            dndEnabled = u(data, 8) != 0, dndStartHour = u(data, 9), dndStartMinute = u(data, 10),
            dndEndHour = u(data, 11), dndEndMinute = u(data, 12),
            waterEnabled = u(data, 13) != 0, waterIntervalMin = u(data, 14),
            waterStartHour = u(data, 15), waterStartMinute = u(data, 16),
            waterEndHour = u(data, 17), waterEndMinute = u(data, 18),
        )
    }

    /** E2 05 <current> <…> — текущий циферблат. */
    fun parseDialCurrent(data: ByteArray): Pair<Int, Int>? =
        if (data.size >= 4 && settingsSub(data) == Np.SETTING_DIAL) Pair(u(data, 2), u(data, 3)) else null

    fun parseDialInfo(data: ByteArray): NpDialInfo? {
        if (data.size < 10 || u(data, 0) != Np.RSP_DIAL_INFO) return null
        fun at(i: Int, def: Int = 0) = if (i < data.size) u(data, i) else def
        return NpDialInfo(
            width = be16(data, 1), height = be16(data, 3),
            numberDial = at(5) != 0, pointDial = at(6) != 0, imageType = at(7),
            hadCustomBg = at(8) != 0, currentCustomType = at(9),
            supportDialMode = if (data.size >= 12) be16(data, 10) else 0,
            moreDialBinSizeMax = if (data.size >= 16) be32(data, 12) else 0,
            dialShape = at(16), wallpaperLocation = at(17),
        )
    }
}
