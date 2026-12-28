package org.digitaldetox.domain.model

import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalTime

/** Domain model: a category groups trackers (SRS §1). */
data class Category(
    val id: String,
    val name: String,
    val sortOrder: Int,
    val builtin: Boolean,
    val hidden: Boolean = false,
)

/** Domain model: one thing the user abstains from. */
data class Tracker(
    val id: String,
    val categoryId: String,
    val name: String,
    val sortOrder: Int,
    val builtin: Boolean,
    val hidden: Boolean = false,
    val countsAsVideo: Boolean = false,
)

/** A period from a start instant to a reset or stop (SRS §1). At most one active streak per tracker. */
data class Streak(
    val id: String,
    val trackerId: String,
    val startUtc: Instant,
    val endUtc: Instant? = null,
    val startZone: String = "UTC",
    val endReason: String? = null,
) {
    val isActive: Boolean get() = endUtc == null

    companion object {
        const val END_REASON_RESET = "reset"
        const val END_REASON_STOPPED = "stopped"
    }
}

enum class ScopeType { GLOBAL, CATEGORY, TRACKER }

enum class RuleMode { INHERIT, CUSTOM, OFF }

enum class NotificationKind { ACHIEVEMENT, MILESTONE, RECURRING, SUMMARY, OVERFLOW, TEST }

/** Schedule options of FR-022. */
sealed interface Schedule {
    data object None : Schedule
    data class EveryHours(val hours: Int) : Schedule
    data class EveryDays(val days: Int) : Schedule
    data class DailyAt(val time: LocalTime) : Schedule
    data class Weekly(val days: Set<DayOfWeek>, val time: LocalTime) : Schedule
    data class Monthly(val day: Int, val time: LocalTime) : Schedule

    companion object {
        /** Returns an error message when the schedule is outside the documented ranges, else null. */
        fun validate(schedule: Schedule): String? = when (schedule) {
            is None -> null
            is EveryHours -> if (schedule.hours in 1..72) null else "Hours must be between 1 and 72"
            is EveryDays -> if (schedule.days in 1..365) null else "Days must be between 1 and 365"
            is DailyAt -> null
            is Weekly -> if (schedule.days.isEmpty()) "Choose at least one weekday" else null
            is Monthly -> if (schedule.day in 1..31) null else "Day must be between 1 and 31"
        }
    }
}

/** Milestones of FR-023. Y1 also marks all later yearly milestones. */
enum class Milestone(val key: String, val label: String) {
    H1("1h", "1 hour"),
    H6("6h", "6 hours"),
    H12("12h", "12 hours"),
    D1("1d", "1 day"),
    D3("3d", "3 days"),
    D7("7d", "7 days"),
    D14("14d", "14 days"),
    D30("30d", "30 days"),
    D60("60d", "60 days"),
    D90("90d", "90 days"),
    M6("6mo", "6 months"),
    M9("9mo", "9 months"),
    Y1("1y", "1 year");

    companion object {
        val all: Set<Milestone> = entries.toSet()
        /** Number of yearly milestones generated (Y1..Y50). */
        const val YEARLY_LIMIT = 50
    }
}

data class ReminderRule(
    val scopeType: ScopeType,
    val scopeId: String,
    val mode: RuleMode,
    val schedule: Schedule = Schedule.None,
    val milestones: Set<Milestone> = emptySet(),
    val pausedUntil: Instant? = null,
    val payloadVersion: Int = 1,
) {
    val hasAnyReminder: Boolean get() = schedule != Schedule.None || milestones.isNotEmpty()
}

/** Global reminder preferences stored in DataStore (ARCHITECTURE §4). */
data class GlobalReminderSettings(
    val masterEnabled: Boolean = true,
    val recurringEnabled: Boolean = false,
    val milestonesEnabled: Boolean = true,
    val achievementsEnabled: Boolean = true,
    val summaryEnabled: Boolean = false,
    val quietHoursEnabled: Boolean = true,
    val quietStart: LocalTime = LocalTime.of(22, 0),
    val quietEnd: LocalTime = LocalTime.of(8, 0),
    val dailyMax: Int = 3,
    val summaryTime: LocalTime = LocalTime.of(20, 0),
    val pauseAllUntil: Instant? = null,
    val showTrackerNamesOnLockScreen: Boolean = false,
    val lastRecurringTemplateIndex: Int? = null,
    val defaultRule: ReminderRule = ReminderRule(
        scopeType = ScopeType.GLOBAL,
        scopeId = GLOBAL_SCOPE_ID,
        mode = RuleMode.CUSTOM,
        schedule = Schedule.EveryDays(3),
        milestones = Milestone.all,
    ),
) {
    companion object {
        const val GLOBAL_SCOPE_ID = "global"
        const val MIN_DAILY_MAX = 1
        const val MAX_DAILY_MAX = 20
    }
}

data class AchievementUnlock(
    val achievementId: String,
    val scopeId: String,
    val unlockedAt: Instant,
    val streakId: String,
)

data class DeliveryLogEntry(
    val dedupeKey: String,
    val deliveredAt: Instant,
    val kind: String,
    val countsTowardDaily: Boolean,
)

data class DailyState(
    val overflowSummarySentOn: String? = null,
    val lastTemplateIndex: Int? = null,
    val lastReconcileAt: Instant? = null,
)
