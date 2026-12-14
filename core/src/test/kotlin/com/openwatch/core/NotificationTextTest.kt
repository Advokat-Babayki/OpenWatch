package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals

class NotificationTextTest {
    @Test
    fun `prefers a messaging sender and text`() {
        assertEquals(
            "Alice: hello",
            NotificationText.body("hello", "Alice", "big", "short", "line"),
        )
    }

    @Test
    fun `prefers big text over short text`() {
        assertEquals(
            "Long body",
            NotificationText.body("", "", "Long body", "short", "line"),
        )
    }

    @Test
    fun `falls back to inbox lines`() {
        assertEquals(
            "line one\nline two",
            NotificationText.body("", "", "", "", "line one\nline two"),
        )
    }

    @Test
    fun `joins title and body without duplication`() {
        assertEquals("Title: body", NotificationText.titleAndBody("Title", "body"))
        assertEquals("body", NotificationText.titleAndBody("", "body"))
        assertEquals("Title", NotificationText.titleAndBody("Title", ""))
    }
}
