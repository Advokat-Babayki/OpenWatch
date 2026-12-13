package com.openwatch.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReconnectPolicyTest {
    private val policy = ReconnectPolicy()

    @Test
    fun `delays grow exponentially and cap`() {
        assertEquals(1_000L, policy.delayFor(1))
        assertEquals(2_000L, policy.delayFor(2))
        assertEquals(4_000L, policy.delayFor(3))
        assertEquals(8_000L, policy.delayFor(4))
        assertEquals(16_000L, policy.delayFor(5))
        assertEquals(30_000L, policy.delayFor(6))
        assertEquals(30_000L, policy.delayFor(100))
    }

    @Test
    fun `attempt limit is enforced`() {
        assertTrue(policy.canRetry(0))
        assertTrue(policy.canRetry(4))
        assertFalse(policy.canRetry(5))
        assertFalse(policy.canRetry(6))
    }

    @Test
    fun `zero attempts is allowed`() {
        val disabled = ReconnectPolicy(maxAttempts = 0)
        assertFalse(disabled.canRetry(0))
    }
}
