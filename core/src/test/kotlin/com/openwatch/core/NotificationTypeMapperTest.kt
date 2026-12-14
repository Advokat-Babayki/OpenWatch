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
    }

    @Test
    fun `unknown and out of range types fall back to SMS`() {
        assertEquals(NotificationApp.OTHER, NotificationTypeMapper.map("com.google.android.gm"))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.google.android.gm"))
        assertTrue(NotificationTypeMapper.needsLabel("com.google.android.gm"))
        assertFalse(NotificationTypeMapper.isSupported(NotificationApp.OTHER))
        assertFalse(NotificationTypeMapper.isSupported(NotificationApp.OUTLOOK))
        assertEquals(NotificationApp.SMS, NotificationTypeMapper.supportedType("com.microsoft.outlook"))
    }
}
