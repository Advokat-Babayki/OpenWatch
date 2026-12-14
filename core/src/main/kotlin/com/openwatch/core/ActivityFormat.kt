package com.openwatch.core

import java.util.Locale

/** Raw 05/02 distance is metres; show kilometres with two decimals. */
fun formatKilometers(meters: Int): String =
    String.format(Locale.US, "%.2f", meters / 1000.0)

/** Raw 05/02 calories are small calories; show kilocalories with one decimal. */
fun formatKilocalories(calories: Long): String =
    String.format(Locale.US, "%.1f", calories / 1000.0)
