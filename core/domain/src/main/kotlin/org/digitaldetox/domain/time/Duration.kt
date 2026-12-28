package org.digitaldetox.domain.time

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Elapsed time broken into calendar units (SRS §4). */
data class DurationParts(
    val years: Int = 0,
    val months: Int = 0,
    val days: Int = 0,
    val hours: Int = 0,
    val minutes: Int = 0,
) {
    val isEmpty: Boolean get() = years == 0 && months == 0 && days == 0 && hours == 0 && minutes == 0
}

object DurationCalculator {
    /**
     * SRS §4: calendar months, then calendar days, then real hours and minutes (floor).
     * Never returns a negative value; a clock that moved backwards yields "Just started".
     */
    fun between(start: Instant, now: Instant, zone: ZoneId): DurationParts {
        if (!now.isAfter(start)) return DurationParts()
        val startZ = start.atZone(zone)
        val nowZ = now.atZone(zone)

        var totalMonths = ((nowZ.year - startZ.year).toLong() * 12 + (nowZ.monthValue - startZ.monthValue)).toInt()
        if (totalMonths < 0) totalMonths = 0
        while (totalMonths > 0 && startZ.plusMonths(totalMonths.toLong()).isAfter(nowZ)) totalMonths--
        while (!startZ.plusMonths((totalMonths + 1).toLong()).isAfter(nowZ)) totalMonths++
        val years = totalMonths / 12
        val months = totalMonths % 12

        val afterMonths = startZ.plusMonths(totalMonths.toLong())
        var days = ChronoUnit.DAYS.between(afterMonths.toLocalDate(), nowZ.toLocalDate()).toInt().coerceAtLeast(0)
        while (days > 0 && afterMonths.plusDays(days.toLong()).isAfter(nowZ)) days--
        while (!afterMonths.plusDays((days + 1).toLong()).isAfter(nowZ)) days++

        val afterDays = afterMonths.plusDays(days.toLong())
        val remaining = Duration.between(afterDays.toInstant(), now)
        val millis = remaining.toMillis().coerceAtLeast(0)
        val hours = (millis / 3_600_000L).toInt()
        val minutes = ((millis % 3_600_000L) / 60_000L).toInt()
        return DurationParts(years, months, days, hours, minutes)
    }

    /** Human-readable English text, omitting zero units, with correct plurals (SRS §4.6). */
    fun format(parts: DurationParts): String {
        if (parts.isEmpty) return "Just started"
        val units = buildList {
            if (parts.years > 0) add(plural(parts.years, "year"))
            if (parts.months > 0) add(plural(parts.months, "month"))
            if (parts.days > 0) add(plural(parts.days, "day"))
            if (parts.hours > 0) add(plural(parts.hours, "hour"))
            if (parts.minutes > 0) add(plural(parts.minutes, "minute"))
        }
        return units.joinToString(", ")
    }

    /**
     * Widget text (FR-053): omits minutes. Under one hour it reads "Less than an hour".
     * A zero-length value also reads "Just started" so a fresh start is not misleading.
     */
    fun formatWidget(parts: DurationParts): String {
        if (parts.isEmpty) return "Less than an hour"
        val units = buildList {
            if (parts.years > 0) add(plural(parts.years, "year"))
            if (parts.months > 0) add(plural(parts.months, "month"))
            if (parts.days > 0) add(plural(parts.days, "day"))
            if (parts.hours > 0) add(plural(parts.hours, "hour"))
        }
        return if (units.isEmpty()) "Less than an hour" else units.joinToString(", ")
    }

    private fun plural(value: Int, unit: String): String = if (value == 1) "1 $unit" else "$value ${unit}s"
}
