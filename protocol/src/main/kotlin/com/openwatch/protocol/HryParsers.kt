package com.openwatch.protocol

import com.openwatch.core.ActivityDay
import com.openwatch.core.ActivityHour
import com.openwatch.core.ActivityTotal
import com.openwatch.core.AlarmList
import com.openwatch.core.BloodPressureHistory
import com.openwatch.core.BloodPressureReading
import com.openwatch.core.BloodPressureSample
import com.openwatch.core.CustomFaceInfo
import com.openwatch.core.DeviceInfo
import com.openwatch.core.Feature
import com.openwatch.core.Features
import com.openwatch.core.HeartRateHistory
import com.openwatch.core.HeartRateSample
import com.openwatch.core.NotificationChannelSetting
import com.openwatch.core.NotificationSettingsInfo
import com.openwatch.core.OtaIdentityInfo
import com.openwatch.core.ProductIdentityInfo
import com.openwatch.core.SedentaryReminderInfo
import com.openwatch.core.SleepSummary
import com.openwatch.core.SpO2Reading
import com.openwatch.core.WatchAlarm
import com.openwatch.core.WatchEvent
import com.openwatch.core.WatchFaces
import com.openwatch.core.WatchSettingsInfo
import com.openwatch.core.WaterReminderInfo
import com.openwatch.core.WindowSetting
import java.util.Locale

object HryParsers {
    fun features(payload: ByteArray): Features? {
        // Capability blocks are AA-prefixed. Our unit returns 22 meaningful bytes followed
        // by four bytes that repeat the first four bytes; those four are not feature flags.
        if (payload.size < 4 || (payload[0].toInt() and 0xFF) != 0xAA) return null
        val repeatedHeader = payload.size > 4 &&
            payload.copyOfRange(payload.size - 4, payload.size)
                .contentEquals(payload.copyOfRange(0, 4))
        val meaningfulSize = if (repeatedHeader) payload.size - 4 else minOf(payload.size, 27)
        if (meaningfulSize < 4) return null
        val block = payload.copyOfRange(0, meaningfulSize)
        // A repeated header is padding, not flags. HryFine reads the same 2A28 value
        // as 26 bytes with zeroes there, which turns the inverted sleep / power-save
        // flags on. Evaluate those trailing bytes as zero to match the official app.
        val flagsBlock = if (repeatedHeader) {
            block + ByteArray(maxOf(0, 26 - block.size))
        } else {
            payload.copyOfRange(0, minOf(payload.size, 27))
        }
        return Features(
            rawHex = Hry.hex(payload),
            enabled = Feature.entries
                .filter { it.byteIndex < flagsBlock.size && it.isEnabled(flagsBlock) }
                .toSet(),
            byteCount = meaningfulSize,
            trailingHex = if (repeatedHeader) {
                Hry.hex(payload.copyOfRange(meaningfulSize, payload.size))
            } else {
                ""
            },
        )
    }

    fun deviceInfo(payload: ByteArray): DeviceInfo? {
        if (payload.size < 3) return null
        var offset = 0
        val versionLength = payload[offset].toInt() and 0xFF
        offset += 1
        if (offset + versionLength > payload.size) return null
        val version = String(payload, offset, versionLength, Charsets.UTF_8)
        offset += versionLength
        if (offset >= payload.size) return DeviceInfo(firmware = version)

        // Some firmwares put a length byte before the project, some start the project directly.
        // The captured V1.38 firmware starts with 'E' (0x45), which is not a valid length here.
        val remaining = payload.size - offset
        val candidateLength = payload[offset].toInt() and 0xFF
        val project = if (candidateLength in 1 until remaining) {
            String(payload, offset + 1, candidateLength, Charsets.UTF_8)
        } else {
            String(payload, offset, remaining, Charsets.UTF_8)
        }
        return DeviceInfo(firmware = version, project = project.ifBlank { null })
    }

    /**
     * 0F/09 installed-face block. The code width comes from 2A28 (2 or 8 bytes).
     * HryFine reads the two limits from the last 8 bytes; the code slots before them may be
     * fixed at 5 even when count is smaller (observed 57-byte 0F/09 with count=4).
     */
    fun watchFaces(payload: ByteArray, codeBytes: Int = 8): WatchFaces? {
        if (codeBytes !in 1..8 || payload.size < 1 + codeBytes) return null
        val count = payload[0].toInt() and 0xFF
        val active = payload.copyOfRange(1, 1 + codeBytes).toHex()
        val hasLimits = payload.size >= 1 + codeBytes + 8
        val codesEnd = if (hasLimits) payload.size - 8 else payload.size
        val codeCount = count.coerceIn(0, ((codesEnd - 1 - codeBytes) / codeBytes).coerceAtLeast(0))
        val codes = mutableListOf<String>()
        var offset = 1 + codeBytes
        repeat(codeCount) {
            if (offset + codeBytes <= codesEnd) {
                codes += payload.copyOfRange(offset, offset + codeBytes).toHex()
            }
            offset += codeBytes
        }
        val backgroundLimit = if (hasLimits) {
            payload.copyOfRange(payload.size - 8, payload.size - 4).toUnsignedLong()
        } else {
            null
        }
        val faceLimit = if (hasLimits) {
            payload.copyOfRange(payload.size - 4, payload.size).toUnsignedLong()
        } else {
            null
        }
        return WatchFaces(
            count = count,
            activeCode = active,
            codes = codes,
            backgroundLimitBytes = backgroundLimit,
            faceLimitBytes = faceLimit,
            codeBytes = codeBytes,
        )
    }

    /**
     * 09/00 settings block: five opaque prefix bytes, then TLV records with fixed value sizes.
     * Unknown tags are preserved instead of guessed.
     */
    fun settings(payload: ByteArray): WatchSettingsInfo? {
        if (payload.size < 5) return null
        var stepGoal: Int? = null
        var languageCode: Int? = null
        var hour24: Boolean? = null
        var wearOnLeft: Boolean? = null
        var androidFlag: Boolean? = null
        var vibration: Boolean? = null
        var sleep: WindowSetting? = null
        var raiseWake: WindowSetting? = null
        var autoHeart: WindowSetting? = null
        var dnd: WindowSetting? = null
        var sedentary: SedentaryReminderInfo? = null
        var temperatureUnit: Int? = null
        var metricUnits: Boolean? = null
        var legacyFlags: List<Int> = emptyList()
        val extra = mutableMapOf<Int, String>()
        var unparsedTail: String? = null
        var offset = 5
        val sizes = mapOf(
            2 to 5, 3 to 9, 5 to 6, 6 to 5, 7 to 6, 8 to 9, 9 to 6, 10 to 8,
            11 to 2, 12 to 2, 13 to 2, 14 to 2, 15 to 2, 17 to 2, 18 to 2,
        )
        while (offset < payload.size) {
            val tag = payload[offset].toInt() and 0xFF
            var size = sizes[tag]
            if (tag == 4) {
                size = 12
                if (offset + 13 <= payload.size) {
                    val maybe = payload[offset + 12].toInt() and 0xFF
                    if (maybe == 0 || maybe == 1) size = 13
                }
            }
            if (size == null) {
                unparsedTail = Hry.hex(payload.copyOfRange(offset, payload.size))
                break
            }
            if (offset + size > payload.size) {
                unparsedTail = Hry.hex(payload.copyOfRange(offset, payload.size))
                break
            }
            val value = payload.copyOfRange(offset + 1, offset + size)
            when (tag) {
                2 -> if (value.size >= 4) {
                    val raw = u32be(value, 0)
                    if (raw <= Int.MAX_VALUE.toLong()) stepGoal = raw.toInt()
                    else extra[tag] = Hry.hex(value)
                }
                3 -> if (value.size >= 8) {
                    sedentary = SedentaryReminderInfo(
                        rawHex = Hry.hex(value),
                        lunchBreakRaw = value[0].toInt() and 0xFF,
                        switchRaw = value[1].toInt() and 0xFF,
                        threshold = u16be(value, 2),
                        intervalMinutes = (value[4].toInt() and 0xFF) * 15 + 30,
                        startHour = value[5].toInt() and 0xFF,
                        endHour = value[6].toInt() and 0xFF,
                        repeatMask = value[7].toInt() and 0x7F,
                    )
                }
                4 -> legacyFlags = value.map { it.toInt() and 0xFF }
                5, 7, 9 -> if (value.size >= 5) {
                    val start = u16be(value, 1)
                    val end = u16be(value, 3)
                    if (start in 0..1439 && end in 0..1439) {
                        val window = WindowSetting(
                            switchRaw = value[0].toInt() and 0xFF,
                            startMinutes = start,
                            endMinutes = end,
                        )
                        when (tag) {
                            5 -> sleep = window
                            7 -> raiseWake = window
                            else -> dnd = window
                        }
                    } else {
                        // Seen once after a settings write; preserve the raw record, do not show nonsense.
                        extra[tag] = Hry.hex(value)
                    }
                }
                6 -> if (value.size >= 4) {
                    wearOnLeft = (value[0].toInt() and 2) != 2
                    androidFlag = (value[1].toInt() and 2) == 2
                    languageCode = value[2].toInt() and 0xFF
                    vibration = (value[3].toInt() and 1) == 1
                }
                8 -> if (value.size >= 8) {
                    // Tag 8: switch, sleep-heart switch, cycle minutes (u16), window start/end (u16).
                    autoHeart = WindowSetting(
                        switchRaw = value[0].toInt() and 0xFF,
                        startMinutes = u16be(value, 4),
                        endMinutes = u16be(value, 6),
                        cycleMinutes = u16be(value, 2),
                        heartSleepRaw = value[1].toInt() and 0xFF,
                    )
                    extra[tag] = Hry.hex(value)
                }
                11 -> if (value.isNotEmpty()) hour24 = (value[0].toInt() and 1) != 1
                12 -> if (value.isNotEmpty()) metricUnits = (value[0].toInt() and 0xFF) == 0
                14 -> if (value.isNotEmpty()) temperatureUnit = value[0].toInt() and 0xFF
                else -> extra[tag] = Hry.hex(value)
            }
            offset += size
        }
        return WatchSettingsInfo(
            rawHex = Hry.hex(payload),
            stepGoal = stepGoal,
            languageCode = languageCode,
            hour24 = hour24,
            wearOnLeft = wearOnLeft,
            androidFlag = androidFlag,
            vibration = vibration,
            sleep = sleep,
            raiseWake = raiseWake,
            autoHeart = autoHeart,
            dnd = dnd,
            sedentary = sedentary,
            temperatureUnit = temperatureUnit,
            metricUnits = metricUnits,
            legacyNotificationFlags = legacyFlags,
            extraRecords = extra,
            unparsedTailHex = unparsedTail,
        )
    }

    /** 08/10 alarm records: five bytes each. */
    fun alarms(payload: ByteArray): AlarmList {
        val alarms = mutableListOf<WatchAlarm>()
        var offset = 0
        var index = 0
        while (offset + 5 <= payload.size) {
            val b0 = payload[offset].toInt() and 0xFF
            val b1 = payload[offset + 1].toInt() and 0xFF
            val b2 = payload[offset + 2].toInt() and 0xFF
            val b3 = payload[offset + 3].toInt() and 0xFF
            alarms += WatchAlarm(
                index = index++,
                year = 2000 + (b0 shr 2),
                month = ((b0 and 3) shl 2) or (b1 shr 6),
                day = (b1 shr 1) and 0x1F,
                hour = ((b1 and 1) shl 4) or (b2 shr 4),
                minute = ((b2 and 0x0F) shl 2) or (b3 shr 6),
                serialId = (b3 shr 3) and 0x07,
                repeatMask = payload[offset + 4].toInt() and 0x7F,
                rawHex = Hry.hex(payload.copyOfRange(offset, offset + 5)),
            )
            offset += 5
        }
        return AlarmList(rawHex = Hry.hex(payload), alarms = alarms)
    }

    /** 05/02 hourly activity: date plus 24 records of steps u16, distance u16, calories u32. */
    fun activity(payload: ByteArray): ActivityDay? {
        if (payload.size < 194) return null
        val b0 = payload[0].toInt() and 0xFF
        val b1 = payload[1].toInt() and 0xFF
        val hours = (0 until 24).map { hour ->
            val offset = 2 + hour * 8
            ActivityHour(
                hour = hour,
                steps = u16be(payload, offset),
                distanceRaw = u16be(payload, offset + 2),
                caloriesRaw = u32be(payload, offset + 4),
            )
        }
        return ActivityDay(
            rawHex = Hry.hex(payload.copyOfRange(0, 194)),
            year = 2000 + ((b0 and 0x7F) shr 1),
            month = ((b0 and 1) shl 3) or (b1 shr 5),
            day = b1 and 0x1F,
            hours = hours,
        )
    }

    /** 05/0C realtime daily total: steps u32, distance metres u32, calories u32. */
    fun dailyActivity(payload: ByteArray): ActivityTotal? {
        if (payload.size < 12) return null
        return ActivityTotal(
            rawHex = Hry.hex(payload.copyOfRange(0, 12)),
            steps = u32be(payload, 0).toInt(),
            distanceMeters = u32be(payload, 4).toInt(),
            calories = u32be(payload, 8),
        )
    }

    /**
     * 05/04 heart-rate records: date u16, count, then count × 8-byte entries:
     * u32 time/offset, type byte, two reserved bytes, BPM byte.
     */
    fun heartRate(payload: ByteArray): HeartRateHistory? {
        if (payload.size < 12) return null
        val b0 = payload[0].toInt() and 0xFF
        val b1 = payload[1].toInt() and 0xFF
        val count = u16be(payload, 2)
        if (count !in 1..50) return null
        val samples = mutableListOf<HeartRateSample>()
        for (i in 0 until count) {
            val offset = 4 + i * 8
            if (offset + 8 > payload.size) break
            val bpm = payload[offset + 7].toInt() and 0xFF
            if (bpm in 30..220) {
                samples += HeartRateSample(
                    timeRaw = u32be(payload, offset),
                    bpm = bpm,
                    type = payload[offset + 4].toInt() and 0xFF,
                )
            }
        }
        if (samples.isEmpty()) return null
        return HeartRateHistory(
            rawHex = Hry.hex(payload),
            year = 2000 + ((b0 and 0x7F) shr 1),
            month = ((b0 and 1) shl 3) or (b1 shr 5),
            day = b1 and 0x1F,
            samples = samples,
        )
    }

    /** 05/0E SpO2: date u16, then a single record with time u32 at 4..7 and percent at 11. */
    fun spo2(payload: ByteArray): SpO2Reading? {
        if (payload.size >= 12) {
            val b0 = payload[0].toInt() and 0xFF
            val b1 = payload[1].toInt() and 0xFF
            val percent = payload[11].toInt() and 0xFF
            if (percent in 50..100) {
                return SpO2Reading(
                    rawHex = Hry.hex(payload),
                    year = 2000 + ((b0 and 0x7F) shr 1),
                    month = ((b0 and 1) shl 3) or (b1 shr 5),
                    day = b1 and 0x1F,
                    percent = percent,
                    timeSeconds = u32be(payload, 4).toInt(),
                )
            }
        }
        val sample = lastVitalSample(payload) ?: return null
        val offset = sample.first
        val value = u32be(payload, offset + 4).toInt().takeIf { it in 50..100 }
            ?: (payload[offset + 7].toInt() and 0xFF).takeIf { it in 50..100 }
            ?: return null
        return SpO2Reading(
            rawHex = Hry.hex(payload),
            year = sample.second.first,
            month = sample.second.second,
            day = sample.second.third,
            percent = value,
        )
    }

    /** 05/05: date u16, count at byte 3, then count × 8-byte samples. */
    fun bloodPressureHistory(payload: ByteArray): BloodPressureHistory? {
        if (payload.size < 12) return null
        val b0 = payload[0].toInt() and 0xFF
        val b1 = payload[1].toInt() and 0xFF
        val count = payload[3].toInt() and 0xFF
        if (count !in 1..50) return null
        val samples = mutableListOf<BloodPressureSample>()
        for (i in 0 until count) {
            val offset = 4 + i * 8
            if (offset + 8 > payload.size) break
            val systolic = payload[offset + 6].toInt() and 0xFF
            val diastolic = payload[offset + 7].toInt() and 0xFF
            if (systolic in 50..300 && diastolic in 30..200 && systolic > diastolic) {
                samples += BloodPressureSample(
                    timeSeconds = u32be(payload, offset).toInt(),
                    systolic = systolic,
                    diastolic = diastolic,
                )
            }
        }
        if (samples.isEmpty()) return null
        return BloodPressureHistory(
            rawHex = Hry.hex(payload),
            year = 2000 + ((b0 and 0x7F) shr 1),
            month = ((b0 and 1) shl 3) or (b1 shr 5),
            day = b1 and 0x1F,
            samples = samples,
        )
    }

    fun bloodPressure(payload: ByteArray): BloodPressureReading? {
        val history = bloodPressureHistory(payload) ?: return null
        val sample = history.samples.last()
        return BloodPressureReading(
            rawHex = history.rawHex,
            year = history.year,
            month = history.month,
            day = history.day,
            systolic = sample.systolic,
            diastolic = sample.diastolic,
        )
    }

    /** 05/09 sleep summary: date, start offset, light, deep, end offset, awake (minutes). */
    fun sleepSummary(payload: ByteArray): SleepSummary? {
        if (payload.size < 12) return null
        val b0 = payload[0].toInt() and 0xFF
        val b1 = payload[1].toInt() and 0xFF
        val year = 2000 + ((b0 and 0x7F) shr 1)
        val month = ((b0 and 1) shl 3) or (b1 shr 5)
        val day = b1 and 0x1F
        if (year !in 2000..2099 || month !in 1..12 || day !in 1..31) return null
        val sleep = SleepSummary(
            rawHex = Hry.hex(payload),
            year = year,
            month = month,
            day = day,
            startMinutes = u16be(payload, 2),
            lightMinutes = u16be(payload, 4),
            deepMinutes = u16be(payload, 6),
            endMinutes = u16be(payload, 8),
            awakeMinutes = u16be(payload, 10),
        )
        if (listOf(sleep.lightMinutes, sleep.deepMinutes, sleep.awakeMinutes).any { it > 1440 }) {
            return SleepSummary(
                rawHex = sleep.rawHex,
                year = year,
                month = month,
                day = day,
                startMinutes = sleep.startMinutes,
                lightMinutes = 0,
                deepMinutes = 0,
                endMinutes = sleep.endMinutes,
                awakeMinutes = 0,
            )
        }
        return sleep
    }

    private fun lastVitalSample(payload: ByteArray): Pair<Int, Triple<Int, Int, Int>>? {
        if (payload.size < 12) return null
        val count = u16be(payload, 2)
        if (count !in 1..50) return null
        val offset = 4 + (count - 1) * 8
        if (offset + 8 > payload.size) return null
        val b0 = payload[0].toInt() and 0xFF
        val b1 = payload[1].toInt() and 0xFF
        val date = Triple(
            2000 + ((b0 and 0x7F) shr 1),
            ((b0 and 1) shl 3) or (b1 shr 5),
            b1 and 0x1F,
        )
        return offset to date
    }

    /** 18/00 notification preferences: 12 bytes with two nibbles per byte, plus optional MAX. */
    fun notificationSettings(payload: ByteArray): NotificationSettingsInfo {
        val names = listOf(
            "calls", "sms", "wechat", "qq", "dingding", "weibo", "alipay", "teams",
            "facebook", "twitter", "whatsapp", "snapchat", "instagram", "messenger",
            "linkedin", "skype", "kakaotalk", "telegram", "vk", "zalo", "viber", "line",
            "other", "outlook",
        )
        val channels = mutableListOf<NotificationChannelSetting>()
        for (i in 0 until minOf(12, payload.size)) {
            val byte = payload[i].toInt() and 0xFF
            val low = byte and 0x0F
            val high = (byte shr 4) and 0x0F
            channels += NotificationChannelSetting(
                name = names.getOrElse(i * 2) { "ch${i * 2}" },
                show = (low and 1) == 1,
                enabled = (low and 2) == 2,
                rawNibble = low,
            )
            channels += NotificationChannelSetting(
                name = names.getOrElse(i * 2 + 1) { "ch${i * 2 + 1}" },
                show = (high and 1) == 1,
                enabled = (high and 2) == 2,
                rawNibble = high,
            )
        }
        // Byte 12 is the MAX channel; bytes 13..19 are reserved.
        val maxByte = if (payload.size > 12) payload[12].toInt() and 0xFF else null
        return NotificationSettingsInfo(
            rawHex = Hry.hex(payload),
            channels = channels,
            maxShow = maxByte?.let { (it and 0x10) == 0x10 },
            maxEnabled = maxByte?.let { (it and 0x20) == 0x20 },
            trailingHex = if (payload.size > 13) Hry.hex(payload.copyOfRange(13, payload.size)) else "",
        )
    }

    fun waterReminder(payload: ByteArray): WaterReminderInfo? {
        if (payload.size < 6) return null
        return WaterReminderInfo(
            rawHex = Hry.hex(payload.copyOfRange(0, 6)),
            lunchBreakRaw = payload[0].toInt() and 0xFF,
            switchRaw = payload[1].toInt() and 0xFF,
            intervalMinutes = (payload[2].toInt() and 0xFF) * 15,
            startHour = payload[3].toInt() and 0xFF,
            endHour = payload[4].toInt() and 0xFF,
            repeatMask = payload[5].toInt() and 0x7F,
        )
    }

    fun sedentaryReminder(payload: ByteArray): SedentaryReminderInfo? {
        if (payload.size < 8) return null
        return SedentaryReminderInfo(
            rawHex = Hry.hex(payload.copyOfRange(0, 8)),
            lunchBreakRaw = payload[0].toInt() and 0xFF,
            switchRaw = payload[1].toInt() and 0xFF,
            threshold = u16be(payload, 2),
            intervalMinutes = (payload[4].toInt() and 0xFF) * 15 + 30,
            startHour = payload[5].toInt() and 0xFF,
            endHour = payload[6].toInt() and 0xFF,
            repeatMask = payload[7].toInt() and 0x7F,
        )
    }

    fun customFace(payload: ByteArray, codeBytes: Int = 8): CustomFaceInfo? {
        if (codeBytes != 2 && codeBytes != 8) return null
        if (payload.size < codeBytes + 9) return null
        return CustomFaceInfo(
            rawHex = Hry.hex(payload.copyOfRange(0, codeBytes + 9)),
            faceCode = payload.copyOfRange(0, codeBytes).toHex(),
            x = u16be(payload, codeBytes),
            y = u16be(payload, codeBytes + 2),
            color = u16be(payload, codeBytes + 4),
            aboveTimeRaw = payload[codeBytes + 6].toInt() and 0xFF,
            belowTimeRaw = payload[codeBytes + 7].toInt() and 0xFF,
            backgroundUpdateRaw = payload[codeBytes + 8].toInt() and 0xFF,
        )
    }

    fun otaIdentity(payload: ByteArray): OtaIdentityInfo? {
        if (payload.size < 5) return null
        val info = deviceInfo(payload.copyOfRange(4, payload.size))
        return OtaIdentityInfo(
            rawHex = Hry.hex(payload),
            opaquePrefixHex = Hry.hex(payload.copyOfRange(0, 4)),
            firmware = info?.firmware,
            project = info?.project,
        )
    }

    fun productIdentity(payload: ByteArray): ProductIdentityInfo {
        val printable = payload.isNotEmpty() && payload.all {
            val v = it.toInt() and 0xFF
            v >= 32 && v != 127
        }
        val text = if (printable) String(payload, Charsets.UTF_8).trim().ifBlank { null } else null
        return ProductIdentityInfo(rawHex = Hry.hex(payload), text = text)
    }

    fun event(frame: HryFrame): WatchEvent {
        return when (frame.command) {
            Hry.CMD_CONTROL -> when (frame.key) {
                0x01 -> WatchEvent.FindPhone
                0x02 -> WatchEvent.CameraCapture
                0x03 -> WatchEvent.CameraOpen
                0x04 -> WatchEvent.CameraClose
                0x0A, 0x0B -> WatchEvent.MediaPlayPause
                0x0C -> WatchEvent.MediaPrevious
                0x0D -> WatchEvent.MediaNext
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            Hry.CMD_ACTIVITY -> when (frame.key) {
                0x02 -> activity(frame.payload)?.let { WatchEvent.ActivityDayData(it) }
                    ?: WatchEvent.ActivityBlock(Hry.hex(frame.payload))
                0x04 -> WatchEvent.HeartRateRaw(Hry.hex(frame.payload))
                0x05 -> WatchEvent.BloodPressureRaw(Hry.hex(frame.payload))
                0x0C -> dailyActivity(frame.payload)?.let { WatchEvent.DailyActivityData(it) }
                    ?: WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
                0x0E -> WatchEvent.Spo2Raw(Hry.hex(frame.payload))
                0x09 -> sleepSummary(frame.payload)?.let { WatchEvent.SleepSummaryData(it) }
                    ?: WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
                0x08 -> WatchEvent.RawFrame(frame.command, frame.key, "")
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            Hry.CMD_SETTINGS -> when (frame.key) {
                Hry.KEY_HEART_RATE -> WatchEvent.HeartRateRaw(Hry.hex(frame.payload))
                else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
            }
            else -> WatchEvent.RawFrame(frame.command, frame.key, Hry.hex(frame.payload))
        }
    }

    private fun ByteArray.toHex(): String =
        joinToString("") { String.format(Locale.US, "%02X", it.toInt() and 0xFF) }

    private fun ByteArray.toUnsignedLong(): Long {
        var value = 0L
        for (byte in this) value = (value shl 8) or (byte.toLong() and 0xFF)
        return value
    }

    private fun u16be(bytes: ByteArray, offset: Int): Int =
        ((bytes[offset].toInt() and 0xFF) shl 8) or (bytes[offset + 1].toInt() and 0xFF)

    private fun u32be(bytes: ByteArray, offset: Int): Long {
        var value = 0L
        for (i in 0 until 4) value = (value shl 8) or (bytes[offset + i].toLong() and 0xFF)
        return value
    }
}
