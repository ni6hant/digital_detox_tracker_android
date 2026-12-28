package org.digitaldetox.domain.reminder

import org.digitaldetox.domain.model.Schedule
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZonedDateTime

/** One strategy per schedule type (ARCHITECTURE §3). Every-N anchors on streak start; wall-clock types use local time. */
object ScheduleStrategy {

    fun nextAfter(schedule: Schedule, anchor: Instant, zone: ZoneId, after: Instant): Instant? = when (schedule) {
        is Schedule.None -> null
        is Schedule.EveryHours -> nextEveryHours(schedule.hours, anchor, after)
        is Schedule.EveryDays -> nextEveryDays(schedule.days, anchor, zone, after)
        is Schedule.DailyAt -> nextDailyAt(schedule.time, zone, after)
        is Schedule.Weekly -> nextWeekly(schedule.days, schedule.time, zone, after)
        is Schedule.Monthly -> nextMonthly(schedule.day, schedule.time, zone, after)
    }

    /** All occurrences in (fromExclusive, toInclusive]. */
    fun occurrencesBetween(
        schedule: Schedule,
        anchor: Instant,
        zone: ZoneId,
        fromExclusive: Instant,
        toInclusive: Instant,
    ): List<Instant> {
        if (schedule is Schedule.None || !toInclusive.isAfter(fromExclusive)) return emptyList()
        val result = mutableListOf<Instant>()
        var cursor = fromExclusive
        var guard = 0
        while (guard++ < MAX_OCCURRENCES) {
            val next = nextAfter(schedule, anchor, zone, cursor) ?: break
            if (next.isAfter(toInclusive)) break
            result += next
            cursor = next
        }
        return result
    }

    private const val MAX_OCCURRENCES = 5000

    private fun nextEveryHours(hours: Int, anchor: Instant, after: Instant): Instant {
        val step = Duration.ofHours(hours.toLong())
        if (!after.isAfter(anchor)) return anchor.plus(step)
        val stepMillis = step.toMillis()
        val elapsed = Duration.between(anchor, after).toMillis()
        var k = elapsed / stepMillis + 1
        var next = anchor.plus(step.multipliedBy(k))
        while (!next.isAfter(after)) {
            k++
            next = anchor.plus(step.multipliedBy(k))
        }
        return next
    }

    private fun nextEveryDays(days: Int, anchor: Instant, zone: ZoneId, after: Instant): Instant {
        val anchorZ = anchor.atZone(zone)
        val afterZ = after.atZone(zone)
        val dayDiff = java.time.temporal.ChronoUnit.DAYS.between(anchorZ.toLocalDate(), afterZ.toLocalDate())
        var k = (dayDiff / days).coerceAtLeast(0)
        var candidate = anchorZ.plusDays(k.toLong() * days)
        while (!candidate.toInstant().isAfter(after)) {
            k++
            candidate = anchorZ.plusDays(k.toLong() * days)
        }
        return candidate.toInstant()
    }

    private fun nextDailyAt(time: LocalTime, zone: ZoneId, after: Instant): Instant {
        val afterZ = after.atZone(zone)
        var date = afterZ.toLocalDate()
        var candidate = date.atTime(time).atZone(zone)
        if (!candidate.toInstant().isAfter(after)) {
            date = date.plusDays(1)
            candidate = date.atTime(time).atZone(zone)
        }
        return candidate.toInstant()
    }

    private fun nextWeekly(days: Set<DayOfWeek>, time: LocalTime, zone: ZoneId, after: Instant): Instant {
        val afterZ = after.atZone(zone)
        var date = afterZ.toLocalDate()
        for (i in 0..14) {
            if (date.dayOfWeek in days) {
                val candidate = date.atTime(time).atZone(zone)
                if (candidate.toInstant().isAfter(after)) return candidate.toInstant()
            }
            date = date.plusDays(1)
        }
        error("Weekly schedule with non-empty days must find an occurrence within 14 days")
    }

    private fun nextMonthly(day: Int, time: LocalTime, zone: ZoneId, after: Instant): Instant {
        val afterZ = after.atZone(zone)
        var month: YearMonth = YearMonth.from(afterZ)
        for (i in 0..48) {
            val clamped = day.coerceAtMost(month.lengthOfMonth())
            val candidate: ZonedDateTime = month.atDay(clamped).atTime(time).atZone(zone)
            if (candidate.toInstant().isAfter(after)) return candidate.toInstant()
            month = month.plusMonths(1)
        }
        error("Monthly schedule must find an occurrence within 49 months")
    }

    /** Leaderboard of the next local date start; used for deferred events. */
    fun startOfNextDay(instant: Instant, zone: ZoneId): Instant {
        val date: LocalDate = instant.atZone(zone).toLocalDate().plusDays(1)
        return date.atStartOfDay(zone).toInstant()
    }
}
