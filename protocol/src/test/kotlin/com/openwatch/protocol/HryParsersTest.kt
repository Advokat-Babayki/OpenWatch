package com.openwatch.protocol

import com.openwatch.core.Feature
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

class HryParsersTest {
    // 27-byte block observed by the Jieli-watch-research project (AA capability block).
    private val block: ByteArray = Hry.parseHex(
        "AACEE182D982F000000000000000" +
            "F0664008DF9000000040000000",
    )

    @Test
    fun `parses observed capability block`() {
        val features = HryParsers.features(block)
        assertNotNull(features)
        assertTrue(Feature.PUSH_CALL in features)
        assertTrue(Feature.SOS in features)
        assertTrue(Feature.DEVICE_INFO in features)
        assertTrue(Feature.DRINK_WATER in features)
        assertTrue(Feature.SEDENTARY in features)
        assertTrue(Feature.WEATHER_7DAY in features)
        assertTrue(Feature.USER_NAME in features)
        assertTrue(Feature.OTA in features)
        assertTrue(Feature.WATCHFACE_SET in features)
        assertTrue(Feature.WATCHFACE_CUSTOM in features)
        assertTrue(Feature.RAISE_WAKE in features)
        assertTrue(Feature.POWER_SAVE_UI in features)
        assertTrue(Feature.BMP_565 in features)
        assertTrue(Feature.CODE_8BYTES in features)

        assertTrue(Feature.BLOOD_OXYGEN !in features)
        assertTrue(Feature.HEART_RATE_UI !in features)
        assertTrue(Feature.SLEEP_UI !in features)
        assertTrue(Feature.BLOOD_PRESSURE_UI !in features)
        assertTrue(Feature.TEMPERATURE !in features)
        assertTrue(Feature.GLUCOSE_UI !in features)
        assertTrue(Feature.POWER_SAVE_SWITCH !in features)
    }

    @Test
    fun `parses captured 22-byte capability block`() {
        val real = Hry.parseHex("AACFE0819FB7BC0000000000000030664108CF100000")
        val features = HryParsers.features(real)
        assertNotNull(features)
        assertEquals(22, features.byteCount)
        assertTrue(Feature.WATCHFACE_SET in features)
        assertTrue(Feature.WATCHFACE_CUSTOM in features)
        assertTrue(Feature.WATCHFACE_PUSH in features)
        assertTrue(Feature.BLOOD_OXYGEN in features)
        assertTrue(Feature.PUSH_CALL in features)
        assertTrue(Feature.SOS in features)
        assertTrue(Feature.RAISE_WAKE in features)
        assertTrue(Feature.DEVICE_INFO in features)
        assertTrue(Feature.DRINK_WATER in features)
        assertTrue(Feature.WEATHER_7DAY in features)
        assertTrue(Feature.USER_NAME in features)
        assertTrue(Feature.OTA in features)
        assertTrue(Feature.BMP_565 in features)
        assertTrue(Feature.CODE_8BYTES in features)
        assertTrue(Feature.MAC_XOR55 in features)
    }

    @Test
    fun `trims repeated header from 26-byte capability read`() {
        val payload = Hry.parseHex("AACFE0819FB7BC0000000000000030664108CF100000AACFE081")
        val features = HryParsers.features(payload)
        assertNotNull(features)
        assertEquals(22, features.byteCount)
        assertEquals("AA CF E0 81", features.trailingHex)
        assertTrue(Feature.SCREEN_ON_TIME !in features)
        // HryFine treats the four bytes beyond the 22-byte block as zero, enabling
        // the inverted sleep/sedentary/power-save flags shown in its UI.
        assertTrue(Feature.SLEEP_UI in features)
        assertTrue(Feature.POWER_SAVE_UI in features)
        assertTrue(Feature.WATCHFACE_SET in features)
    }

    @Test
    fun `short capability block is rejected`() {
        assertEquals(null, HryParsers.features(ByteArray(26)))
    }

    @Test
    fun `parses device info version and project`() {
        val version = "V1.5".toByteArray()
        val project = "E06B_T27_LC[Smartwatch]_RStyle2_240x240_HryFine".toByteArray()
        val payload = byteArrayOf(version.size.toByte()) + version + byteArrayOf(project.size.toByte()) + project
        val info = HryParsers.deviceInfo(payload)
        assertNotNull(info)
        assertEquals("V1.5", info.firmware)
        assertEquals("E06B_T27_LC[Smartwatch]_RStyle2_240x240_HryFine", info.project)
    }

    @Test
    fun `parses captured V1_3 project with length prefix`() {
        val payload = Hry.parseHex(
            "0456312E3338453339425F58382D5A4A425F57425B57617463682031302050726F204D61785D5F" +
                "535374796C65315F323430783239365F48727946696E65",
        )
        val info = HryParsers.deviceInfo(payload)
        assertNotNull(info)
        assertEquals("V1.3", info.firmware)
        assertEquals("E39B_X8-ZJB_WB[Watch 10 Pro Max]_SStyle1_240x296_HryFine", info.project)
    }

    @Test
    fun `parses watch face block with limits`() {
        val payload = ByteArray(57)
        payload[0] = 5
        val active = Hry.parseHex("0018000000000007")
        active.copyInto(payload, 1)
        for (i in 0 until 5) {
            Hry.parseHex("000000000000000$i").copyInto(payload, 9 + i * 8)
        }
        Hry.parseHex("00015000").copyInto(payload, 49)
        Hry.parseHex("0000D000").copyInto(payload, 53)

        val faces = HryParsers.watchFaces(payload)
        assertNotNull(faces)
        assertEquals(5, faces.count)
        assertEquals("0018000000000007", faces.activeCode)
        assertEquals(5, faces.codes.size)
        assertEquals(86016L, faces.backgroundLimitBytes)
        assertEquals(53248L, faces.faceLimitBytes)
    }

    @Test
    fun `parses settings TLV`() {
        val payload = Hry.parseHex(
            "0102030405" +
                "0200001F40" +
                "0602020B01" +
                "0B00" +
                "0E00",
        )
        val settings = HryParsers.settings(payload)
        assertNotNull(settings)
        assertEquals(8000, settings.stepGoal)
        assertEquals(11, settings.languageCode)
        assertEquals(true, settings.hour24)
        assertEquals(false, settings.wearOnLeft)
        assertEquals(true, settings.androidFlag)
        assertEquals(true, settings.vibration)
        assertEquals(0, settings.temperatureUnit)
    }

    @Test
    fun `parses five byte alarms`() {
        val time = HryTime.encode(java.time.LocalDateTime.of(2026, 12, 14, 7, 30))
        val payload = time + byteArrayOf(0x7F)
        val list = HryParsers.alarms(payload)
        assertEquals(1, list.alarms.size)
        val alarm = list.alarms[0]
        assertEquals(2026, alarm.year)
        assertEquals(12, alarm.month)
        assertEquals(14, alarm.day)
        assertEquals(7, alarm.hour)
        assertEquals(30, alarm.minute)
        assertEquals(0x7F, alarm.repeatMask)
    }

    @Test
    fun `parses 194 byte hourly activity`() {
        val payload = ByteArray(194)
        // 2026-12-14: b0 = ((26<<1)|(12>>3)) = 53, b1 = ((12&7)<<5)|14 = 206
        payload[0] = 0x35
        payload[1] = 0x8E.toByte()
        payload[2] = 0
        payload[3] = 100
        payload[4] = 0
        payload[5] = 200.toByte()
        payload[6] = 0
        payload[7] = 0
        payload[8] = 1
        payload[9] = 0x2C
        payload[10] = 0
        payload[11] = 2
        payload[12] = 0
        payload[13] = 3
        payload[14] = 0
        payload[15] = 0
        payload[16] = 0
        payload[17] = 4
        val day = HryParsers.activity(payload)
        assertNotNull(day)
        assertEquals(2026, day.year)
        assertEquals(12, day.month)
        assertEquals(14, day.day)
        assertEquals(24, day.hours.size)
        assertEquals(100, day.hours[0].steps)
        assertEquals(200, day.hours[0].distanceRaw)
        assertEquals(300L, day.hours[0].caloriesRaw)
        assertEquals(2, day.hours[1].steps)
    }

    @Test
    fun `parses notification nibbles`() {
        val payload = ByteArray(20)
        payload[0] = 0x33
        payload[12] = 0x30
        val result = HryParsers.notificationSettings(payload)
        assertEquals(24, result.channels.size)
        assertTrue(result.channels[0].show)
        assertTrue(result.channels[0].enabled)
        assertTrue(result.channels[1].show)
        assertEquals(true, result.maxShow)
        assertEquals(true, result.maxEnabled)
    }

    @Test
    fun `builds all-channels notification filter write`() {
        val frame = HryCommands.enableAllNotifications()
        assertEquals(Hry.CMD_SETTINGS, frame.command)
        assertEquals(Hry.KEY_NOTIFICATION_FILTER, frame.key)
        assertEquals(20, frame.payload.size)
        assertTrue(frame.payload.take(12).all { it == 0x33.toByte() })
        assertEquals(0x30.toByte(), frame.payload[12])
        val parsed = HryParsers.notificationSettings(frame.payload)
        assertTrue(parsed.channels.all { it.show && it.enabled })
        assertEquals(true, parsed.maxShow)
        assertEquals(true, parsed.maxEnabled)
    }

    @Test
    fun `parses custom face and ota identity`() {
        val face = ByteArray(17)
        Hry.parseHex("0018000000000007").copyInto(face, 0)
        face[8] = 0; face[9] = 30
        face[10] = 0; face[11] = 40
        face[12] = 0xFF.toByte(); face[13] = 0xFF.toByte()
        face[14] = 4; face[15] = 1; face[16] = 2
        val parsedFace = HryParsers.customFace(face)
        assertNotNull(parsedFace)
        assertEquals("0018000000000007", parsedFace.faceCode)
        assertEquals(30, parsedFace.x)
        assertEquals(40, parsedFace.y)
        assertEquals(0xFFFF, parsedFace.color)

        val identity = Hry.parseHex(
            "69D6029A" +
                "0456312E3338453339425F58382D5A4A425F57425B57617463682031302050726F204D61785D5F" +
                "535374796C65315F323430783239365F48727946696E65",
        )
        val ota = HryParsers.otaIdentity(identity)
        assertNotNull(ota)
        assertEquals("69 D6 02 9A", ota.opaquePrefixHex)
        assertEquals("V1.3", ota.firmware)
        assertEquals("E39B_X8-ZJB_WB[Watch 10 Pro Max]_SStyle1_240x296_HryFine", ota.project)
    }

    @Test
    fun `parses two byte face codes`() {
        val payload = ByteArray(1 + 2 + 2 + 2 + 8)
        payload[0] = 2
        payload[1] = 0; payload[2] = 1
        payload[3] = 0; payload[4] = 2
        payload[5] = 0; payload[6] = 3
        payload[7] = 0; payload[8] = 1; payload[9] = 0x50.toByte(); payload[10] = 0
        payload[11] = 0; payload[12] = 0; payload[13] = 0xD0.toByte(); payload[14] = 0
        val faces = HryParsers.watchFaces(payload, codeBytes = 2)
        assertNotNull(faces)
        assertEquals(2, faces.count)
        assertEquals("0001", faces.activeCode)
        assertEquals(listOf("0002", "0003"), faces.codes)
        assertEquals(2, faces.codeBytes)
        assertEquals(86016L, faces.backgroundLimitBytes)
        assertEquals(53248L, faces.faceLimitBytes)
    }

    @Test
    fun `parses captured settings from the watch`() {
        val payload = Hry.parseHex(
            "01A45A08000200001388030000000F0108167F040101010101010101010101" +
                "0501052801E00601020B01070101E00528080000003C01E005280900052801E00B000C000E000000",
        )
        val settings = HryParsers.settings(payload)
        assertNotNull(settings)
        assertEquals(5000, settings.stepGoal)
        assertEquals(11, settings.languageCode)
        assertEquals(true, settings.hour24)
        assertEquals(true, settings.wearOnLeft)
        assertEquals(true, settings.androidFlag)
        assertEquals(true, settings.vibration)
        assertEquals(1320, settings.sleep?.startMinutes)
        assertEquals(480, settings.sleep?.endMinutes)
        assertEquals(480, settings.raiseWake?.startMinutes)
        assertEquals(1320, settings.raiseWake?.endMinutes)
        assertEquals(0, settings.autoHeart?.switchRaw)
        assertEquals(1320, settings.dnd?.startMinutes)
        assertEquals(15, settings.sedentary?.threshold)
        assertEquals(45, settings.sedentary?.intervalMinutes)
    }

    @Test
    fun `parses captured alarms from the watch`() {
        val payload = Hry.parseHex("6B1A60001F6B1A70001F6B1A67801F")
        val list = HryParsers.alarms(payload)
        assertEquals(3, list.alarms.size)
        assertEquals(6, list.alarms[0].hour)
        assertEquals(0, list.alarms[0].minute)
        assertEquals(7, list.alarms[1].hour)
        assertEquals(30, list.alarms[2].minute)
        assertEquals(0x1F, list.alarms[2].repeatMask)
    }

    @Test
    fun `parses captured 194 byte activity from the watch`() {
        val payload = Hry.parseHex(
            "358E000A00070000010D" + "00".repeat(184),
        )
        val day = HryParsers.activity(payload)
        assertNotNull(day)
        assertEquals(2026, day.year)
        assertEquals(12, day.month)
        assertEquals(14, day.day)
        assertEquals(10, day.hours[0].steps)
        assertEquals(7, day.hours[0].distanceRaw)
        assertEquals(269L, day.hours[0].caloriesRaw)
    }

    @Test
    fun `parses captured faces and custom face`() {
        val faces = Hry.parseHex(
            "0400000001000004FD00000101000004EF000000010000050200000001000004FD" +
                "00000001000004DD0001900000014000",
        )
        val parsed = HryParsers.watchFaces(faces, codeBytes = 8)
        assertNotNull(parsed)
        assertEquals(4, parsed.count)
        assertEquals("00000001000004FD", parsed.activeCode)
        assertEquals(4, parsed.codes.size)
        assertEquals(102400L, parsed.backgroundLimitBytes)
        assertEquals(81920L, parsed.faceLimitBytes)

        // 57-byte reply with count=4: the 5th slot holds the custom face code, limits are last.
        val padded = Hry.parseHex(
            "0400000001000004FD00000101000004EF000000010000050200000001000004FD" +
                "00000001000004DD00000001000000000001900000014000",
        )
        val paddedParsed = HryParsers.watchFaces(padded, codeBytes = 8)
        assertNotNull(paddedParsed)
        assertEquals(4, paddedParsed.count)
        assertEquals(4, paddedParsed.codes.size)
        assertEquals(102400L, paddedParsed.backgroundLimitBytes)
        assertEquals(81920L, paddedParsed.faceLimitBytes)

        val custom = Hry.parseHex("0000000100000000001E001EFFFF040102")
        val face = HryParsers.customFace(custom)
        assertNotNull(face)
        assertEquals("0000000100000000", face.faceCode)
        assertEquals(30, face.x)
        assertEquals(30, face.y)
        assertEquals(0xFFFF, face.color)
    }

    @Test
    fun `parses captured heart rate samples`() {
        val short = HryParsers.heartRate(
            Hry.parseHex("358E000100005C5200000047"),
        )
        assertNotNull(short)
        assertEquals(2026, short.year)
        assertEquals(1, short.samples.size)
        assertEquals(71, short.samples[0].bpm)

        val history = HryParsers.heartRate(
            Hry.parseHex("358E0003000007F300000047000009E80000004600005C5200000047"),
        )
        assertNotNull(history)
        assertEquals(3, history.samples.size)
        assertEquals(listOf(71, 70, 71), history.samples.map { it.bpm })
    }

    @Test
    fun `parses distance units and builds metric setter`() {
        val metric = HryParsers.settings(ByteArray(5) + byteArrayOf(12, 0))
        assertNotNull(metric)
        assertEquals(true, metric.metricUnits)
        val imperial = HryParsers.settings(ByteArray(5) + byteArrayOf(12, 1))
        assertNotNull(imperial)
        assertEquals(false, imperial.metricUnits)
        assertEquals(0.toByte(), HryCommands.setUnits(true).payload[0])
        assertEquals(1.toByte(), HryCommands.setUnits(false).payload[0])
        assertEquals(0x01, HryCommands.startActivitySync().key)
    }

    @Test
    fun `round trips alarm write payload`() {
        val frame = HryCommands.setAlarms(
            listOf(
                AlarmSpec(2026, 12, 14, 7, 30, id = 2, daysMask = 0x1F),
            ),
        )
        val parsed = HryParsers.alarms(frame.payload).alarms.single()
        assertEquals(2026, parsed.year)
        assertEquals(12, parsed.month)
        assertEquals(14, parsed.day)
        assertEquals(7, parsed.hour)
        assertEquals(30, parsed.minute)
        assertEquals(2, parsed.serialId)
        assertEquals(0x1F, parsed.repeatMask)
    }

    @Test
    fun `parses captured spo2 and blood pressure frames`() {
        val spo2 = HryParsers.spo2(Hry.parseHex("358F00010000005D0000005F"))
        assertNotNull(spo2)
        assertEquals(2026, spo2.year)
        assertEquals(12, spo2.month)
        assertEquals(15, spo2.day)
        assertEquals(95, spo2.percent)

        val bp = HryParsers.bloodPressure(Hry.parseHex("358F00010000007700007F49"))
        assertNotNull(bp)
        assertEquals(127, bp.systolic)
        assertEquals(73, bp.diastolic)

        val spo2Frame = HryCodec.decode(Hry.parseHex("DF00119105010E000C358F00010000005D0000005F"))
        assertNotNull(spo2Frame)
        assertTrue(HryParsers.event(spo2Frame) is com.openwatch.core.WatchEvent.Spo2Raw)
        val bpFrame = HryCodec.decode(Hry.parseHex("DF00110B050105000C358F00010000007700007F49"))
        assertNotNull(bpFrame)
        assertTrue(HryParsers.event(bpFrame) is com.openwatch.core.WatchEvent.BloodPressureRaw)
    }

    @Test
    fun `parses realtime daily activity total`() {
        val total = HryParsers.dailyActivity(Hry.parseHex("000000170000000F00000240"))
        assertNotNull(total)
        assertEquals(23, total.steps)
        assertEquals(15, total.distanceMeters)
        assertEquals(576L, total.calories)
        val frame = HryCodec.decode(Hry.parseHex("DF00117605010C000C000000170000000F00000240"))
        assertNotNull(frame)
        val event = HryParsers.event(frame)
        assertTrue(event is com.openwatch.core.WatchEvent.DailyActivityData)
        assertEquals(23, (event as com.openwatch.core.WatchEvent.DailyActivityData).total.steps)
    }

    @Test
    fun `maps watch initiated control frames to events`() {
        val findPhone = HryCodec.decode(Hry.parseHex("DF0006F50C0101000101"))
        assertNotNull(findPhone)
        assertEquals(com.openwatch.core.WatchEvent.FindPhone, HryParsers.event(findPhone))

        val next = HryCodec.decode(Hry.parseHex("DF0006010C010D000101"))
        assertNotNull(next)
        assertEquals(com.openwatch.core.WatchEvent.MediaNext, HryParsers.event(next))
    }

    @Test
    fun `parses sleep summary and full blood pressure history`() {
        val sleep = HryParsers.sleepSummary(
            Hry.parseHex("358F000000960046001E001E"),
        )
        assertNotNull(sleep)
        assertEquals(2026, sleep.year)
        assertEquals(12, sleep.month)
        assertEquals(15, sleep.day)
        assertEquals(150, sleep.lightMinutes)
        assertEquals(70, sleep.deepMinutes)
        assertEquals(30, sleep.awakeMinutes)

        val bp = HryParsers.bloodPressureHistory(
            Hry.parseHex(
                "358F00040000007700007F490000015100008149000001C90000604D00000CD400006B47",
            ),
        )
        assertNotNull(bp)
        assertEquals(4, bp.samples.size)
        assertEquals(127, bp.samples[0].systolic)
        assertEquals(73, bp.samples[0].diastolic)
        assertEquals(107, bp.samples.last().systolic)
        assertEquals(71, bp.samples.last().diastolic)
    }

    @Test
    fun `parses auto heart tag and builds new setting commands`() {
        val settings = HryParsers.settings(
            Hry.parseHex("0102030405" + "08" + "0101003C01E00528"),
        )
        assertNotNull(settings)
        assertEquals(1, settings.autoHeart?.switchRaw)
        assertEquals(1, settings.autoHeart?.heartSleepRaw)
        assertEquals(60, settings.autoHeart?.cycleMinutes)
        assertEquals(480, settings.autoHeart?.startMinutes)
        assertEquals(1320, settings.autoHeart?.endMinutes)

        val raise = HryCommands.setRaiseWake(true, 480, 1320)
        assertEquals(Hry.CMD_SETTINGS, raise.command)
        assertEquals(Hry.KEY_RAISE_WAKE, raise.key)
        assertEquals(listOf<Byte>(1, 1, 0xE0.toByte(), 5, 0x28.toByte()), raise.payload.toList())

        val heart = HryCommands.setAutoHeart(true, false, 90, 480, 1320)
        assertEquals(Hry.KEY_AUTO_HEART, heart.key)
        assertEquals(8, heart.payload.size)
        assertEquals(90, ((heart.payload[2].toInt() and 0xFF) shl 8) or (heart.payload[3].toInt() and 0xFF))
    }

    @Test
    fun `builds profile username weather7 and sos payloads`() {
        val profile = HryCommands.setProfile(sex = 1, age = 22, heightCm = 170, weightKg = 65)
        assertEquals(Hry.KEY_PROFILE, profile.key)
        assertEquals(listOf<Byte>(0x96.toByte(), 0x55, 0x08, 0x20), profile.payload.toList())

        val name = HryCommands.setUserName("Иван")
        assertEquals(Hry.KEY_USER_NAME, name.key)
        assertEquals(name.payload[0].toInt(), name.payload.size - 1)

        val days = listOf(
            com.openwatch.core.DailyWeather(2026, 12, 15, 3, -6, 1),
            com.openwatch.core.DailyWeather(2026, 12, 16, 5, -2, 4),
        )
        val weather7 = HryCommands.weather7(days)
        assertEquals(Hry.KEY_WEATHER_7, weather7.key)
        assertEquals(15, weather7.payload.size)
        assertEquals(2, weather7.payload[0].toInt())
        assertEquals(2026 - 2000, ((weather7.payload[1].toInt() and 0xFF) shl 8) or (weather7.payload[2].toInt() and 0xFF))

        val sos = HryCommands.setSos("Мама", "+79990000000")
        assertEquals(Hry.KEY_SOS, sos.key)
        assertEquals("Мама", String(sos.payload, 1, sos.payload[0].toInt()))
    }

    @Test
    fun `builds HryFine contact file with md5 header`() {
        val file = HryOta.buildContactsFile(listOf("Мама" to "+79990000000", "Bob" to "123"))
        assertEquals(16, file.copyOfRange(0, 16).size)
        assertContentEquals(
            java.security.MessageDigest.getInstance("MD5").digest(file.copyOfRange(16, file.size)),
            file.copyOfRange(0, 16),
        )
        val body = file.copyOfRange(16, file.size)
        assertEquals(2, body[0].toInt())
        assertEquals("Мама".toByteArray().size, body[4].toInt())
        assertEquals(12, body[5].toInt())
        assertEquals("Мама+79990000000Bob123", String(body, 10, body.size - 10))

        val clear = HryOta.buildContactsFile(emptyList())
        assertEquals(17, clear.size)
        assertEquals(0, clear[16].toInt())
    }

    @Test
    fun `builds OTA commands assembles responses and computes crc`() {
        val start = HryOta.startFile(HryOta.MAIN_CONTACT, 1, 20, 100)
        assertEquals(0xD5.toByte(), start[0])
        assertEquals(15, start.size)
        assertEquals(20, start[9].toInt())
        assertEquals(100, start[13].toInt() and 0xFF)
        assertEquals(HryOta.crc8(byteArrayOf(1, 2, 3)), HryOta.crc8(byteArrayOf(1, 2, 3)))
        val data = HryOta.dataFrame(byteArrayOf(1, 2, 3))
        assertEquals(listOf<Byte>(0xD6.toByte(), 1, 2, 3), data.toList())

        val response = HryOta.command(4, 1, 0x81, byteArrayOf(0, 20, 0x01, 0x2C, 4, 20))
        val parsed = OtaResponseAssembler().feed(response).single()
        assertTrue(parsed is OtaResponse.Start)
        val params = (parsed as OtaResponse.Start).parameters
        assertEquals(20, params.deviceMtu)
        assertEquals(300, params.sendIntervalMs)
        assertEquals(4, params.groupPackets)
        assertEquals(100_000, params.timeoutMs)

        val groupOk = HryOta.command(4, 1, 0x82, byteArrayOf(0, 0, 0))
        assertTrue((OtaResponseAssembler().feed(groupOk).single() as OtaResponse.Group).ok)
    }

    @Test
    fun `ota group crc resets per group while file crc is cumulative`() {
        assertEquals(0xA2, HryOta.crc8("123456789".toByteArray()))
        val chunks = listOf(byteArrayOf(1, 2, 3), byteArrayOf(4, 5, 6), byteArrayOf(7, 8, 9))
        val (group1, file1) = HryOta.groupCrcs(0, chunks.subList(0, 2))
        assertEquals(HryOta.crc8(byteArrayOf(1, 2, 3, 4, 5, 6)), group1)
        assertEquals(group1, file1)
        val (group2, file2) = HryOta.groupCrcs(file1, chunks.subList(2, 3))
        assertEquals(HryOta.crc8(byteArrayOf(7, 8, 9)), group2)
        assertTrue(group2 != HryOta.crc8Update(file1, byteArrayOf(7, 8, 9)))
        assertEquals(HryOta.crc8(byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8, 9)), file2)
    }

}
