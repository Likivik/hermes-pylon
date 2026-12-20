package com.m57.hermescontrol.ui.common

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Locale-aware integer grouping (thousands separators), the multiplatform
 * replacement for `NumberFormat.getIntegerInstance(Locale.getDefault())`.
 *
 * Android/JVM use `NumberFormat`; wasmJs uses `Intl.NumberFormat`, so each
 * target keeps the user's real separators instead of a hard-coded comma.
 */
expect fun formatIntegerGrouped(value: Long): String

/**
 * One decimal place with a `.` separator — the commonCode equivalent of
 * `String.format(Locale.US, "%.1f", value)`.
 *
 * Kept locale-independent on purpose: the original pinned `Locale.US`, and
 * this is used inside compact chip labels (`12.3k`) where a locale decimal
 * comma would read as two numbers.
 */
fun formatOneDecimal(value: Double): String {
    val tenths = (value * 10).roundToInt()
    val whole = tenths / 10
    val frac = abs(tenths % 10)
    return "$whole.$frac"
}

/**
 * A whole-number percentage, `85%`.
 *
 * The percent sign is built here, in Kotlin, and never written into a string resource. The
 * resources used to hold `%1$d%%`: Android's `String.format` collapses `%%` to `%`, Compose
 * Multiplatform's formatter does not, so the same key printed `85%` on Android and `85%%` on
 * web. A resource now takes the finished label (`%1$s`) and there is nothing left to escape.
 */
fun formatPercent(value: Int): String = "$value%"

/** Two decimal places with a `.` separator — the multiplatform `"%.2f".format(v)`. */
fun formatTwoDecimals(value: Double): String {
    val hundredths = (value * 100).roundToInt()
    val whole = hundredths / 100
    val frac = abs(hundredths % 100)
    return "$whole.${frac.toString().padStart(2, '0')}"
}

/**
 * Elapsed time for a turn summary: `42s`, then `1m 05s`.
 *
 * The caller omits the duration when start/end are missing or equal; zero seconds is still a valid
 * explicit value for the formatter.
 */
fun formatDuration(durationMs: Long): String {
    val totalSeconds = (durationMs.coerceAtLeast(0L) / 1000L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return if (minutes > 0L) {
        "${minutes}m ${seconds.toString().padStart(2, '0')}s"
    } else {
        "${seconds}s"
    }
}

/** One decimal, but a whole number keeps none: `272K`, not `272.0K`. */
private fun compact(
    value: Long,
    unit: Double,
    suffix: String,
): String = formatOneDecimal(value / unit).removeSuffix(".0") + suffix

/**
 * A token count for humans: `1.2K`, `2B`.
 *
 * Two copies existed and they disagreed — an analytics one with T/B/M/K and a chip one capped at M,
 * so 2 billion read `2000M` in the chip. One function, one answer; `compact = false` returns the
 * exact number for places that need it. A whole value drops the decimal: `272K` reads as a round
 * number, `272.0K` as claimed precision.
 */
fun formatTokenCount(
    value: Long,
    compact: Boolean = true,
): String {
    if (!compact) return value.toString()
    return when {
        value >= 1_000_000_000_000L -> compact(value, 1_000_000_000_000.0, "T")
        value >= 1_000_000_000L -> compact(value, 1_000_000_000.0, "B")
        value >= 1_000_000L -> compact(value, 1_000_000.0, "M")
        value >= 1_000L -> compact(value, 1_000.0, "K")
        else -> value.toString()
    }
}
