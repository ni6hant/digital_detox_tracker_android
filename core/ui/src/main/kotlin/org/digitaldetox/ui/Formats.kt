package org.digitaldetox.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Shared display formats for Tracker UI and notifications text. */
object Formats {
    private val dateTime = DateTimeFormatter.ofPattern("d MMM yyyy, HH:mm", Locale.getDefault())
    private val dateOnly = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())
    private val timeOnly = DateTimeFormatter.ofPattern("HH:mm", Locale.US)

    fun dateTime(instant: Instant, zone: ZoneId): String = dateTime.format(instant.atZone(zone))
    fun date(instant: Instant, zone: ZoneId): String = dateOnly.format(instant.atZone(zone))
    fun time(instant: Instant, zone: ZoneId): String = timeOnly.format(instant.atZone(zone))
    fun time(hour: Int, minute: Int): String = String.format(Locale.US, "%02d:%02d", hour, minute)
}
