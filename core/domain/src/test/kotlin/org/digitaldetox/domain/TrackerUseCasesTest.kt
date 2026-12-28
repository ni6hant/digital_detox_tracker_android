package org.digitaldetox.domain

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.runBlocking
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.repository.DomainEventHandler
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.time.Clock
import org.digitaldetox.domain.usecase.NameValidator
import org.digitaldetox.domain.usecase.OpResult
import org.digitaldetox.domain.usecase.RejectReason
import org.digitaldetox.domain.usecase.TrackerUseCases
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.ZoneId

/** FR-010..FR-015, FR-004 use-case tests. */
class TrackerUseCasesTest {

    private class FakeRepo(initialTrackers: List<Tracker> = listOf(Tracker("t1", "c1", "Reddit", 0, true))) : TrackerRepository {
        val cats = MutableStateFlow(listOf(Category("c1", "Social", 0, true)))
        val trs = MutableStateFlow(initialTrackers)
        val strs = MutableStateFlow<List<Streak>>(emptyList())
        var writes = 0
        override fun observeCategories(): Flow<List<Category>> = cats
        override fun observeTrackers(): Flow<List<Tracker>> = trs
        override fun observeStreaks(): Flow<List<Streak>> = strs.map { it.toList() }
        override suspend fun categories() = cats.value
        override suspend fun trackers() = trs.value
        override suspend fun streaks() = strs.value
        override suspend fun upsertCategory(category: Category) {
            cats.value = cats.value.filterNot { it.id == category.id } + category
        }
        override suspend fun deleteCategory(id: String) {
            cats.value = cats.value.filterNot { it.id == id }
        }
        override suspend fun upsertTracker(tracker: Tracker) {
            trs.value = trs.value.filterNot { it.id == tracker.id } + tracker
        }
        override suspend fun deleteTracker(id: String) {
            trs.value = trs.value.filterNot { it.id == id }
            strs.value = strs.value.filterNot { it.trackerId == id }
        }
        override suspend fun writeStreaks(deleteIds: Set<String>, upsert: List<Streak>) {
            writes++
            val kept = strs.value.filterNot { it.id in deleteIds || upsert.any { u -> u.id == it.id } }
            strs.value = kept + upsert
        }
    }

    private class CountingHandler : DomainEventHandler {
        var calls = 0
        override suspend fun onDataChanged() { calls++ }
    }

    private val zone = ZoneId.of("UTC")
    private val now = Instant.parse("2026-06-01T12:00:00Z")
    private val clock = Clock { now }
    private var counter = 0
    private val ids = org.digitaldetox.domain.time.IdGenerator { "id-${++counter}" }

    private fun setup(repo: FakeRepo = FakeRepo()): Triple<FakeRepo, TrackerUseCases, CountingHandler> {
        val useCases = TrackerUseCases(repo, clock, ids)
        val handler = CountingHandler()
        useCases.handler = handler
        return Triple(repo, useCases, handler)
    }

    @Test
    fun `FR-010 fresh install has no streaks and does not auto start`() = runBlocking {
        val (repo, _, _) = setup()
        assertTrue(repo.streaks().isEmpty())
    }

    @Test
    fun `FR-011 start now and backdated start are accepted`() = runBlocking {
        val (repo, useCases, handler) = setup()
        val at = now.minus(Duration.ofDays(40))
        val result = useCases.start("t1", at, zone)
        assertTrue(result is OpResult.Success)
        val streak = repo.streaks().single()
        assertEquals(at, streak.startUtc)
        assertTrue(streak.isActive)
        assertEquals(1, handler.calls)
    }

    @Test
    fun `FR-011 future start and future reset are rejected`() = runBlocking {
        val (_, useCases, _) = setup()
        val future = now.plusSeconds(60)
        assertEquals(OpResult.Rejected(RejectReason.FUTURE_TIME), useCases.start("t1", future, zone))
        useCases.start("t1", now.minus(Duration.ofDays(1)), zone)
        assertEquals(OpResult.Rejected(RejectReason.FUTURE_TIME), useCases.reset("t1", future, zone))
    }

    @Test
    fun `FR-011 time to minute precision is accepted`() = runBlocking {
        val (repo, useCases, _) = setup()
        val at = Instant.parse("2026-05-31T23:59:00Z")
        assertTrue(useCases.start("t1", at, zone) is OpResult.Success)
        assertEquals("2026-05-31T23:59:00Z", repo.streaks().single().startUtc.toString())
    }

    @Test
    fun `FR-010 cannot start an already active tracker`() = runBlocking {
        val (_, useCases, handler) = setup()
        useCases.start("t1", now.minus(Duration.ofDays(1)), zone)
        val second = useCases.start("t1", now.minus(Duration.ofHours(1)), zone)
        assertEquals(OpResult.Rejected(RejectReason.ALREADY_STARTED), second)
        assertEquals(1, handler.calls)
    }

    @Test
    fun `FR-012 reset closes at chosen time and opens a new streak`() = runBlocking {
        val (repo, useCases, _) = setup()
        val start = now.minus(Duration.ofDays(5))
        useCases.start("t1", start, zone)
        val resetAt = now.minus(Duration.ofDays(1))
        val result = useCases.reset("t1", resetAt, zone)
        assertTrue(result is OpResult.Success)
        val streaks = repo.streaks().sortedBy { it.startUtc }
        assertEquals(2, streaks.size)
        assertFalse(streaks[0].isActive)
        assertEquals(resetAt, streaks[0].endUtc)
        assertEquals(Streak.END_REASON_RESET, streaks[0].endReason)
        assertTrue(streaks[1].isActive)
        assertEquals(resetAt, streaks[1].startUtc)
        // No negative or overlapping streaks.
        assertFalse(streaks[0].endUtc!!.isBefore(streaks[0].startUtc))
        assertFalse(streaks[1].startUtc.isBefore(streaks[0].endUtc!!))
    }

    @Test
    fun `FR-012 reset earlier than start is not a reset but offers correction`() = runBlocking {
        val (_, useCases, _) = setup()
        val start = now.minus(Duration.ofDays(2))
        useCases.start("t1", start, zone)
        val result = useCases.reset("t1", start.minus(Duration.ofHours(1)), zone)
        assertEquals(OpResult.Rejected(RejectReason.NOT_A_RESET_USE_CORRECTION), result)
        assertEquals(OpResult.Rejected(RejectReason.NOT_A_RESET_USE_CORRECTION), useCases.reset("t1", start, zone))
    }

    @Test
    fun `FR-012 reset without an active streak is rejected`() = runBlocking {
        val (_, useCases, _) = setup()
        assertEquals(OpResult.Rejected(RejectReason.NOT_STARTED), useCases.reset("t1", now.minus(Duration.ofHours(1)), zone))
    }

    @Test
    fun `FR-013 correct start edits the active start without recording a reset`() = runBlocking {
        val (repo, useCases, _) = setup()
        useCases.start("t1", now.minus(Duration.ofHours(2)), zone)
        val newStart = now.minus(Duration.ofDays(1))
        val result = useCases.correctStart("t1", newStart, zone)
        assertTrue(result is OpResult.Success)
        val streaks = repo.streaks()
        assertEquals(1, streaks.size)
        assertEquals(newStart, streaks.single().startUtc)
        assertTrue(ZoneId.of("UTC") == zone)
    }

    @Test
    fun `FR-013 correction that overlaps history needs confirmation then trims history`() = runBlocking {
        val (repo, useCases, _) = setup()
        val first = now.minus(Duration.ofDays(10))
        useCases.start("t1", first, zone)
        useCases.reset("t1", now.minus(Duration.ofDays(4)), zone) // history: [first, -4d]
        val tooEarly = now.minus(Duration.ofDays(6))
        val rejected = useCases.correctStart("t1", tooEarly, zone, confirmOverlapRemoval = false)
        assertEquals(OpResult.Rejected(RejectReason.OVERLAP_CONFIRMATION_REQUIRED), rejected)
        // Unchanged.
        assertEquals(2, repo.streaks().size)
        val accepted = useCases.correctStart("t1", tooEarly, zone, confirmOverlapRemoval = true)
        assertTrue(accepted is OpResult.Success)
        val streaks = repo.streaks().sortedBy { it.startUtc }
        assertEquals(2, streaks.size)
        assertEquals(tooEarly, streaks[0].endUtc) // trimmed
        assertEquals(tooEarly, streaks[1].startUtc) // corrected active start
        assertTrue(streaks[1].isActive)
        assertFalse(streaks.any { it.endReason == Streak.END_REASON_RESET && it.startUtc == now.minus(Duration.ofDays(4)) })
    }

    @Test
    fun `FR-013 correction past a whole streak deletes the overlapped streak on confirmation`() = runBlocking {
        val (repo, useCases, _) = setup()
        useCases.start("t1", now.minus(Duration.ofDays(20)), zone)
        useCases.reset("t1", now.minus(Duration.ofDays(10)), zone)
        useCases.reset("t1", now.minus(Duration.ofDays(5)), zone)
        // Now history: 20d->10d, 10d->5d, active from 5d ago.
        val accepted = useCases.correctStart("t1", now.minus(Duration.ofDays(12)), zone, confirmOverlapRemoval = true)
        assertTrue(accepted is OpResult.Success)
        val streaks = repo.streaks().sortedBy { it.startUtc }
        // The 10d->5d streak is fully inside the removed region and is deleted; 20d->10d is trimmed to 12d ago.
        assertEquals(2, streaks.size)
        assertEquals(now.minus(Duration.ofDays(12)), streaks[0].endUtc)
        assertEquals(now.minus(Duration.ofDays(12)), streaks[1].startUtc)
    }

    @Test
    fun `FR-013 correction later than now is rejected`() = runBlocking {
        val (_, useCases, _) = setup()
        useCases.start("t1", now.minus(Duration.ofDays(2)), zone)
        assertEquals(OpResult.Rejected(RejectReason.FUTURE_TIME), useCases.correctStart("t1", now.plusSeconds(1), zone))
    }

    @Test
    fun `FR-015 stop returns tracker to not started and keeps history`() = runBlocking {
        val (repo, useCases, _) = setup()
        val start = now.minus(Duration.ofDays(3))
        useCases.start("t1", start, zone)
        val stopAt = now.minus(Duration.ofHours(2))
        val result = useCases.stop("t1", stopAt, zone)
        assertTrue(result is OpResult.Success)
        val streak = repo.streaks().single()
        assertFalse(streak.isActive)
        assertEquals(stopAt, streak.endUtc)
        assertEquals(Streak.END_REASON_STOPPED, streak.endReason)
        // Cannot stop what is not started.
        assertEquals(OpResult.Rejected(RejectReason.NOT_STARTED), useCases.stop("t1", now, zone))
        // Can start again later.
        assertTrue(useCases.start("t1", now.minus(Duration.ofHours(1)), zone) is OpResult.Success)
        assertEquals(2, repo.streaks().size)
    }

    @Test
    fun `FR-014 undo reset restores streaks and notifies handler`() = runBlocking {
        val (repo, useCases, handler) = setup()
        val start = now.minus(Duration.ofDays(5))
        useCases.start("t1", start, zone)
        val resetAt = now.minus(Duration.ofDays(1))
        val result = useCases.reset("t1", resetAt, zone) as OpResult.Success
        val callsBefore = handler.calls
        useCases.undo(result.undo)
        val restored = repo.streaks().single()
        assertEquals(start, restored.startUtc)
        assertTrue(restored.isActive)
        assertEquals(callsBefore + 1, handler.calls)
    }

    @Test
    fun `FR-014 undo start and undo stop restore exactly`() = runBlocking {
        val (repo, useCases, _) = setup()
        val start = now.minus(Duration.ofDays(2))
        val startToken = (useCases.start("t1", start, zone) as OpResult.Success).undo
        useCases.undo(startToken)
        assertTrue(repo.streaks().isEmpty())

        useCases.start("t1", start, zone)
        val stopToken = (useCases.stop("t1", now.minus(Duration.ofHours(1)), zone) as OpResult.Success).undo
        useCases.undo(stopToken)
        assertTrue(repo.streaks().single().isActive)
    }

    @Test
    fun `FR-014 undo correction restores previous start and history`() = runBlocking {
        val (repo, useCases, _) = setup()
        useCases.start("t1", now.minus(Duration.ofDays(10)), zone)
        useCases.reset("t1", now.minus(Duration.ofDays(4)), zone)
        val before = repo.streaks().sortedBy { it.startUtc }
        val token = (useCases.correctStart("t1", now.minus(Duration.ofDays(6)), zone, confirmOverlapRemoval = true) as OpResult.Success).undo
        useCases.undo(token)
        val after = repo.streaks().sortedBy { it.startUtc }
        assertEquals(before.map { it.id to it.startUtc }, after.map { it.id to it.startUtc })
        assertEquals(before.map { it.endUtc }, after.map { it.endUtc })
    }

    @Test
    fun `FR-004 name validation trims limits and checks uniqueness case-insensitively`() {
        assertEquals(NameValidator.Result.Valid("Reddit"), NameValidator.validate("  Reddit  ", listOf("YouTube")))
        assertTrue(NameValidator.validate("", listOf()) is NameValidator.Result.Invalid)
        assertTrue(NameValidator.validate("   ", listOf()) is NameValidator.Result.Invalid)
        assertTrue(NameValidator.validate("a".repeat(40), listOf()) is NameValidator.Result.Valid)
        assertTrue(NameValidator.validate("a".repeat(41), listOf()) is NameValidator.Result.Invalid)
        assertTrue(NameValidator.validate("reddit", listOf("Reddit")) is NameValidator.Result.Invalid)
        // Renaming the same item to a different case is allowed.
        assertTrue(NameValidator.validate("REDDIT", listOf("Reddit"), excludeName = "Reddit") is NameValidator.Result.Valid)
    }

    @Test
    fun `FR-003 deletion planner removes all streaks of deleted trackers`() {
        val streaks = listOf(
            Streak("s1", "t1", now.minus(Duration.ofDays(1))),
            Streak("s2", "t2", now.minus(Duration.ofDays(1))),
            Streak("s3", "t1", now.minus(Duration.ofDays(5)), now.minus(Duration.ofDays(2))),
        )
        val toDelete = org.digitaldetox.domain.usecase.DeletionPlanner.streakIdsToDelete(streaks, setOf("t1"))
        assertEquals(setOf("s1", "s3"), toDelete)
    }
}
