package com.openwatch.protocol

import com.openwatch.core.Feature
import kotlin.test.Test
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
    fun `maps watch initiated control frames to events`() {
        val findPhone = HryCodec.decode(Hry.parseHex("DF0006F50C0101000101"))
        assertNotNull(findPhone)
        assertEquals(com.openwatch.core.WatchEvent.FindPhone, HryParsers.event(findPhone))

        val next = HryCodec.decode(Hry.parseHex("DF0006010C010D000101"))
        assertNotNull(next)
        assertEquals(com.openwatch.core.WatchEvent.MediaNext, HryParsers.event(next))
    }
}
