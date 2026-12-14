package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationTypeMapperTest {
    @Test
    fun `maps known apps to the 1-based HryFine ids`() {
        assertEquals(1, NotificationApp.SMS.id)
        assertEquals(8, NotificationApp.WHATSAPP.id)
        assertEquals(13, NotificationApp.OTHER.id)
        assertEquals(21, NotificationApp.TELEGRAM.id)
        assertEquals(22, NotificationApp.VK.id)
        assertEquals(23, NotificationApp.OUTLOOK.id)
        assertEquals(27, NotificationApp.MAX.id)
        assertEquals(NotificationApp.TELEGRAM, NotificationTypeMapper.map("org.telegram.messenger"))
        assertEquals(NotificationApp.VK, NotificationTypeMapper.map("com.vkontakte.android"))
        assertEquals(NotificationApp.WHATSAPP, NotificationTypeMapper.map("com.whatsapp"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.map("com.android.messaging"))
    }

    @Test
    fun `only field-visible icons keep their native type`() {
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.google.android.gm"))
        assertTrue(NotificationTypeMapper.needsLabel("com.google.android.gm"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.microsoft.outlook"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.facebook.katana"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.instagram.android"))
        assertEquals(NotificationApp.WHATSAPP, NotificationTypeMapper.supportedType("com.whatsapp"))
        assertFalse(NotificationTypeMapper.needsLabel("com.whatsapp"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.android.messaging"))
        assertFalse(NotificationTypeMapper.needsLabel("com.android.messaging"))
    }

    @Test
    fun `Telegram and VK keep their confirmed native types`() {
        assertEquals(NotificationApp.TELEGRAM, NotificationTypeMapper.supportedType("org.telegram.messenger"))
        assertEquals(NotificationApp.VK, NotificationTypeMapper.supportedType("com.vkontakte.android"))
        assertFalse(NotificationTypeMapper.needsLabel("org.telegram.messenger"))
        assertFalse(NotificationTypeMapper.needsLabel("com.vkontakte.android"))
    }
}
