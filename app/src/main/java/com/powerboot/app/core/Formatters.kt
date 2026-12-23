package com.powerboot.app.core

import java.util.Locale
import kotlin.math.max
import kotlin.math.roundToLong

object Formatters {
    private val byteUnits = arrayOf("KB", "MB", "GB", "TB", "PB")

    /** Human-readable binary size, e.g. 4.70 GB or 512 B. */
    fun bytes(value: Long): String {
        if (value < 0) return "—"
        if (value < 1024) return "$value B"
        var amount = value.toDouble()
        var unit = -1
        while (amount >= 1024.0 && unit < byteUnits.lastIndex) {
            amount /= 1024.0
            unit++
        }
        val pattern = when {
            amount >= 100.0 -> "%.0f %s"
            amount >= 10.0 -> "%.1f %s"
            else -> "%.2f %s"
        }
        return String.format(Locale.US, pattern, amount, byteUnits[unit])
    }

    fun speed(bytesPerSecond: Long): String {
        if (bytesPerSecond <= 0L) return "—"
        return "${bytes(bytesPerSecond)}/s"
    }

    fun duration(millis: Long): String {
        val totalSeconds = max(0L, millis / 1000L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return when {
            hours > 0L -> String.format(Locale.US, "%dh %02dm", hours, minutes)
            minutes > 0L -> String.format(Locale.US, "%dm %02ds", minutes, seconds)
            else -> "${seconds}s"
        }
    }

    fun eta(seconds: Long?): String {
        if (seconds == null) return "Calculating…"
        if (seconds < 0L) return "—"
        if (seconds == 0L) return "Almost done"
        if (seconds < 60L) return "${seconds}s left"
        return "${duration(seconds * 1000L)} left"
    }

    fun percent(fraction: Float): String {
        val pct = (fraction.coerceIn(0f, 1f) * 100f).roundToLong()
        return "$pct%"
    }

    /** Uppercase, fixed-width hex such as 1A2B. */
    fun hex(value: Long, width: Int): String =
        String.format(Locale.US, "%0${width}X", value)

    fun sha256Short(hash: String, groups: Int = 4, groupSize: Int = 8): String {
        if (hash.length < groups * groupSize) return hash
        return hash.chunked(groupSize).take(groups).joinToString(" ")
    }
}

