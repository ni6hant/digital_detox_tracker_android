package org.digitaldetox.domain.achievement

import org.digitaldetox.domain.model.AchievementUnlock
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** Rule types of FR-042. New achievements only need a new data entry using one of these rules (FR-041). */
sealed interface AchievementRule {
    data object FirstTimerStarted : AchievementRule
    data class DaysOnAnyTracker(val days: Int) : AchievementRule
    data class AllVisibleInCategory(val days: Int) : AchievementRule
    data class ActiveAtOnce(val count: Int) : AchievementRule
    data class RestartAfterReset(val resets: Int = 1) : AchievementRule
}

data class AchievementDef(
    val id: String,
    val title: String,
    val description: String,
    val rule: AchievementRule,
)

/** Bundled achievement definitions. Adding an entry here (and its text) is the only change needed (FR-041). */
object AchievementDefinitions {

    val all: List<AchievementDef> = listOf(
        AchievementDef("first_timer", "First Step", "Start your first timer.", AchievementRule.FirstTimerStarted),
        AchievementDef("days_1", "One Day", "Reach 1 day on any tracker.", AchievementRule.DaysOnAnyTracker(1)),
        AchievementDef("days_7", "One Week", "Reach 7 days on any tracker.", AchievementRule.DaysOnAnyTracker(7)),
        AchievementDef("days_30", "One Month", "Reach 30 days on any tracker.", AchievementRule.DaysOnAnyTracker(30)),
        AchievementDef("days_90", "Three Months", "Reach 90 days on any tracker.", AchievementRule.DaysOnAnyTracker(90)),
        AchievementDef("days_180", "Half a Year", "Reach 180 days on any tracker.", AchievementRule.DaysOnAnyTracker(180)),
        AchievementDef("days_365", "One Year", "Reach 365 days on any tracker.", AchievementRule.DaysOnAnyTracker(365)),
        AchievementDef("cat_all_7", "Category at One Week", "Reach 7 days on every visible tracker in a category.", AchievementRule.AllVisibleInCategory(7)),
        AchievementDef("cat_all_30", "Category at One Month", "Reach 30 days on every visible tracker in a category.", AchievementRule.AllVisibleInCategory(30)),
        AchievementDef("active_5", "Five at Once", "Have 5 trackers active at the same time.", AchievementRule.ActiveAtOnce(5)),
        AchievementDef("restart_1", "Fresh Start", "Restart a tracker after a reset.", AchievementRule.RestartAfterReset(1)),
    )

    /** Validates bundled data; errors fail the build's tests (SRS §8). */
    fun validate(defs: List<AchievementDef> = all): List<String> {
        val errors = mutableListOf<String>()
        val ids = defs.map { it.id }
        if (ids.size != ids.toSet().size) errors += "Duplicate achievement id"
        for (d in defs) {
            if (!d.id.matches(Regex("[a-z0-9_]+"))) errors += "Bad id: ${d.id}"
            if (d.title.isBlank()) errors += "Empty title: ${d.id}"
            if (d.description.isBlank()) errors += "Empty description: ${d.id}"
            when (val r = d.rule) {
                is AchievementRule.DaysOnAnyTracker -> if (r.days <= 0) errors += "Bad days: ${d.id}"
                is AchievementRule.AllVisibleInCategory -> if (r.days <= 0) errors += "Bad days: ${d.id}"
                is AchievementRule.ActiveAtOnce -> if (r.count <= 0) errors += "Bad count: ${d.id}"
                is AchievementRule.RestartAfterReset -> if (r.resets <= 0) errors += "Bad resets: ${d.id}"
                else -> Unit
            }
        }
        return errors
    }
}

object AchievementEvaluator {

    private fun streakReachedDays(streak: Streak, days: Int, now: Instant): Boolean {
        val end = streak.endUtc ?: now
        if (end.isBefore(streak.startUtc)) return false
        return !Duration.between(streak.startUtc, end).minus(Duration.ofDays(days.toLong())).isNegative
    }

    /** Returns every (achievementId, scopeId) justified right now. */
    fun justifiedKeys(
        defs: List<AchievementDef>,
        categories: List<Category>,
        trackers: List<Tracker>,
        streaks: List<Streak>,
        now: Instant,
        @Suppress("UNUSED_PARAMETER") zone: ZoneId,
    ): Set<Pair<String, String>> {
        val result = mutableSetOf<Pair<String, String>>()
        val visibleCategories = categories.filter { !it.hidden }
        // FR-003: hidden trackers (and trackers in hidden categories) are excluded from achievements.
        val visibleTrackerIds = trackers.filter { !it.hidden && visibleCategories.any { c -> c.id == it.categoryId } }.map { it.id }.toSet()
        val visibleTrackersAll = trackers.filter { it.id in visibleTrackerIds }
        val streaks = streaks.filter { it.trackerId in visibleTrackerIds }
        val active = streaks.filter { it.isActive }
        for (def in defs) {
            when (val rule = def.rule) {
                is AchievementRule.FirstTimerStarted -> {
                    if (streaks.isNotEmpty()) result += def.id to ""
                }
                is AchievementRule.DaysOnAnyTracker -> {
                    if (streaks.any { streakReachedDays(it, rule.days, now) }) result += def.id to ""
                }
                is AchievementRule.AllVisibleInCategory -> {
                    for (cat in visibleCategories) {
                        val visibleTrackers = trackers.filter { it.categoryId == cat.id && !it.hidden }
                        if (visibleTrackers.isEmpty()) continue
                        val allReached = visibleTrackers.all { tracker ->
                            streaks.any { it.trackerId == tracker.id && streakReachedDays(it, rule.days, now) }
                        }
                        if (allReached) result += def.id to cat.id
                    }
                }
                is AchievementRule.ActiveAtOnce -> {
                    if (active.size >= rule.count) result += def.id to ""
                }
                is AchievementRule.RestartAfterReset -> {
                    val holds = visibleTrackersAll.any { tracker ->
                        val trackerStreaks = streaks.filter { it.trackerId == tracker.id }
                        val resets = trackerStreaks.count { it.endReason == Streak.END_REASON_RESET }
                        resets >= rule.resets && trackerStreaks.any { it.isActive }
                    }
                    if (holds) result += def.id to ""
                }
            }
        }
        return result
    }

    /** Newly unlocked items (no duplicates). */
    fun evaluate(
        defs: List<AchievementDef>,
        categories: List<Category>,
        trackers: List<Tracker>,
        streaks: List<Streak>,
        unlocked: Set<Pair<String, String>>,
        now: Instant,
        zone: ZoneId,
    ): List<AchievementUnlock> {
        val justified = justifiedKeys(defs, categories, trackers, streaks, now, zone)
        return justified.filter { it !in unlocked }.map { (achievementId, scopeId) ->
            val streakId = when (val rule = defs.first { it.id == achievementId }.rule) {
                is AchievementRule.AllVisibleInCategory -> streaks.firstOrNull { it.trackerId in trackers.filter { t -> t.categoryId == scopeId }.map { t -> t.id } }?.id ?: ""
                else -> streaks.maxByOrNull { it.startUtc }?.id ?: ""
            }
            AchievementUnlock(achievementId, scopeId, now, streakId)
        }.sortedWith(compareBy({ it.achievementId }, { it.scopeId }))
    }

    /** Unlocks that are no longer justified (used after undo or start-time correction, FR-043). */
    fun revokeUnjustified(
        defs: List<AchievementDef>,
        categories: List<Category>,
        trackers: List<Tracker>,
        streaks: List<Streak>,
        unlocked: Set<Pair<String, String>>,
        now: Instant,
        zone: ZoneId,
    ): List<Pair<String, String>> {
        val justified = justifiedKeys(defs, categories, trackers, streaks, now, zone)
        return unlocked.filter { it !in justified }.sortedWith(compareBy({ it.first }, { it.second }))
    }

    fun displayTitle(def: AchievementDef, scopeId: String, categories: List<Category>): String =
        if (def.rule is AchievementRule.AllVisibleInCategory && scopeId.isNotEmpty()) {
            val cat = categories.firstOrNull { it.id == scopeId }?.name
            if (cat != null) "${def.title}: $cat" else def.title
        } else def.title
}
