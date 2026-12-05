package com.example.ui.util

import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val indonesianLocale = Locale.forLanguageTag("id-ID")

fun formatDistanceKm(meters: Double): String {
    return String.format(Locale.US, "%.2f", (meters / 1000.0).coerceAtLeast(0.0))
}

fun formatDuration(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0L)
    val hours = safe / 3600L
    val mins = (safe % 3600L) / 60L
    val secs = safe % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}

fun formatPace(secPerKm: Long): String {
    if (secPerKm <= 0L) return "--:--"
    val mins = secPerKm / 60L
    val secs = secPerKm % 60L
    return String.format(Locale.US, "%02d:%02d", mins, secs)
}

fun formatInteger(value: Long): String {
    return NumberFormat.getIntegerInstance(indonesianLocale).format(value)
}

fun formatTimestampDate(epochMillis: Long): String {
    val date = Date(epochMillis)
    val fmt = SimpleDateFormat("dd MMM yyyy • HH:mm", indonesianLocale)
    return fmt.format(date)
}

fun formatDateKeyShort(dateKey: String): String {
    return try {
        val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(dateKey)
        if (parsed != null) {
            SimpleDateFormat("EEE", indonesianLocale).format(parsed)
        } else {
            dateKey.takeLast(2)
        }
    } catch (_: Exception) {
        dateKey.takeLast(2)
    }
}

fun defaultRunTitleForHour(hourOfDay: Int): String = when (hourOfDay) {
    in 4..10 -> "Lari Pagi"
    in 11..14 -> "Jogging Siang"
    in 15..18 -> "Lari Sore"
    else -> "Lari Malam"
}
