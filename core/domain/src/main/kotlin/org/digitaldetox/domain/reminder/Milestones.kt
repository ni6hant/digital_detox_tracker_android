package org.digitaldetox.domain.reminder

import org.digitaldetox.domain.model.Milestone
import java.time.Instant
import java.time.ZoneId

data class MilestoneOccurrence(val key: String, val at: Instant, val label: String)

object MilestoneCalculator {
    /**
     * Occurrence times for one milestone selection anchored on the streak start.
     * Y1 means 1 year and then every year (FR-023).
     */
    fun occurrences(milestone: Milestone, streakStart: Instant, zone: ZoneId): List<MilestoneOccurrence> {
        val startZ = streakStart.atZone(zone)
        if (milestone == Milestone.Y1) {
            return (1..Milestone.YEARLY_LIMIT).map { year ->
                MilestoneOccurrence(
                    key = "y$year",
                    at = startZ.plusYears(year.toLong()).toInstant(),
                    label = if (year == 1) "1 year" else "$year years",
                )
            }
        }
        val at = when (milestone) {
            Milestone.H1 -> startZ.plusHours(1)
            Milestone.H6 -> startZ.plusHours(6)
            Milestone.H12 -> startZ.plusHours(12)
            Milestone.D1 -> startZ.plusDays(1)
            Milestone.D3 -> startZ.plusDays(3)
            Milestone.D7 -> startZ.plusDays(7)
            Milestone.D14 -> startZ.plusDays(14)
            Milestone.D30 -> startZ.plusDays(30)
            Milestone.D60 -> startZ.plusDays(60)
            Milestone.D90 -> startZ.plusDays(90)
            Milestone.M6 -> startZ.plusMonths(6)
            Milestone.M9 -> startZ.plusMonths(9)
            Milestone.Y1 -> error("handled above")
        }.toInstant()
        return listOf(MilestoneOccurrence(milestone.key, at, milestone.label))
    }

    fun nextAfter(milestones: Set<Milestone>, streakStart: Instant, zone: ZoneId, after: Instant): Instant? =
        milestones.flatMap { occurrences(it, streakStart, zone) }
            .map { it.at }
            .filter { it.isAfter(after) }
            .minOrNull()
}
