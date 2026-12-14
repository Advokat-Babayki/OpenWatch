package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class NotificationTypeMapperTest {
    @Test
    fun `maps known apps to supported ids`() {
        assertEquals(NotificationApp.TELEGRAM, NotificationTypeMapper.map("org.telegram.messenger"))
        assertEquals(NotificationApp.VK, NotificationTypeMapper.map("com.vkontakte.android"))
        assertEquals(NotificationApp.WHATSAPP, NotificationTypeMapper.map("com.whatsapp"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.map("com.android.messaging"))
        assertTrue(NotificationTypeMapper.isSupported(NotificationApp.TELEGRAM))
        assertTrue(NotificationTypeMapper.isSupported(NotificationApp.VK))
        assertTrue(NotificationTypeMapper.isSupported(NotificationApp.OTHER))
    }

    @Test
    fun `only confirmed display types are used for delivery`() {
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.map("com.google.android.gm"))
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.supportedType("com.google.android.gm"))
        assertTrue(NotificationTypeMapper.needsLabel("com.google.android.gm"))
        assertTrue(NotificationTypeMapper.isSupported(NotificationApp.OTHER))
        assertFalse(NotificationTypeMapper.isSupported(NotificationApp.OUTLOOK))
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.supportedType("com.microsoft.outlook"))
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.supportedType("com.whatsapp"))
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.supportedType("com.android.messaging"))
        assertTrue(NotificationTypeMapper.needsLabel("com.whatsapp"))
    }

    @Test
    fun `Telegram and VK keep their confirmed native types`() {
        assertEquals(NotificationApp.TELEGRAM, NotificationTypeMapper.supportedType("org.telegram.messenger"))
        assertEquals(NotificationApp.VK, NotificationTypeMapper.supportedType("com.vkontakte.android"))
        assertFalse(NotificationTypeMapper.needsLabel("org.telegram.messenger"))
        assertFalse(NotificationTypeMapper.needsLabel("com.vkontakte.android"))
    }
}
