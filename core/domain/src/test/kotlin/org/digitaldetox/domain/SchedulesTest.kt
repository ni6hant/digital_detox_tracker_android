package org.digitaldetox.domain

import org.digitaldetox.domain.model.Milestone
import org.digitaldetox.domain.model.Schedule
import org.digitaldetox.domain.reminder.MilestoneCalculator
import org.digitaldetox.domain.reminder.ScheduleStrategy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** FR-022, FR-023 schedule strategies. */
class SchedulesTest {

    private val utc = ZoneId.of("UTC")
    private val anchor = Instant.parse("2026-01-01T00:00:00Z")

    @Test
    fun `none has no next occurrence`() {
        assertNull(ScheduleStrategy.nextAfter(Schedule.None, anchor, utc, anchor))
    }

    @Test
    fun `every N hours anchors on streak start`() {
        val s = Schedule.EveryHours(6)
        assertEquals(Instant.parse("2026-01-01T06:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, anchor))
        assertEquals(Instant.parse("2026-01-01T12:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-01T06:00:00Z")))
        assertEquals(Instant.parse("2026-01-01T12:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-01T11:59:59Z")))
    }

    @Test
    fun `every N days uses wall clock across DST`() {
        val zone = ZoneId.of("America/New_York")
        val start = Instant.parse("2026-03-06T17:00:00Z") // 12:00 local
        val next = ScheduleStrategy.nextAfter(Schedule.EveryDays(2), start, zone, start)
        // 2 days later at 12:00 local (EDT, UTC-4) = 16:00Z
        assertEquals(Instant.parse("2026-03-08T16:00:00Z"), next)
    }

    @Test
    fun `daily at time`() {
        val s = Schedule.DailyAt(LocalTime.of(9, 30))
        assertEquals(Instant.parse("2026-01-01T09:30:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-01T08:00:00Z")))
        assertEquals(Instant.parse("2026-01-02T09:30:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-01T09:30:00Z")))
    }

    @Test
    fun `weekly on chosen weekdays`() {
        // 2026-01-01 is a Thursday.
        val s = Schedule.Weekly(setOf(DayOfWeek.MONDAY, DayOfWeek.FRIDAY), LocalTime.of(18, 0))
        assertEquals(Instant.parse("2026-01-02T18:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-01T10:00:00Z")))
        assertEquals(Instant.parse("2026-01-05T18:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-01-02T18:00:00Z")))
    }

    @Test
    fun `monthly on day 31 uses last day of shorter month`() {
        val s = Schedule.Monthly(31, LocalTime.of(10, 0))
        val jan31 = Instant.parse("2026-01-31T10:00:00Z")
        assertEquals(Instant.parse("2026-02-28T10:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, jan31))
        assertEquals(Instant.parse("2026-03-31T10:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-02-28T10:00:00Z")))
        assertEquals(Instant.parse("2026-04-30T10:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2026-03-31T10:00:00Z")))
    }

    @Test
    fun `monthly on day 29 30 31 handles leap year`() {
        val s = Schedule.Monthly(30, LocalTime.of(0, 0))
        assertEquals(Instant.parse("2028-02-29T00:00:00Z"), ScheduleStrategy.nextAfter(s, anchor, utc, Instant.parse("2028-01-30T00:00:00Z")))
    }

    @Test
    fun `DST gap shifts daily time forward sensibly`() {
        val zone = ZoneId.of("America/New_York")
        // 2026-03-08 02:30 does not exist in New York.
        val s = Schedule.DailyAt(LocalTime.of(2, 30))
        val next = ScheduleStrategy.nextAfter(s, anchor, zone, Instant.parse("2026-03-08T05:00:00Z"))
        assertEquals(Instant.parse("2026-03-08T07:30:00Z"), next)
        assertEquals(java.time.LocalTime.of(3, 30), next!!.atZone(zone).toLocalTime())
    }

    @Test
    fun `occurrences between is bounded and inclusive`() {
        val s = Schedule.EveryHours(1)
        val list = ScheduleStrategy.occurrencesBetween(s, anchor, utc, Instant.parse("2026-01-01T02:00:00Z"), Instant.parse("2026-01-01T05:00:00Z"))
        assertEquals(
            listOf(
                Instant.parse("2026-01-01T03:00:00Z"),
                Instant.parse("2026-01-01T04:00:00Z"),
                Instant.parse("2026-01-01T05:00:00Z"),
            ),
            list,
        )
    }

    @Test
    fun `schedule validation ranges`() {
        assertEquals(null, Schedule.validate(Schedule.EveryHours(72)))
        assertEquals(null, Schedule.validate(Schedule.EveryDays(365)))
        assert(Schedule.validate(Schedule.EveryHours(0)) != null)
        assert(Schedule.validate(Schedule.EveryHours(73)) != null)
        assert(Schedule.validate(Schedule.EveryDays(0)) != null)
        assert(Schedule.validate(Schedule.Monthly(32, LocalTime.NOON)) != null)
        assert(Schedule.validate(Schedule.Weekly(emptySet(), LocalTime.NOON)) != null)
    }

    @Test
    fun `milestones fire at the right times and yearly keeps going`() {
        val occ = MilestoneCalculator.occurrences(Milestone.Y1, anchor, utc)
        assertEquals(Instant.parse("2027-01-01T00:00:00Z"), occ[0].at)
        assertEquals("1 year", occ[0].label)
        assertEquals(Instant.parse("2028-01-01T00:00:00Z"), occ[1].at)
        assertEquals("2 years", occ[1].label)
        assertEquals(Instant.parse("2026-01-01T01:00:00Z"), MilestoneCalculator.occurrences(Milestone.H1, anchor, utc).single().at)
        assertEquals(Instant.parse("2026-07-01T00:00:00Z"), MilestoneCalculator.occurrences(Milestone.M6, anchor, utc).single().at)
        assertEquals(Milestone.all.size, 13)
    }

    @Test
    fun `next milestone after now`() {
        val next = MilestoneCalculator.nextAfter(setOf(Milestone.H1, Milestone.D1), anchor, utc, Instant.parse("2026-01-01T02:00:00Z"))
        assertEquals(Instant.parse("2026-01-02T00:00:00Z"), next)
    }
}
