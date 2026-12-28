package org.digitaldetox.domain.reminder

import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.NotificationKind
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.RuleMode
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Schedule
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.time.DurationCalculator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

/** Rule resolution (SRS §5.1): tracker, then category, then global default. */
object RuleResolver {

    fun effectiveRule(
        tracker: Tracker,
        settings: GlobalReminderSettings,
        rules: List<ReminderRule>,
    ): ReminderRule {
        val trackerRule = rules.firstOrNull { it.scopeType == ScopeType.TRACKER && it.scopeId == tracker.id }
        when (trackerRule?.mode) {
            RuleMode.CUSTOM -> return trackerRule
            RuleMode.OFF -> return trackerRule.copy(schedule = Schedule.None, milestones = emptySet())
            RuleMode.INHERIT, null -> Unit
        }
        val categoryRule = rules.firstOrNull { it.scopeType == ScopeType.CATEGORY && it.scopeId == tracker.categoryId }
        when (categoryRule?.mode) {
            RuleMode.CUSTOM -> return categoryRule
            RuleMode.OFF -> return categoryRule.copy(schedule = Schedule.None, milestones = emptySet())
            RuleMode.INHERIT, null -> Unit
        }
        return settings.defaultRule
    }

    /** Effective rule for a category scope itself (used on the category reminder screen). */
    fun effectiveCategoryRule(categoryId: String, settings: GlobalReminderSettings, rules: List<ReminderRule>): ReminderRule {
        val categoryRule = rules.firstOrNull { it.scopeType == ScopeType.CATEGORY && it.scopeId == categoryId }
        return when (categoryRule?.mode) {
            RuleMode.CUSTOM -> categoryRule
            RuleMode.OFF -> categoryRule.copy(schedule = Schedule.None, milestones = emptySet())
            RuleMode.INHERIT, null -> settings.defaultRule
        }
    }

    /** Text shown on reminder screens, e.g. "Inherited from Social Media: every 3 days". */
    fun describeSchedule(schedule: Schedule): String = when (schedule) {
        is Schedule.None -> "no recurring reminder"
        is Schedule.EveryHours -> "every ${schedule.hours} ${if (schedule.hours == 1) "hour" else "hours"}"
        is Schedule.EveryDays -> "every ${schedule.days} ${if (schedule.days == 1) "day" else "days"}"
        is Schedule.DailyAt -> "daily at ${formatTime(schedule.time)}"
        is Schedule.Weekly -> "weekly on ${schedule.days.sortedBy { it.value }.joinToString(", ") { it.name.lowercase().replaceFirstChar(Char::uppercase) }} at ${formatTime(schedule.time)}"
        is Schedule.Monthly -> "monthly on day ${schedule.day} at ${formatTime(schedule.time)}"
    }

    fun describeRule(rule: ReminderRule, schedule: Schedule = rule.schedule, milestones: Set<org.digitaldetox.domain.model.Milestone> = rule.milestones): String {
        val parts = buildList {
            add(describeSchedule(schedule))
            if (milestones.isNotEmpty()) add("${milestones.size} milestone${if (milestones.size == 1) "" else "s"}")
        }
        return parts.joinToString(" and ")
    }

    fun formatTime(time: LocalTime): String = String.format(java.util.Locale.US, "%02d:%02d", time.hour, time.minute)

    /** Effective text for a tracker, including the source of an inherited rule. */
    fun describeForTracker(tracker: Tracker, categoryName: String, settings: GlobalReminderSettings, rules: List<ReminderRule>): String {
        val trackerRule = rules.firstOrNull { it.scopeType == ScopeType.TRACKER && it.scopeId == tracker.id }
        when (trackerRule?.mode) {
            RuleMode.CUSTOM -> return "Custom: " + describeRule(trackerRule)
            RuleMode.OFF -> return "Off"
            else -> Unit
        }
        val categoryRule = rules.firstOrNull { it.scopeType == ScopeType.CATEGORY && it.scopeId == tracker.categoryId }
        when (categoryRule?.mode) {
            RuleMode.CUSTOM -> return "Inherited from $categoryName: " + describeRule(categoryRule)
            RuleMode.OFF -> return "Inherited from $categoryName: Off"
            else -> Unit
        }
        return "Inherited from default: " + describeRule(settings.defaultRule)
    }
}

data class PendingAchievement(
    val achievementId: String,
    val scopeId: String,
    val title: String,
    val description: String,
    val unlockedAt: Instant,
)

data class ReminderLogView(
    val deliveredKeys: Set<String>,
    val deliveredTodayCount: Int,
    val lastRecurringTemplateIndex: Int? = null,
)

data class PlannerInput(
    val now: Instant,
    val zone: ZoneId,
    val categories: List<Category>,
    val trackers: List<Tracker>,
    val activeStreaks: List<Streak>,
    val settings: GlobalReminderSettings,
    val rules: List<ReminderRule>,
    val log: ReminderLogView,
    val pendingAchievements: List<PendingAchievement> = emptyList(),
)

data class PlannedNotification(
    val notificationKey: String,
    val eventKeys: List<String>,
    val kind: NotificationKind,
    val trackerIds: List<String>,
    val trackerNames: List<String>,
    val title: String,
    val body: String,
    val scheduledAt: Instant,
    val templateIndex: Int? = null,
)

data class PlanResult(
    val due: List<PlannedNotification>,
    val nextWake: Instant?,
    /** Event identities that were dropped on purpose (surplus recurring messages) and must be logged as consumed. */
    val suppressedEventKeys: List<String> = emptyList(),
    /** True when the master switch is off. */
    val silencedByMaster: Boolean = false,
)

/**
 * Pure, deterministic reminder planner (ARCHITECTURE §5, SRS §5).
 * Produces what to post now and when to wake next.
 */
object ReminderPlanner {

    private val MERGE_WINDOW: Duration = Duration.ofMinutes(15)

    private data class Candidate(
        val eventKey: String,
        val kind: NotificationKind,
        val trackerId: String?,
        val trackerName: String,
        val scheduledAt: Instant,
        val title: String,
        val body: String,
        val achievementTitle: String? = null,
        val milestoneLabel: String? = null,
        val recurring: Boolean = false,
        val templateIndex: Int? = null,
    )

    private fun priority(kind: NotificationKind): Int = when (kind) {
        NotificationKind.ACHIEVEMENT -> 0
        NotificationKind.MILESTONE -> 1
        NotificationKind.SUMMARY -> 2
        NotificationKind.RECURRING -> 3
        else -> 4
    }

    private fun epochMinute(instant: Instant): Long = instant.epochSecond / 60

    fun isQuiet(now: Instant, start: LocalTime, end: LocalTime, zone: ZoneId): Boolean {
        if (start == end) return false
        val t = now.atZone(zone).toLocalTime()
        return if (start.isBefore(end)) !t.isBefore(start) && t.isBefore(end)
        else !t.isBefore(start) || t.isBefore(end)
    }

    /** End of the quiet window that contains (or follows) now. */
    fun quietEndAfter(now: Instant, end: LocalTime, zone: ZoneId): Instant {
        val nowZ = now.atZone(zone)
        var candidate: ZonedDateTime = nowZ.toLocalDate().atTime(end).atZone(zone)
        if (!candidate.toInstant().isAfter(now)) {
            candidate = nowZ.toLocalDate().plusDays(1).atTime(end).atZone(zone)
        }
        return candidate.toInstant()
    }

    fun nextSummaryTime(now: Instant, summaryTime: LocalTime, zone: ZoneId, alreadyDeliveredToday: Boolean): Instant {
        val nowZ = now.atZone(zone)
        var candidate = nowZ.toLocalDate().atTime(summaryTime).atZone(zone).toInstant()
        if (alreadyDeliveredToday || !candidate.isAfter(now)) {
            candidate = nowZ.toLocalDate().plusDays(1).atTime(summaryTime).atZone(zone).toInstant()
        }
        return candidate
    }

    fun plan(input: PlannerInput): PlanResult {
        val settings = input.settings
        if (!settings.masterEnabled) {
            return PlanResult(emptyList(), null, silencedByMaster = true)
        }
        val now = input.now
        val zone = input.zone
        var nextWake: Instant? = null
        fun consider(t: Instant?) {
            if (t != null && t.isAfter(now) && (nextWake == null || t.isBefore(nextWake))) nextWake = t
        }

        // FR-028: pause all.
        val pauseAll = settings.pauseAllUntil
        if (pauseAll != null && pauseAll.isAfter(now)) {
            return PlanResult(emptyList(), pauseAll)
        }

        // FR-025: events due inside quiet hours are delivered at the end, merged.
        if (settings.quietHoursEnabled && isQuiet(now, settings.quietStart, settings.quietEnd, zone)) {
            return PlanResult(emptyList(), quietEndAfter(now, settings.quietEnd, zone))
        }

        val categoryById = input.categories.associateBy { it.id }
        val activeByTracker = input.activeStreaks.filter { it.isActive }.associateBy { it.trackerId }
        val candidates = mutableListOf<Candidate>()

        // Achievements unlocked and not yet delivered.
        if (settings.achievementsEnabled) {
            for (a in input.pendingAchievements) {
                if (a.unlockedAt.isAfter(now)) continue
                val key = achievementKey(a.achievementId, a.scopeId)
                if (key in input.log.deliveredKeys) continue
                candidates += Candidate(
                    eventKey = key,
                    kind = NotificationKind.ACHIEVEMENT,
                    trackerId = null,
                    trackerName = "",
                    scheduledAt = a.unlockedAt,
                    title = ReminderMessages.TITLE_ACHIEVEMENT,
                    body = ReminderMessages.achievement(a.title, a.description),
                    achievementTitle = a.title,
                )
            }
        }

        for (tracker in input.trackers) {
            if (tracker.hidden) continue
            val category = categoryById[tracker.categoryId] ?: continue
            if (category.hidden) continue
            val rule = RuleResolver.effectiveRule(tracker, settings, input.rules)
            if (rule.mode == RuleMode.OFF) continue

            val streak = activeByTracker[tracker.id] ?: continue

            // FR-028: scope pause.
            val paused = rule.pausedUntil
            if (paused != null && paused.isAfter(now)) {
                consider(paused)
                continue
            }

            if (settings.recurringEnabled && rule.schedule != Schedule.None) {
                val from = maxOf(streak.startUtc, now.minus(Duration.ofHours(48)))
                val occurrences = ScheduleStrategy.occurrencesBetween(rule.schedule, streak.startUtc, zone, from, now)
                for (scheduled in occurrences) {
                    val key = recurringKey(tracker.id, streak.id, scheduled)
                    if (key in input.log.deliveredKeys) continue
                    val durationText = DurationCalculator.format(DurationCalculator.between(streak.startUtc, now, zone))
                    val (body, index) = ReminderMessages.recurring(key, tracker.name, durationText, input.log.lastRecurringTemplateIndex)
                    candidates += Candidate(
                        eventKey = key,
                        kind = NotificationKind.RECURRING,
                        trackerId = tracker.id,
                        trackerName = tracker.name,
                        scheduledAt = scheduled,
                        title = ReminderMessages.TITLE_RECURRING,
                        body = body,
                        recurring = true,
                        templateIndex = index,
                    )
                }
                consider(ScheduleStrategy.nextAfter(rule.schedule, streak.startUtc, zone, now))
            }

            if (settings.milestonesEnabled) {
                for (milestone in rule.milestones) {
                    for (occurrence in MilestoneCalculator.occurrences(milestone, streak.startUtc, zone)) {
                        if (occurrence.at.isAfter(now)) {
                            consider(occurrence.at)
                            continue
                        }
                        val key = milestoneKey(tracker.id, streak.id, occurrence.key)
                        if (key in input.log.deliveredKeys) continue
                        candidates += Candidate(
                            eventKey = key,
                            kind = NotificationKind.MILESTONE,
                            trackerId = tracker.id,
                            trackerName = tracker.name,
                            scheduledAt = occurrence.at,
                            title = ReminderMessages.TITLE_MILESTONE,
                            body = ReminderMessages.milestone(tracker.name, occurrence.label),
                            milestoneLabel = "${occurrence.label} without ${tracker.name}",
                        )
                    }
                }
            }
        }

        // FR-027: optional daily summary.
        val today: LocalDate = now.atZone(zone).toLocalDate()
        if (settings.summaryEnabled) {
            val summaryKey = "summary|$today"
            val alreadyDelivered = summaryKey in input.log.deliveredKeys
            val todayTime = today.atTime(settings.summaryTime).atZone(zone).toInstant()
            if (!alreadyDelivered && !todayTime.isAfter(now)) {
                val lines = input.trackers.asSequence()
                    .filter { !it.hidden && categoryById[it.categoryId]?.hidden == false }
                    .mapNotNull { tracker ->
                        val streak = activeByTracker[tracker.id] ?: return@mapNotNull null
                        val rule = RuleResolver.effectiveRule(tracker, settings, input.rules)
                        if (rule.mode == RuleMode.OFF) return@mapNotNull null
                        val duration = DurationCalculator.format(DurationCalculator.between(streak.startUtc, now, zone))
                        "${tracker.name}: $duration"
                    }
                    .toList()
                candidates += Candidate(
                    eventKey = summaryKey,
                    kind = NotificationKind.SUMMARY,
                    trackerId = null,
                    trackerName = "",
                    scheduledAt = todayTime,
                    title = ReminderMessages.TITLE_SUMMARY,
                    body = ReminderMessages.summary(lines),
                )
                consider(nextSummaryTime(now, settings.summaryTime, zone, alreadyDeliveredToday = true))
            } else {
                consider(nextSummaryTime(now, settings.summaryTime, zone, alreadyDeliveredToday = alreadyDelivered))
            }
        }

        // Merge candidates whose scheduled times fall within 15 minutes (FR-026).
        val sorted = candidates.sortedWith(
            compareBy<Candidate> { it.scheduledAt }
                .thenBy { priority(it.kind) }
                .thenBy { it.eventKey },
        )
        val groups = mutableListOf<MutableList<Candidate>>()
        for (c in sorted) {
            val last = groups.lastOrNull()
            val canMerge = last != null &&
                c.kind != NotificationKind.SUMMARY &&
                last.none { it.kind == NotificationKind.SUMMARY } &&
                !Duration.between(last.first().scheduledAt, c.scheduledAt).abs().minus(MERGE_WINDOW).isPositive
            if (canMerge) last!!.add(c) else groups += mutableListOf(c)
        }

        val orderedGroups = groups.sortedWith(
            compareBy<MutableList<Candidate>> { group -> group.minOf { priority(it.kind) } }
                .thenBy { group -> group.minOf { it.scheduledAt } },
        )

        val remaining = (settings.dailyMax - input.log.deliveredTodayCount).coerceAtLeast(0)
        val overflowKey = "overflow|$today"
        val overflowAlreadySent = overflowKey in input.log.deliveredKeys

        val overflowAch = mutableListOf<Candidate>()
        val overflowMs = mutableListOf<Candidate>()
        val suppressed = mutableListOf<String>()

        // How many overflowable items will exist beyond capacity? Only achievements and milestones fold into the summary.
        val totalEvents = orderedGroups.sumOf { it.size }
        val overflowableCount = orderedGroups.sumOf { g -> g.count { it.kind == NotificationKind.ACHIEVEMENT || it.kind == NotificationKind.MILESTONE } }
        val needOverflowReserve = remaining >= 1 && !overflowAlreadySent && overflowableCount > 0 &&
            (orderedGroups.size > remaining || totalEvents > remaining)

        val normalCapacity = if (needOverflowReserve) remaining - 1 else remaining

        val acceptedGroups = orderedGroups.take(normalCapacity)
        val leftoverGroups = orderedGroups.drop(normalCapacity)

        // Leftover achievements/milestones go to the overflow summary; recurring is dropped or deferred.
        for (group in leftoverGroups) {
            for (c in group) {
                when (c.kind) {
                    NotificationKind.ACHIEVEMENT -> overflowAch += c
                    NotificationKind.MILESTONE -> overflowMs += c
                    NotificationKind.RECURRING -> suppressed += c.eventKey
                    NotificationKind.SUMMARY -> Unit // summary is dropped for today when the cap is reached
                    else -> Unit
                }
            }
        }
        // Also fold overflowable events that were inside accepted groups? No: they were posted.

        val due = mutableListOf<PlannedNotification>()
        for (group in acceptedGroups) {
            due += buildNotification(group)
        }

        if ((overflowAch.isNotEmpty() || overflowMs.isNotEmpty()) && remaining >= 1) {
            if (!overflowAlreadySent) {
                // Replace the lowest-priority accepted notification if there is no dedicated slot left.
                if (due.size >= remaining && due.isNotEmpty()) {
                    val dropped = due.removeAt(due.lastIndex)
                    // The dropped notification's events become leftovers again.
                    for (key in dropped.eventKeys) {
                        val original = acceptedGroups.flatMap { it }.firstOrNull { it.eventKey == key }
                        when (original?.kind) {
                            NotificationKind.ACHIEVEMENT -> overflowAch += original
                            NotificationKind.MILESTONE -> overflowMs += original
                            NotificationKind.RECURRING -> suppressed += original.eventKey
                            else -> suppressed += original?.eventKey ?: key
                        }
                    }
                }
                val achTitles = overflowAch.mapNotNull { it.achievementTitle ?: it.body }
                val msLines = overflowMs.mapNotNull { it.milestoneLabel ?: it.body }
                val eventKeys = overflowAch.map { it.eventKey } + overflowMs.map { it.eventKey }
                val earliest = (overflowAch + overflowMs).minOfOrNull { it.scheduledAt } ?: now
                due += PlannedNotification(
                    notificationKey = "posted|overflow|$overflowKey",
                    eventKeys = eventKeys,
                    kind = NotificationKind.OVERFLOW,
                    trackerIds = (overflowAch + overflowMs).mapNotNull { it.trackerId }.distinct(),
                    trackerNames = (overflowAch + overflowMs).map { it.trackerName }.filter { it.isNotEmpty() }.distinct(),
                    title = ReminderMessages.TITLE_OVERFLOW,
                    body = ReminderMessages.overflow(achTitles, msLines),
                    scheduledAt = earliest,
                )
            } else if (overflowAch.isNotEmpty() || overflowMs.isNotEmpty()) {
                // Overflow summary already sent today: defer these events to tomorrow.
                consider(ScheduleStrategy.startOfNextDay(now, zone))
            }
        }

        // If normal events were deferred (overflow already sent), wake at the start of tomorrow.
        if (overflowAlreadySent && remaining == 0 && (candidates.any { it.kind == NotificationKind.ACHIEVEMENT || it.kind == NotificationKind.MILESTONE })) {
            consider(ScheduleStrategy.startOfNextDay(now, zone))
        }
        if (needOverflowReserve && remaining == 1 && (overflowAch.isEmpty() && overflowMs.isEmpty()) && leftoverGroups.isNotEmpty()) {
            // Only recurring overflow existed; nothing left for tomorrow except dropped recurring events.
        }
        // Deferred due to no capacity at all: wake at the start of tomorrow if any non-recurring event waits.
        val anyWaitingNonRecurring = candidates.any { it.kind == NotificationKind.ACHIEVEMENT || it.kind == NotificationKind.MILESTONE } &&
            (overlapDeferred(remaining, acceptedGroups, overflowAch, overflowMs, overflowAlreadySent))
        if (anyWaitingNonRecurring) consider(ScheduleStrategy.startOfNextDay(now, zone))

        return PlanResult(due = due, nextWake = nextWake, suppressedEventKeys = suppressed.distinct())
    }

    private fun overlapDeferred(
        remaining: Int,
        acceptedGroups: List<List<Candidate>>,
        overflowAch: List<Candidate>,
        overflowMs: List<Candidate>,
        overflowAlreadySent: Boolean,
    ): Boolean = overflowAch.isNotEmpty() || overflowMs.isNotEmpty() || (remaining == 0 && acceptedGroups.isEmpty())

    private fun buildNotification(group: List<Candidate>): PlannedNotification {
        val best = group.minWith(compareBy<Candidate> { priority(it.kind) }.thenBy { it.scheduledAt })
        val kind = best.kind
        val merged = group.size > 1
        val title = if (merged) {
            when (kind) {
                NotificationKind.ACHIEVEMENT -> "Achievements unlocked"
                NotificationKind.MILESTONE -> "Milestones reached"
                else -> ReminderMessages.kindTitle(kind)
            }
        } else best.title
        val body = if (merged) group.joinToString("\n") { it.body } else best.body
        val eventKeys = group.map { it.eventKey }
        val earliest = group.minOf { it.scheduledAt }
        return PlannedNotification(
            notificationKey = "posted|${kind.name}|${epochMinute(earliest)}|${eventKeys.first().hashCode()}",
            eventKeys = eventKeys,
            kind = kind,
            trackerIds = group.mapNotNull { it.trackerId }.distinct(),
            trackerNames = group.map { it.trackerName }.filter { it.isNotEmpty() }.distinct(),
            title = title,
            body = body,
            scheduledAt = earliest,
            templateIndex = if (kind == NotificationKind.RECURRING && !merged) best.templateIndex else null,
        )
    }

    fun achievementKey(achievementId: String, scopeId: String): String = "ach|$achievementId|$scopeId"
    fun recurringKey(trackerId: String, streakId: String, scheduled: Instant): String = "rec|$trackerId|$streakId|${epochMinute(scheduled)}"
    fun milestoneKey(trackerId: String, streakId: String, milestoneKey: String): String = "ms|$trackerId|$streakId|$milestoneKey"

    /**
     * Next scheduled reminder for one tracker (FR-029), or null when it would send nothing.
     * Does not consider quiet hours or pause-all; those are delivery-time rules.
     */
    fun nextForTracker(
        tracker: Tracker,
        activeStreak: Streak?,
        settings: GlobalReminderSettings,
        rules: List<ReminderRule>,
        now: Instant,
        zone: ZoneId,
    ): Instant? {
        if (!settings.masterEnabled || tracker.hidden) return null
        val rule = RuleResolver.effectiveRule(tracker, settings, rules)
        if (rule.mode == RuleMode.OFF) return null
        val pause = maxOf(
            rule.pausedUntil ?: Instant.MIN,
            settings.pauseAllUntil ?: Instant.MIN,
        )
        if (pause.isAfter(now)) return pause
        val streak = activeStreak?.takeIf { it.isActive } ?: return null
        val times = mutableListOf<Instant>()
        if (settings.recurringEnabled) {
            ScheduleStrategy.nextAfter(rule.schedule, streak.startUtc, zone, now)?.let(times::add)
        }
        if (settings.milestonesEnabled) {
            MilestoneCalculator.nextAfter(rule.milestones, streak.startUtc, zone, now)?.let(times::add)
        }
        return times.minOrNull()
    }
}
