package com.openwatch.protocol

import java.time.LocalDate
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NpCodecTest {
    private fun hx(s: String) = Np.hex(Np.parseBytes(s))
    private fun Np.parseBytes(s: String): ByteArray =
        s.replace(" ", "").chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun `time sync is 13 bytes big-endian`() {
        val bytes = NpCommands.timeSync(1800000000L, 14400, is24h = true, language = 11)
        assertEquals("01 6B 49 D2 00 00 00 38 40 01 0B 00 01", Np.hex(bytes))
        assertEquals(13, bytes.size)
        // живой кадр: 01 6b2d909c 00003840 01 07 00 01 → ack 81 00
        assertContentEquals(byteArrayOf(0x01, 0x6B, 0x2D, 0x90.toByte(), 0x9C.toByte(), 0, 0, 0x38, 0x40, 1, 7, 0, 1),
            NpCommands.timeSync(1798148252L, 14400, true, 7))
        assertTrue(NpParsers.parseTimeAck(Np.parseBytes("81 00")))
    }

    @Test
    fun `simple requests match decompiled builders`() {
        assertContentEquals(byteArrayOf(0x14), NpCommands.battery())
        assertContentEquals(byteArrayOf(0x03, 0x00), NpCommands.functions())
        assertContentEquals(byteArrayOf(0x62, 0x04), NpCommands.readSettings(0x04))
        assertContentEquals(byteArrayOf(0x51, 0x01), NpCommands.findWatch(true))
        assertContentEquals(byteArrayOf(0x52, 0x00), NpCommands.camera(false))
        assertContentEquals(byteArrayOf(0x60, 0x02, 0x01), NpCommands.startMeasure(Np.MEASURE_SPO2))
        assertContentEquals(byteArrayOf(0x60, 0x00, 0x00), NpCommands.stopMeasure(Np.MEASURE_HR))
        assertContentEquals(byteArrayOf(0x11, 0x01, 0x00, 0x00), NpCommands.units(1))
        assertContentEquals(byteArrayOf(0x17, 0x00, 0x00, 0x00), NpCommands.today())
        assertContentEquals(byteArrayOf(0x67), NpCommands.dialInfo())
        assertContentEquals(byteArrayOf(0x6A, 0x01), NpCommands.measureTemp(true))
        assertContentEquals(byteArrayOf(0x6E, 0x00, 0x1E), NpCommands.tempPeriodic(false))
        assertContentEquals(byteArrayOf(0x70, 0x01), NpCommands.disconnectReminder(true))
        assertContentEquals(byteArrayOf(0x55, 0x02, 0, 0), NpCommands.callAction(true))
        assertContentEquals(byteArrayOf(0xD3.toByte(), 0x01), NpCommands.findPhoneAck(1))
    }

    @Test
    fun `history day requests use two-digit year`() {
        val day = LocalDate.of(2026, 12, 25)
        assertContentEquals(byteArrayOf(0x13, 0x1A, 0x0C, 0x19), NpCommands.stepsDay(day))
        assertContentEquals(byteArrayOf(0x15, 0x1A, 0x0C, 0x19), NpCommands.sleepDay(day))
        assertContentEquals(byteArrayOf(0x16, 0x1A, 0x0C, 0x19), NpCommands.healthDay(day))
        assertContentEquals(byteArrayOf(0x1A, 0x1A, 0x0C, 0x19), NpCommands.tempDay(day))
    }

    @Test
    fun `profile packs weight age height sex and goal`() {
        val bytes = NpCommands.profile(weightKg = 70, age = 17, heightCm = 175, male = true, goalSteps = 6000)
        assertEquals("02 01 02 BC 11 AF 4C 01 00 00 17 70", Np.hex(bytes))
        assertEquals(12, bytes.size)
    }

    @Test
    fun `alarms pack four slots`() {
        val bytes = NpCommands.alarms(
            listOf(NpAlarm(true, 6, 30, 0x1F), NpAlarm(false, 7, 0, 0x7F)),
        )
        assertEquals(19, bytes.size)
        assertEquals("02 03 01 06 1E 1F 00 07 00 7F 00 00 00 00 00 00 00 00 00", Np.hex(bytes))
        assertContentEquals(byteArrayOf(0x02, 0x06, 0, 0, 0, 0), NpCommands.alarms(emptyList(), Np.SETTING_ALARMS_2).copyOf(6))
    }

    @Test
    fun `alarm parser reads live empty alarms packet`() {
        val list = assertNotNull(NpParsers.parseAlarms(Np.parseBytes("E2 03 00 00 00 FF 00 00 00 FF 00 00 00 FF 00 00 00 00 00 00 00")))
        assertEquals(4, list.size)
        assertTrue(list.all { !it.enabled })
        assertEquals(0xFF, list[0].repeatMask)
        assertEquals(0xFF, list[2].repeatMask)
    }

    @Test
    fun `alarm name frame`() {
        val b = NpCommands.alarmName(1, "Подъём")
        assertEquals(0x74, b[0].toInt())
        assertEquals(1, b[1].toInt())
        assertContentEquals("Подъём".toByteArray(), b.copyOfRange(2, b.size))
    }

    @Test
    fun `notification splits into 17-byte chunks and ends with FF even when empty`() {
        val parts = NpCommands.notification("ABC", 14)
        assertEquals(2, parts.size)
        assertContentEquals(byteArrayOf(0x73, 0x00, 0x0E, 0x41, 0x42, 0x43), parts[0].copyOf(6))
        assertEquals(20, parts[0].size)
        assertEquals(0x73, parts[1][0].toInt())
        assertEquals(0xFF, parts[1][1].toInt() and 0xFF)

        val empty = NpCommands.notification("", 1)
        assertEquals(2, empty.size)
        assertEquals(0x73, empty[0][0].toInt())
        assertEquals(0x01, empty[0][2].toInt())
    }

    @Test
    fun `long notification is cut at ten chunks`() {
        val parts = NpCommands.notification("x".repeat(500), 1)
        assertEquals(11, parts.size)
        assertEquals(0xFF, parts.last()[1].toInt() and 0xFF)
    }

    @Test
    fun `contact packets split name and phone`() {
        val parts = NpCommands.contactPackets(5, "Мама", "+79123456789")
        assertEquals(2, parts.size)
        assertEquals(0x66, parts[0][0].toInt())
        assertEquals(0, parts[0][1].toInt()); assertEquals(5, parts[0][2].toInt())
        assertEquals(0, parts[0][3].toInt())
        assertContentEquals("Мама".toByteArray(), parts[0].copyOfRange(5, 5 + "Мама".toByteArray().size))
        assertEquals(1, parts[1][3].toInt())
        assertContentEquals("+79123456789".toByteArray(), parts[1].copyOfRange(5, 17))
        assertEquals(20, parts[1].size)

        val longName = "ОченьДлинноеИмяКонтакта1234567890"
        val many = NpCommands.contactPackets(1, longName, "1")
        assertEquals(4, many.size)
        assertEquals(listOf(0, 2, 3, 1), many.map { it[3].toInt() })
    }

    @Test
    fun `contact ack has index and status at byte 3`() {
        assertEquals(1, NpParsers.parseContactAck(Np.parseBytes("66 00 00 01")))
        assertEquals(0, NpParsers.parseContactAck(Np.parseBytes("66 00 01 00")))
        assertNull(NpParsers.parseContactAck(Np.parseBytes("66 01")))
        assertNull(NpParsers.parseContactAck(Np.parseBytes("73 00 01 01")))
    }

    @Test
    fun `notification settings round-trip`() {
        val cfg = NpNotificationSettings(whatsapp = true, call = true, sms = false, other = true, lightScreen = true, hrDurationMin = 45)
        val bytes = NpCommands.notificationSettings(cfg)
        assertEquals(20, bytes.size)
        assertEquals("02 02 00 00 01 00 00 00 00 00 00 01 00 00 00 00 01 01 00 2D", Np.hex(bytes))
        assertEquals(cfg, NpParsers.parseNotificationSettings(bytes.copyOf().also { it[0] = 0xE2.toByte() }))
    }

    @Test
    fun `remind settings round-trip and live packet`() {
        val cfg = NpRemindSettings(sedentaryEnabled = true, waterEnabled = true, waterIntervalMin = 60)
        assertEquals(cfg, NpParsers.parseRemind(NpCommands.remindSettings(cfg).copyOf().also { it[0] = 0xE2.toByte() }))

        val live = assertNotNull(NpParsers.parseRemind(Np.parseBytes(
            "E2 04 00 1E 09 00 16 00 00 00 00 17 3B 00 1E 09 00 15 00")))
        assertFalse(live.sedentaryEnabled)
        assertEquals(30, live.sedentaryIntervalMin)
        assertEquals(9, live.sedentaryStartHour)
        assertEquals(22, live.sedentaryEndHour)
        assertFalse(live.dndEnabled)
        assertEquals(0, live.dndStartHour)
        assertEquals(23, live.dndEndHour)
        assertEquals(59, live.dndEndMinute)
        assertFalse(live.waterEnabled)
        assertEquals(30, live.waterIntervalMin)
        assertEquals(9, live.waterStartHour)
        assertEquals(21, live.waterEndHour)
    }

    @Test
    fun `dial current and dial info`() {
        assertEquals(Pair(9, 10), NpParsers.parseDialCurrent(Np.parseBytes("E2 05 09 0A")))
        assertContentEquals(byteArrayOf(0x02, 0x05, 3, 0, 1), NpCommands.dialSelect(3, 0, 1))

        val info = assertNotNull(NpParsers.parseDialInfo(Np.parseBytes("E7 00 F0 00 F0 01 01 00 00 00")))
        assertEquals(240, info.width)
        assertEquals(240, info.height)
        assertTrue(info.numberDial)
        assertTrue(info.pointDial)
        assertEquals(0, info.imageType)
        assertFalse(info.hadCustomBg)
        assertEquals(0, info.currentCustomType)
    }

    @Test
    fun `weather frame matches 18-byte layout`() {
        val out = NpCommands.weather(
            listOf(
                NpWeatherDay(1, -3, -5, 1),
                NpWeatherDay(2, 0, -2, 3),
                NpWeatherDay(3, 0, 0, 4),
            ),
        )
        assertEquals(18, out.size)
        assertEquals("05 01 01 03 01 05 00 01 02 01 02 00 03 03 01 00 00 04", Np.hex(out))
    }

    @Test
    fun `weather codes map WMO to V Band`() {
        assertEquals(1, NpWeatherCodes.code(0))
        assertEquals(2, NpWeatherCodes.code(2))
        assertEquals(0, NpWeatherCodes.code(3))
        assertEquals(8, NpWeatherCodes.code(55))
        assertEquals(7, NpWeatherCodes.code(63))
        assertEquals(6, NpWeatherCodes.code(65))
        assertEquals(4, NpWeatherCodes.code(95))
        assertEquals(12, NpWeatherCodes.code(45))
    }

    @Test
    fun `uvi and pressure frame`() {
        assertEquals("04 23 03 F5 00", Np.hex(NpCommands.uviPressure(3.5, 1013)))
    }

    @Test
    fun `battery response parses percent`() {
        assertEquals(57, NpParsers.parseBattery(byteArrayOf(0x94.toByte(), 0x39)))
        assertEquals(85, NpParsers.parseBattery(Np.parseBytes("94 55")))
        assertNull(NpParsers.parseBattery(byteArrayOf(0x93.toByte(), 0x39)))
    }

    @Test
    fun `functions response parses live U77Plus packet`() {
        val f = assertNotNull(NpFunctions.parse(Np.parseBytes("83 55 37 37 54 4E 45 57 00 01 01 07 01 01 03 01 03 07 00 00")))
        assertEquals("U77TNEW", f.deviceName)
        assertEquals(1, f.firmPlatform)
        assertEquals(1, f.firmModel)
        assertTrue(f.hasHeartRate); assertTrue(f.hasBloodPressure); assertTrue(f.hasSpo2)
        assertTrue(f.hasOta); assertTrue(f.hasWeather)
        assertEquals(3, f.clockCount)
        assertTrue(f.hasRemind)
        assertTrue(f.hasStep); assertTrue(f.hasSleep)
        assertTrue(f.hasSyncContacts); assertTrue(f.hasBleAudio); assertTrue(f.hasCustomDial)
        assertFalse(f.hasTemp); assertFalse(f.hasEcg); assertFalse(f.hasBloodSugar)
        assertFalse(f.hasNfc); assertFalse(f.hasTelegram); assertFalse(f.hasWoman)
        assertNull(NpFunctions.parse(Np.parseBytes("94 55")))
    }

    @Test
    fun `firmware live packet parses date and version`() {
        val live = assertNotNull(NpParsers.parseFirmware(Np.parseBytes("9F 53 65 70 20 32 35 2C 32 30 32 30 03 06")))
        assertEquals("Sep 25,2020", live.release)
        assertEquals("3.6", live.version)
    }

    @Test
    fun `step chunk parses 17-byte block and end marker`() {
        val b = Np.parseBytes("93 1A 0C 19 0F 000004D2 0064 000005DC 000A")
        val chunk = assertNotNull(NpParsers.parseStepChunk(b))
        assertEquals(15, chunk.hour)
        assertEquals(1234, chunk.steps)
        assertEquals(100, chunk.calories)
        assertEquals(1500L, chunk.distanceMeters)
        assertEquals(10, chunk.activeMinutes)
        val last = b.copyOf()
        last[4] = 0xFF.toByte()
        assertNull(NpParsers.parseStepChunk(last))
    }

    @Test
    fun `today totals event parses live-shaped packet`() {
        val b = Np.parseBytes("B3 01 000001F4 002A 00000258 0000000F")
        val t = assertNotNull(NpParsers.parseToday(b))
        assertEquals(500, t.steps)
        assertEquals(42, t.calories)
        assertEquals(600L, t.distanceMeters)
        assertEquals(15L, t.activeMinutes)
        // живой пустой
        val zero = assertNotNull(NpParsers.parseToday(Np.parseBytes("B3 01 00000000 0000 00000000 00000000")))
        assertEquals(0, zero.steps)
    }

    @Test
    fun `sleep day parses two 6-byte records`() {
        val b = Np.parseBytes("95 00 01 6B2D79C0 1E 02 6B2D7A00 14 01")
        val d = assertNotNull(NpParsers.parseSleep(b))
        assertFalse(d.endOfDay)
        assertEquals(2, d.records.size)
        assertEquals(0x6B2D79C0L, d.records[0].timestamp)
        assertEquals(30, d.records[0].durationMin)
        assertEquals(2, d.records[0].type)
        assertEquals(20, d.records[1].durationMin)
        assertEquals(1, d.records[1].type)
        val end = assertNotNull(NpParsers.parseSleep(Np.parseBytes("95 FF FF 00000000 00 00 00000000 00 00")))
        assertTrue(end.endOfDay)
        assertTrue(end.records.isEmpty())
        val shortEnd = assertNotNull(NpParsers.parseSleep(Np.parseBytes("95 FF FF")))
        assertTrue(shortEnd.endOfDay)
    }

    @Test
    fun `health day parses two 8-byte records`() {
        val b = Np.parseBytes("96 00 01 6B2D79C0 48 78 50 62 6B2D7A00 4A 76 4E 61")
        val d = assertNotNull(NpParsers.parseHealth(b))
        assertFalse(d.endOfDay)
        assertEquals(2, d.records.size)
        assertEquals(72, d.records[0].heartRate)
        assertEquals(120, d.records[0].bpHigh)
        assertEquals(80, d.records[0].bpLow)
        assertEquals(98, d.records[0].spo2)
        assertEquals(74, d.records[1].heartRate)
        val shortEnd = assertNotNull(NpParsers.parseHealth(Np.parseBytes("96 FF FF")))
        assertTrue(shortEnd.endOfDay)
    }

    @Test
    fun `temp history parses 6-byte records and end marker`() {
        val d = assertNotNull(NpParsers.parseTemp(Np.parseBytes("9A 6B2D79C0 0168 6B2D7A00 0163")))
        assertFalse(d.endOfDay)
        assertEquals(2, d.records.size)
        assertEquals(36.0, d.records[0].temperatureC)
        assertEquals(35.5, d.records[1].temperatureC)
        assertTrue(assertNotNull(NpParsers.parseTemp(Np.parseBytes("9A FF FF"))).endOfDay)
    }

    @Test
    fun `measurement responses parse`() {
        val st = assertNotNull(NpParsers.parseMeasureStatus(Np.parseBytes("E0 01 01")))
        assertEquals(1, st.state); assertEquals(1, st.type)
        val stStop = assertNotNull(NpParsers.parseMeasureStatus(Np.parseBytes("E0 00 01")))
        assertEquals(0, stStop.state); assertEquals(1, stStop.type)
        val data = assertNotNull(NpParsers.parseMeasureData(Np.parseBytes("97 48 78 50 62")))
        assertEquals(72, data.heartRate); assertEquals(120, data.bpHigh); assertEquals(80, data.bpLow); assertEquals(98, data.spo2)
        val avg = assertNotNull(NpParsers.parseMeasureAvg(Np.parseBytes("E1 48 78 50 62 46 50 44")))
        assertEquals(70, avg.avgHeartRate); assertEquals(80, avg.maxHeartRate); assertEquals(68, avg.minHeartRate)
        assertEquals(36.6, NpParsers.parseTempValue(Np.parseBytes("EB 016E")))
        assertTrue(NpParsers.parseTempStatus(Np.parseBytes("EA 01")))
    }

    @Test
    fun `settings write ack parses`() {
        assertEquals(Pair(1, 0), NpParsers.parseSettingsWrite(Np.parseBytes("82 01 00")))
        assertTrue(NpParsers.parseWeatherAck(Np.parseBytes("85 00")))
        assertNull(NpParsers.parseSettingsWrite(Np.parseBytes("83 01 00")))
        assertEquals(Np.SETTING_DIAL, NpParsers.settingsSub(Np.parseBytes("E2 05 09 0A")))
    }
}
