package com.openwatch.core

/**
 * Bounded exponential backoff for reconnects. No infinite retry loops.
 */
data class ReconnectPolicy(
    val maxAttempts: Int = 5,
    val baseDelayMs: Long = 1_000L,
    val maxDelayMs: Long = 30_000L,
) {
    init {
        require(maxAttempts >= 0) { "maxAttempts must be >= 0" }
        require(baseDelayMs > 0) { "baseDelayMs must be > 0" }
        require(maxDelayMs >= baseDelayMs) { "maxDelayMs must be >= baseDelayMs" }
    }

    fun canRetry(attemptsAlreadyMade: Int): Boolean = attemptsAlreadyMade < maxAttempts

    fun delayFor(attempt: Int): Long {
        if (attempt <= 1) return baseDelayMs
        val shift = (attempt - 1).coerceAtMost(20)
        val raw = baseDelayMs shl shift
        return if (raw <= 0 || raw > maxDelayMs) maxDelayMs else raw
    }
}
