package com.openwatch.core

object PrivacyMask {
    private val MAC = Regex("(?i)(?:[0-9a-f]{2}:){5}[0-9a-f]{2}")

    fun macIn(text: String): String = MAC.replace(text) { maskMac(it.value) }

    fun maskMac(address: String): String {
        val parts = address.split(":")
        if (parts.size < 6) return "unknown"
        return "${parts[0]}:${parts[1]}:****:****:${parts[4]}:${parts[5]}"
    }

    fun serial(value: String?): String {
        if (value.isNullOrBlank()) return "unknown"
        if (value.length <= 4) return "****"
        return "****${value.takeLast(4)}"
    }

    fun notificationHex(hex: String): String =
        if (hex.contains("02 01 12")) "[notification text redacted]" else macIn(hex)
}
