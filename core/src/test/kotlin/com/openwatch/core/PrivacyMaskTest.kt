package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals

class PrivacyMaskTest {
    @Test
    fun `masks a full MAC inside a log line`() {
        assertEquals(
            "AA:BB:****:****:EE:FF",
            PrivacyMask.macIn("AA:BB:CC:DD:EE:FF"),
        )
        assertEquals(
            "connect AA:BB:****:****:EE:FF done",
            PrivacyMask.macIn("connect AA:BB:CC:DD:EE:FF done"),
        )
    }

    @Test
    fun `masks serial and notification text`() {
        assertEquals("****0004", PrivacyMask.serial("10000004"))
        assertEquals("****", PrivacyMask.serial("abcd"))
        assertEquals("unknown", PrivacyMask.serial(null))
        assertEquals(
            "[notification text redacted]",
            PrivacyMask.notificationHex("DF 00 12 00 02 01 12 00 0D 00 00 00 68 69"),
        )
        assertEquals("DF 00 05 F4 05 01 0A 00 00", PrivacyMask.notificationHex("DF 00 05 F4 05 01 0A 00 00"))
    }
}
