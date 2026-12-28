package org.digitaldetox.domain

import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.Milestone
import org.digitaldetox.domain.model.NotificationKind
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.RuleMode
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Schedule
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.reminder.PendingAchievement
import org.digitaldetox.domain.reminder.PlannerInput
import org.digitaldetox.domain.reminder.ReminderLogView
import org.digitaldetox.domain.reminder.ReminderPlanner
import org.digitaldetox.domain.reminder.RuleResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalTime
import java.time.ZoneId

/** FR-020..FR-031 planner tests. */
class ReminderPlannerTest {

    private val utc = ZoneId.of("UTC")
    private val now = Instant.parse("2026-03-10T12:00:00Z")
    private val category = Category("social", "Social Media", 0, true)
    private val tracker = Tracker("social.reddit", "social", "Reddit", 0, true)
    private val categories = listOf(category)
    private val trackers = listOf(tracker)

    private fun settings(
        master: Boolean = true,
        recurring: Boolean = false,
        milestones: Boolean = true,
        achievements: Boolean = true,
        summary: Boolean = false,
        quiet: Boolean = false,
        quietStart: LocalTime = LocalTime.of(22, 0),
        quietEnd: LocalTime = LocalTime.of(8, 0),
        dailyMax: Int = 3,
        pauseAll: Instant? = null,
        defaultRule: ReminderRule = ReminderRule(
            ScopeType.GLOBAL, GlobalReminderSettings.GLOBAL_SCOPE_ID, RuleMode.CUSTOM,
            schedule = Schedule.EveryDays(3), milestones = Milestone.all,
        ),
    ) = GlobalReminderSettings(
        masterEnabled = master,
        recurringEnabled = recurring,
        milestonesEnabled = milestones,
        achievementsEnabled = achievements,
        summaryEnabled = summary,
        quietHoursEnabled = quiet,
        quietStart = quietStart,
        quietEnd = quietEnd,
        dailyMax = dailyMax,
        summaryTime = LocalTime.of(20, 0),
        pauseAllUntil = pauseAll,
        defaultRule = defaultRule,
    )

    private fun plan(
        nowInstant: Instant = now,
        zone: ZoneId = utc,
        cats: List<Category> = categories,
        trs: List<Tracker> = trackers,
        streaks: List<Streak>,
        s: GlobalReminderSettings = settings(),
        rules: List<ReminderRule> = emptyList(),
        delivered: Set<String> = emptySet(),
        deliveredToday: Int = 0,
        achievements: List<PendingAchievement> = emptyList(),
    ) = ReminderPlanner.plan(
        PlannerInput(
            now = nowInstant, zone = zone, categories = cats, trackers = trs,
            activeStreaks = streaks, settings = s, rules = rules,
            log = ReminderLogView(delivered, deliveredToday), pendingAchievements = achievements,
        ),
    )

    private fun active(id: String = tracker.id, start: Instant, streakId: String = "s1") =
        Streak(streakId, id, start, null, "UTC")

    @Test
    fun `FR-020 master switch off posts nothing and schedules no wake`() {
        val start = now.minus(Duration.ofDays(9))
        val result = plan(streaks = listOf(active(start = start)), s = settings(master = false))
        assertTrue(result.due.isEmpty())
        assertNull(result.nextWake)
        assertTrue(result.silencedByMaster)
    }

    @Test
    fun `FR-031 fresh install defaults match the specification`() {
        val d = GlobalReminderSettings()
        assertTrue(d.masterEnabled)
        assertTrue(d.milestonesEnabled)
        assertTrue(d.achievementsEnabled)
        assertFalse(d.recurringEnabled)
        assertFalse(d.summaryEnabled)
        assertEquals(3, d.dailyMax)
        assertEquals(LocalTime.of(22, 0), d.quietStart)
        assertEquals(LocalTime.of(8, 0), d.quietEnd)
    }

    @Test
    fun `FR-021 resolution - tracker custom wins inside an off category`() {
        val rules = listOf(
            ReminderRule(ScopeType.CATEGORY, "social", RuleMode.OFF),
            ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(1), emptySet()),
        )
        val effective = RuleResolver.effectiveRule(tracker, settings(), rules)
        assertEquals(RuleMode.CUSTOM, effective.mode)
        assertEquals(Schedule.EveryHours(1), effective.schedule)
    }

    @Test
    fun `FR-021 resolution - tracker inherit follows category off even when global is on`() {
        val rules = listOf(ReminderRule(ScopeType.CATEGORY, "social", RuleMode.OFF))
        val effective = RuleResolver.effectiveRule(tracker, settings(), rules)
        assertEquals(RuleMode.OFF, effective.mode)
        assertFalse(effective.hasAnyReminder)

        val start = now.minus(Duration.ofDays(1))
        val result = plan(streaks = listOf(active(start = start)), rules = rules)
        assertTrue(result.due.isEmpty())
    }

    @Test
    fun `FR-021 resolution - tracker custom off inside a custom category`() {
        val rules = listOf(
            ReminderRule(ScopeType.CATEGORY, "social", RuleMode.CUSTOM, Schedule.EveryHours(1), emptySet()),
            ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.OFF),
        )
        val effective = RuleResolver.effectiveRule(tracker, settings(), rules)
        assertEquals(RuleMode.OFF, effective.mode)
        assertTrue(plan(streaks = listOf(active(start = now.minus(Duration.ofDays(2)))), rules = rules).due.isEmpty())
    }

    @Test
    fun `FR-021 resolution - inherit text names the source`() {
        val text = RuleResolver.describeForTracker(tracker, "Social Media", settings(), emptyList())
        assertEquals("Inherited from default: " + RuleResolver.describeRule(settings().defaultRule), text)
        assertTrue(text.startsWith("Inherited from default: every 3 days"))

        val categoryRule = ReminderRule(ScopeType.CATEGORY, "social", RuleMode.CUSTOM, Schedule.EveryDays(2), setOf(Milestone.D1))
        val text2 = RuleResolver.describeForTracker(tracker, "Social Media", settings(), listOf(categoryRule))
        assertEquals("Inherited from Social Media: every 2 days and 1 milestone", text2)

        val trackerRule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(5), emptySet())
        assertEquals("Custom: every 5 hours", RuleResolver.describeForTracker(tracker, "Social Media", settings(), listOf(trackerRule)))
        val offRule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.OFF)
        assertEquals("Off", RuleResolver.describeForTracker(tracker, "Social Media", settings(), listOf(offRule)))
    }

    @Test
    fun `FR-022 recurring fires for every schedule type`() {
        val start = Instant.parse("2026-03-10T06:00:00Z")
        val cases = listOf(
            Schedule.EveryHours(2) to Instant.parse("2026-03-10T08:00:00Z"),
            Schedule.EveryDays(2) to Instant.parse("2026-03-12T06:00:00Z"),
            Schedule.DailyAt(LocalTime.of(9, 0)) to Instant.parse("2026-03-10T09:00:00Z"),
            Schedule.Weekly(setOf(java.time.DayOfWeek.WEDNESDAY), LocalTime.of(9, 0)) to Instant.parse("2026-03-11T09:00:00Z"),
            Schedule.Monthly(10, LocalTime.of(13, 0)) to Instant.parse("2026-03-10T13:00:00Z"),
        )
        for ((schedule, expectedWake) in cases) {
            val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, schedule, emptySet())
            val s = settings(recurring = true, milestones = false)
            // Use a moment just after a streak start so nothing is due yet, then check the next wake.
            val at = start
            val result = plan(nowInstant = at, streaks = listOf(active(start = start)), s = s, rules = listOf(rule))
            assertEquals("Schedule $schedule", expectedWake, result.nextWake)
        }
    }

    @Test
    fun `FR-022 recurring event due is posted and not repeated once delivered`() {
        val start = Instant.parse("2026-03-10T06:00:00Z")
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(2), emptySet())
        val s = settings(recurring = true, milestones = false)
        val first = plan(streaks = listOf(active(start = start)), s = s, rules = listOf(rule))
        // Occurrences at 08:00, 10:00 and 12:00 are all due now and more than 15 minutes apart.
        assertEquals(3, first.due.size)
        assertTrue(first.due.all { it.kind == NotificationKind.RECURRING })
        assertTrue(first.due.all { it.body.contains("Reddit") })
        val delivered = first.due.flatMap { it.eventKeys }.toSet()
        val second = plan(streaks = listOf(active(start = start)), s = s, rules = listOf(rule), delivered = delivered)
        assertTrue(second.due.none { it.kind == NotificationKind.RECURRING })
    }

    @Test
    fun `FR-022 recurring off by default produces no recurring notification`() {
        val start = now.minus(Duration.ofHours(30))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(1), emptySet())
        val result = plan(streaks = listOf(active(start = start)), s = settings(recurring = false, milestones = false), rules = listOf(rule))
        assertTrue(result.due.isEmpty())
    }

    @Test
    fun `FR-023 each selected milestone fires at most once per streak`() {
        val start = now.minus(Duration.ofDays(8)) // passed 1h,6h,12h,1d,3d,7d
        val selected = setOf(Milestone.H1, Milestone.D7)
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, selected)
        val result = plan(streaks = listOf(active(start = start)), rules = listOf(rule))
        // Both milestone events are within 15 minutes of each other? No: they are days apart, so two groups.
        assertEquals(2, result.due.size)
        assertEquals(NotificationKind.MILESTONE, result.due[0].kind)
        assertTrue(result.due[0].body.contains("1 hour"))
        assertTrue(result.due[1].body.contains("7 days"))

        val delivered = result.due.flatMap { it.eventKeys }.toSet()
        val again = plan(streaks = listOf(active(start = start)), rules = listOf(rule), delivered = delivered)
        assertTrue(again.due.isEmpty())

        // A new streak resets the milestone identities.
        val newStreak = plan(streaks = listOf(active(start = start, streakId = "s2")), rules = listOf(rule), delivered = delivered)
        assertEquals(2, newStreak.due.size)
    }

    @Test
    fun `FR-023 unselected milestones do not fire`() {
        val start = now.minus(Duration.ofDays(2))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, setOf(Milestone.D7))
        val result = plan(streaks = listOf(active(start = start)), rules = listOf(rule))
        assertTrue(result.due.isEmpty())
        assertEquals(start.atZone(utc).plusDays(7).toInstant(), result.nextWake)
    }

    @Test
    fun `FR-024 disabled kinds are never posted and others are unaffected`() {
        val start = now.minus(Duration.ofDays(1))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(6), setOf(Milestone.H1, Milestone.D1))
        val ach = PendingAchievement("first_timer", "", "First Step", "Start your first timer.", now)
        val onlyAch = plan(streaks = listOf(active(start = start)), s = settings(milestones = false, recurring = false, achievements = true), rules = listOf(rule), achievements = listOf(ach))
        assertEquals(listOf(NotificationKind.ACHIEVEMENT), onlyAch.due.map { it.kind })
        val onlyMs = plan(streaks = listOf(active(start = start)), s = settings(milestones = true, recurring = false, achievements = false), rules = listOf(rule), achievements = listOf(ach))
        assertTrue(onlyMs.due.isNotEmpty())
        assertTrue(onlyMs.due.all { it.kind == NotificationKind.MILESTONE })
        val none = plan(streaks = listOf(active(start = start)), s = settings(milestones = false, recurring = false, achievements = false), rules = listOf(rule), achievements = listOf(ach))
        assertTrue(none.due.isEmpty())
    }

    @Test
    fun `FR-025 quiet hours across midnight defer delivery to the end and merge`() {
        val s = settings(quiet = true, quietStart = LocalTime.of(22, 0), quietEnd = LocalTime.of(8, 0))
        val start = Instant.parse("2026-03-09T23:00:00Z")
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, setOf(Milestone.H1))
        // now = 2026-03-10T00:00Z: milestone at 00:00 falls inside quiet hours (22:00-08:00).
        val duringQuiet = plan(nowInstant = Instant.parse("2026-03-10T00:30:00Z"), streaks = listOf(active(start = start)), s = s, rules = listOf(rule))
        assertTrue(duringQuiet.due.isEmpty())
        assertEquals(Instant.parse("2026-03-10T08:00:00Z"), duringQuiet.nextWake)
        // After quiet end the milestone is delivered.
        val afterQuiet = plan(nowInstant = Instant.parse("2026-03-10T08:00:00Z"), streaks = listOf(active(start = start)), s = s, rules = listOf(rule))
        assertEquals(1, afterQuiet.due.size)
        assertEquals(NotificationKind.MILESTONE, afterQuiet.due[0].kind)
    }

    @Test
    fun `FR-025 quiet window that does not cross midnight`() {
        val s = settings(quiet = true, quietStart = LocalTime.of(13, 0), quietEnd = LocalTime.of(14, 0))
        assertTrue(ReminderPlanner.isQuiet(Instant.parse("2026-03-10T13:30:00Z"), s.quietStart, s.quietEnd, utc))
        assertFalse(ReminderPlanner.isQuiet(Instant.parse("2026-03-10T15:00:00Z"), s.quietStart, s.quietEnd, utc))
    }

    @Test
    fun `FR-026 events within 15 minutes merge into one notification`() {
        val t2 = tracker.copy(id = "social.twitter", name = "Twitter", sortOrder = 1)
        val start = now.minus(Duration.ofHours(1)).minus(Duration.ofMinutes(5))
        val rule = ReminderRule(ScopeType.CATEGORY, "social", RuleMode.CUSTOM, Schedule.None, setOf(Milestone.H1))
        val result = plan(
            nowInstant = now,
            trs = listOf(tracker, t2),
            streaks = listOf(active(start = start, streakId = "s1"), active("social.twitter", start.plusSeconds(60), "s2")),
            rules = listOf(rule),
            s = settings(milestones = true),
            cats = categories,
        )
        assertEquals(1, result.due.size)
        assertEquals(2, result.due[0].eventKeys.size)
        assertTrue(result.due[0].body.contains("Reddit"))
        assertTrue(result.due[0].body.contains("Twitter"))
    }

    @Test
    fun `FR-026 daily maximum caps notifications and folds surplus into one overflow summary`() {
        val names = listOf("A", "B", "C", "D", "E")
        val trs = names.mapIndexed { i, n -> Tracker("t$i", "social", n, i, true) }
        val achievements = names.mapIndexed { i, n -> PendingAchievement("ach$i", "", "Title $n", "Desc $n", now.minus(Duration.ofMinutes(i * 20L))) }
        val result = plan(
            trs = trs,
            streaks = emptyList(),
            s = settings(dailyMax = 3),
            achievements = achievements,
        )
        assertEquals(3, result.due.size)
        assertTrue(result.due.all { it.kind == NotificationKind.ACHIEVEMENT || it.kind == NotificationKind.OVERFLOW })
        val overflow = result.due.single { it.kind == NotificationKind.OVERFLOW }
        assertEquals(3, overflow.eventKeys.size)
        // Total notifications do not exceed the cap.
        assertTrue(result.due.size <= 3)
    }

    @Test
    fun `FR-026 surplus recurring messages are dropped and recorded as suppressed`() {
        val trs = (0 until 4).map { Tracker("t$it", "social", "T$it", it, true) }
        // Starts are staggered so each hourly occurrence is 20 minutes after the previous one (no merging).
        val starts = listOf(60L, 80L, 100L, 120L).map { now.minus(Duration.ofMinutes(it)) }
        val streaks = trs.mapIndexed { i, t -> Streak("s-${t.id}", t.id, starts[i]) }
        val rule = ReminderRule(ScopeType.CATEGORY, "social", RuleMode.CUSTOM, Schedule.EveryHours(1), emptySet())
        val s = settings(recurring = true, milestones = false, dailyMax = 2)
        val result = plan(trs = trs, streaks = streaks, s = s, rules = listOf(rule))
        assertEquals(2, result.due.size)
        // 5 occurrences in 4 groups (two at 12:00 merge); 2 groups are posted and 3 events are dropped.
        assertEquals(3, result.suppressedEventKeys.size)
        // Next reconcile the suppressed recurring events do not come back.
        val delivered = result.due.flatMap { it.eventKeys }.toSet() + result.suppressedEventKeys
        val tomorrow = plan(nowInstant = now.plus(Duration.ofMinutes(10)), trs = trs, streaks = streaks, s = s, rules = listOf(rule), delivered = delivered, deliveredToday = 0)
        assertTrue(tomorrow.due.none { it.eventKeys.any { k -> k in result.suppressedEventKeys } })
    }

    @Test
    fun `FR-026 cap reached defers achievements to the next day`() {
        val ach = PendingAchievement("first_timer", "", "First Step", "Start your first timer.", now)
        val result = plan(streaks = emptyList(), s = settings(dailyMax = 1), deliveredToday = 1, achievements = listOf(ach))
        assertTrue(result.due.isEmpty())
        assertEquals(Instant.parse("2026-03-11T00:00:00Z"), result.nextWake)
    }

    @Test
    fun `FR-027 daily summary is off by default and lists active streaks when enabled`() {
        val start = now.minus(Duration.ofDays(2))
        val off = plan(streaks = listOf(active(start = start)), s = settings(milestones = false))
        assertTrue(off.due.isEmpty())

        val on = plan(nowInstant = Instant.parse("2026-03-10T20:05:00Z"), streaks = listOf(active(start = start)), s = settings(summary = true, milestones = false))
        assertEquals(1, on.due.size)
        assertEquals(NotificationKind.SUMMARY, on.due[0].kind)
        assertTrue(on.due[0].body.contains("Reddit"))

        // Before the summary time it is scheduled for later today.
        val early = plan(nowInstant = Instant.parse("2026-03-10T10:00:00Z"), streaks = listOf(active(start = start)), s = settings(summary = true, milestones = false))
        assertTrue(early.due.isEmpty())
        assertEquals(Instant.parse("2026-03-10T20:00:00Z"), early.nextWake)
    }

    @Test
    fun `FR-028 pause all defers delivery until the chosen date`() {
        val until = Instant.parse("2026-03-12T00:00:00Z")
        val start = now.minus(Duration.ofDays(2))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(1), setOf(Milestone.H1))
        val result = plan(streaks = listOf(active(start = start)), s = settings(pauseAll = until, recurring = true), rules = listOf(rule))
        assertTrue(result.due.isEmpty())
        assertEquals(until, result.nextWake)
    }

    @Test
    fun `FR-028 scope pause defers only that scope and resumes automatically`() {
        val until = Instant.parse("2026-03-11T00:00:00Z")
        val start = now.minus(Duration.ofDays(2))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, setOf(Milestone.D1), pausedUntil = until)
        val paused = plan(streaks = listOf(active(start = start)), rules = listOf(rule))
        assertTrue(paused.due.isEmpty())
        assertEquals(until, paused.nextWake)
        val resumed = plan(nowInstant = until, streaks = listOf(active(start = start)), rules = listOf(rule))
        assertEquals(1, resumed.due.size)
    }

    @Test
    fun `hidden trackers stopped trackers and hidden categories send nothing`() {
        val start = now.minus(Duration.ofDays(2))
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, setOf(Milestone.D1))
        assertTrue(plan(trs = listOf(tracker.copy(hidden = true)), streaks = listOf(active(start = start)), rules = listOf(rule)).due.isEmpty())
        assertTrue(plan(cats = listOf(category.copy(hidden = true)), streaks = listOf(active(start = start)), rules = listOf(rule)).due.isEmpty())
        // Stopped tracker: no active streak.
        val stopped = Streak("s1", tracker.id, start, now.minus(Duration.ofHours(1)), "UTC", Streak.END_REASON_STOPPED)
        val result = plan(streaks = listOf(stopped), rules = listOf(rule))
        assertTrue(result.due.isEmpty())
        assertNull(result.nextWake)
    }

    @Test
    fun `FR-029 preview and test notifications are not part of the plan`() {
        // The planner only returns real due notifications; test notifications are posted by the coordinator directly.
        val result = plan(streaks = emptyList(), s = settings())
        assertTrue(result.due.none { it.kind == NotificationKind.TEST })
    }

    @Test
    fun `FR-029 next reminder per tracker`() {
        val start = Instant.parse("2026-03-10T06:00:00Z")
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.EveryHours(4), setOf(Milestone.D1))
        val next = ReminderPlanner.nextForTracker(tracker, active(start = start), settings(recurring = true), listOf(rule), start, utc)
        assertEquals(Instant.parse("2026-03-10T10:00:00Z"), next)
        assertNull(ReminderPlanner.nextForTracker(tracker, null, settings(recurring = true), listOf(rule), start, utc))
        assertNull(ReminderPlanner.nextForTracker(tracker, active(start = start), settings(master = false), listOf(rule), start, utc))
    }

    @Test
    fun `FR-043 backdated year unlocks with at most one combined achievement notification`() {
        val names = listOf("A", "B", "C", "D")
        val trs = names.mapIndexed { i, n -> Tracker("t$i", "social", n, i, true) }
        val achievements = names.mapIndexed { i, n -> PendingAchievement("days_7_$i", "", "Week $n", "Reach 7 days.", now.minusSeconds(i * 30L)) }
        val result = plan(trs = trs, streaks = emptyList(), s = settings(dailyMax = 10), achievements = achievements)
        assertEquals(1, result.due.size)
        assertEquals(NotificationKind.ACHIEVEMENT, result.due[0].kind)
    }

    @Test
    fun `FR-033 late events are recomputed from current data after a reset`() {
        val rule = ReminderRule(ScopeType.TRACKER, tracker.id, RuleMode.CUSTOM, Schedule.None, setOf(Milestone.H1))
        // Old streak ended long ago and new streak started 30 minutes ago: the old milestone must not fire.
        val streaks = listOf(active(start = now.minus(Duration.ofMinutes(30)), streakId = "new"))
        val result = plan(streaks = streaks, rules = listOf(rule))
        assertTrue(result.due.isEmpty())
        assertNotNull(result.nextWake)
    }

    @Test
    fun `FR-026 400-day simulation with 21 trackers keeps the daily cap and has no duplicates`() {
        val categories21 = listOf(
            Category("social", "Social", 0, true),
            Category("short", "Short Form Video", 1, true),
            Category("games", "Video Games", 2, true),
            Category("other", "Other", 3, true),
        )
        val cats = listOf("social" to 5, "short" to 4, "games" to 8, "other" to 4)
        val trs = cats.flatMap { (cat, count) -> (0 until count).map { i -> Tracker("$cat.$i", cat, "$cat $i", i, true) } }
        assertEquals(21, trs.size)
        val day0 = Instant.parse("2026-01-01T00:00:00Z")
        val streaks = trs.mapIndexed { i, t -> Streak("sim-$i", t.id, day0.plusSeconds(i * 37L * 60), null, "UTC") }
        val s = settings(recurring = true, milestones = true, achievements = true, summary = true, quiet = true, dailyMax = 4)
        val delivered = mutableSetOf<String>()
        val seenNotificationKeys = mutableSetOf<String>()
        var postedToday = 0
        var currentDay = ""
        val startIndex = s.lastRecurringTemplateIndex
        var lastIndex = startIndex
        val interval = Duration.ofHours(1)
        val end = day0.plus(Duration.ofDays(400))
        var t = day0.plus(Duration.ofMinutes(5))
        var steps = 0
        while (t.isBefore(end)) {
            val dayKey = t.atZone(utc).toLocalDate().toString()
            if (dayKey != currentDay) { currentDay = dayKey; postedToday = 0 }
            val rule = ReminderRule(ScopeType.CATEGORY, "social", RuleMode.CUSTOM, Schedule.EveryDays(2), Milestone.all)
            val rules = listOf(rule)
            val result = ReminderPlanner.plan(
                PlannerInput(
                    now = t, zone = utc, categories = categories21, trackers = trs, activeStreaks = streaks,
                    settings = s.copy(lastRecurringTemplateIndex = lastIndex), rules = rules,
                    log = ReminderLogView(delivered, postedToday),
                    pendingAchievements = if (steps == 0) listOf(PendingAchievement("first_timer", "", "First Step", "Start.", t)) else emptyList(),
                ),
            )
            postedToday += result.due.size
            assertTrue("Cap exceeded on ${t}: $postedToday", postedToday <= s.dailyMax)
            for (n in result.due) {
                assertTrue("Duplicate notification key ${n.notificationKey}", seenNotificationKeys.add(n.notificationKey))
                for (k in n.eventKeys) assertTrue("Event redelivered $k", delivered.add(k))
                n.templateIndex?.let { lastIndex = it }
            }
            for (k in result.suppressedEventKeys) assertTrue("Suppressed event redelivered $k", delivered.add(k))
            t = t.plus(interval)
            steps++
        }
        assertTrue(delivered.isNotEmpty())
        assertTrue(steps > 9000)
    }
}
