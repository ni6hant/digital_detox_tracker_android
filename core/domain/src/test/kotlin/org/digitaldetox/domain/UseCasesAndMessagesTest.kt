package org.digitaldetox.domain

import org.digitaldetox.domain.achievement.AchievementDefinitions
import org.digitaldetox.domain.achievement.AchievementRule
import org.digitaldetox.domain.achievement.AchievementEvaluator
import org.digitaldetox.domain.model.AchievementUnlock
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.reminder.ReminderMessages
import org.digitaldetox.domain.time.DurationCalculator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** FR-030 wording test and FR-040..043 achievement tests. */
class MessagesAndAchievementsTest {

    @Test
    fun `FR-030 all reminder wording is supportive`() {
        val banned = ReminderMessages.bannedWords
        for (text in ReminderMessages.allDisplayStrings) {
            val lower = text.lowercase()
            for (word in banned) {
                val regex = Regex("(?<![a-z])" + Regex.escape(word) + "(?![a-z])")
                assertFalse("Banned word '$word' in: $text", regex.containsMatchIn(lower))
            }
        }
    }

    @Test
    fun `FR-030 at least 8 recurring variants and no immediate repeat`() {
        assertTrue(ReminderMessages.recurringTemplates.size >= 8)
        var last: Int? = null
        for (i in 0 until 200) {
            val idx = ReminderMessages.selectIndex("key-$i", last)
            assertTrue(idx != last)
            last = idx
        }
        // Deterministic for the same key and last index.
        assertEquals(
            ReminderMessages.selectIndex("same-key", 2),
            ReminderMessages.selectIndex("same-key", 2),
        )
    }

    @Test
    fun `FR-030 templates replace tracker and duration placeholders`() {
        val (text, _) = ReminderMessages.recurring("k", "Reddit", "3 days", null)
        assertTrue(text.contains("Reddit"))
        assertTrue(text.contains("3 days"))
        assertFalse(text.contains("{tracker}"))
        assertFalse(text.contains("{duration}"))
    }

    @Test
    fun `FR-041 bundled achievement data is valid`() {
        assertEquals(emptyList<String>(), AchievementDefinitions.validate())
        // Invalid bundled data is detected.
        val bad = listOf(AchievementDefinitions.all[0].copy(id = "Bad Id", title = ""))
        assertTrue(AchievementDefinitions.validate(bad).isNotEmpty())
    }

    @Test
    fun `FR-042 each rule type is covered and evaluator unlocks expected items`() {
        val rules = AchievementDefinitions.all.map { it.rule::class }.toSet()
        assertTrue(AchievementRule.FirstTimerStarted::class in rules)
        assertTrue(AchievementRule.DaysOnAnyTracker::class in rules)
        assertTrue(AchievementRule.AllVisibleInCategory::class in rules)
        assertTrue(AchievementRule.ActiveAtOnce::class in rules)
        assertTrue(AchievementRule.RestartAfterReset::class in rules)

        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c1", "Games", 0, true), Category("c2", "Social", 1, true), Category("c3", "Hidden", 2, true, hidden = true))
        val trackers = listOf(
            Tracker("t1", "c1", "A", 0, true),
            Tracker("t2", "c1", "B", 1, true),
            Tracker("t3", "c2", "C", 0, true),
            Tracker("t4", "c3", "D", 0, true),
        )
        val streaks = listOf(
            Streak("s1", "t1", now.minus(Duration.ofDays(8))),
            Streak("s2", "t2", now.minus(Duration.ofDays(2))),
            Streak("s3", "t3", now.minus(Duration.ofDays(40))),
            Streak("s4", "t4", now.minus(Duration.ofDays(400))),
        )
        val unlocked = AchievementEvaluator.evaluate(AchievementDefinitions.all, categories, trackers, streaks, emptySet(), now, zone)
        val keys = unlocked.map { it.achievementId to it.scopeId }.toSet()
        assertTrue(keys.contains("first_timer" to ""))
        assertTrue(keys.contains("days_7" to ""))
        assertTrue(keys.contains("days_30" to ""))
        assertFalse(keys.contains("days_90" to ""))
        assertFalse(keys.contains("days_365" to ""))
        // c1: both trackers at 7 days? t2 only has 2 days -> no.
        assertFalse(keys.contains("cat_all_7" to "c1"))
        // c2: single visible tracker at 40 days -> yes at 7 and 30.
        assertTrue(keys.contains("cat_all_7" to "c2"))
        assertTrue(keys.contains("cat_all_30" to "c2"))
        // Hidden categories never qualify.
        assertFalse(keys.any { it.second == "c3" })
        assertFalse(keys.contains("active_5" to ""))
    }

    @Test
    fun `FR-042 all visible in category at 7 and 30 days`() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c1", "Games", 0, true))
        val trackers = listOf(
            Tracker("t1", "c1", "A", 0, true),
            Tracker("t2", "c1", "B", 1, true),
            Tracker("t3", "c1", "Hidden built-in", 2, true, hidden = true),
        )
        val streaks = listOf(
            Streak("s1", "t1", now.minus(Duration.ofDays(35))),
            Streak("s2", "t2", now.minus(Duration.ofDays(31))),
        )
        val keys = AchievementEvaluator.justifiedKeys(AchievementDefinitions.all, categories, trackers, streaks, now, zone)
        assertTrue(keys.contains("cat_all_7" to "c1"))
        assertTrue(keys.contains("cat_all_30" to "c1"))
    }

    @Test
    fun `FR-042 five active at once and restart after reset`() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c", "C", 0, true))
        val trackers = (0 until 5).map { Tracker("t$it", "c", "T$it", it, true) }
        val active = trackers.mapIndexed { i, t -> Streak("s$i", t.id, now.minus(Duration.ofMinutes(10))) }
        val keys = AchievementEvaluator.justifiedKeys(AchievementDefinitions.all, categories, trackers, active, now, zone)
        assertTrue(keys.contains("active_5" to ""))
        assertFalse(keys.contains("restart_1" to ""))

        val withReset = active + Streak(
            "old", "t0", now.minus(Duration.ofDays(2)), now.minus(Duration.ofDays(1)), "UTC", Streak.END_REASON_RESET,
        )
        val keys2 = AchievementEvaluator.justifiedKeys(AchievementDefinitions.all, categories, trackers, withReset, now, zone)
        assertTrue(keys2.contains("restart_1" to ""))
        // Stopped streaks do not count as a restart.
        val stopped = active + Streak(
            "old", "t0", now.minus(Duration.ofDays(2)), now.minus(Duration.ofDays(1)), "UTC", Streak.END_REASON_STOPPED,
        )
        val keys3 = AchievementEvaluator.justifiedKeys(AchievementDefinitions.all, categories, trackers, stopped, now, zone)
        assertFalse(keys3.contains("restart_1" to ""))
    }

    @Test
    fun `FR-043 evaluation has no duplicates and backdating a year unlocks all day items`() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c", "C", 0, true))
        val trackers = listOf(Tracker("t", "c", "T", 0, true))
        val streaks = listOf(Streak("s", "t", now.minus(Duration.ofDays(366))))
        val first = AchievementEvaluator.evaluate(AchievementDefinitions.all, categories, trackers, streaks, emptySet(), now, zone)
        val ids = first.map { it.achievementId }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(listOf("first_timer", "days_1", "days_7", "days_30", "days_90", "days_180", "days_365")))
        val second = AchievementEvaluator.evaluate(AchievementDefinitions.all, categories, trackers, streaks, first.map { it.achievementId to it.scopeId }.toSet(), now, zone)
        assertTrue(second.isEmpty())
    }

    @Test
    fun `FR-043 undo revocation removes unlocks no longer justified`() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c", "C", 0, true))
        val trackers = listOf(Tracker("t", "c", "T", 0, true))
        val streaks = listOf(Streak("s", "t", now.minus(Duration.ofDays(10))))
        val unlocked = setOf("first_timer" to "", "days_1" to "", "days_7" to "", "days_30" to "")
        val revoked = AchievementEvaluator.revokeUnjustified(AchievementDefinitions.all, categories, trackers, streaks, unlocked, now, zone)
        assertEquals(listOf("days_30" to ""), revoked)

        // Undoing the very first start revokes everything.
        val all = AchievementEvaluator.revokeUnjustified(AchievementDefinitions.all, categories, trackers, emptyList(), unlocked, now, zone)
        assertTrue(all.contains("first_timer" to ""))
        assertTrue(all.contains("days_7" to ""))
    }

    @Test
    fun `FR-043 completed streak still justifies unlock`() {
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val categories = listOf(Category("c", "C", 0, true))
        val trackers = listOf(Tracker("t", "c", "T", 0, true))
        val streaks = listOf(
            Streak("s", "t", now.minus(Duration.ofDays(12)), now.minus(Duration.ofDays(2)), "UTC", Streak.END_REASON_RESET),
        )
        val keys = AchievementEvaluator.justifiedKeys(AchievementDefinitions.all, categories, trackers, streaks, now, zone)
        assertTrue(keys.contains("days_7" to ""))
        assertFalse(keys.contains("days_30" to ""))
    }

    @Test
    fun `FR-041 adding an entry with an existing rule type needs only data`() {
        val extra = AchievementDefinitions.all + org.digitaldetox.domain.achievement.AchievementDef(
            "days_2_custom", "Two Days", "Reach 2 days on any tracker.", AchievementRule.DaysOnAnyTracker(2),
        )
        val zone = ZoneId.of("UTC")
        val now = Instant.parse("2026-06-01T00:00:00Z")
        val streaks = listOf(Streak("s", "t", now.minus(Duration.ofDays(3))))
        val keys = AchievementEvaluator.justifiedKeys(extra, listOf(Category("c", "C", 0, true)), listOf(Tracker("t", "c", "T", 0, true)), streaks, now, zone)
        assertTrue(keys.contains("days_2_custom" to ""))
    }

    @Test
    fun `unlock data class roundtrip`() {
        val u = AchievementUnlock("a", "b", Instant.EPOCH, "s")
        assertEquals(u, u.copy())
        val rule = ReminderRule(ScopeType.TRACKER, "t", org.digitaldetox.domain.model.RuleMode.CUSTOM)
        assertFalse(rule.hasAnyReminder)
        assertEquals("3 days", DurationCalculator.format(DurationCalculator.between(Instant.parse("2026-01-01T00:00:00Z"), Instant.parse("2026-01-04T00:00:00Z"), ZoneId.of("UTC"))))
    }
}
