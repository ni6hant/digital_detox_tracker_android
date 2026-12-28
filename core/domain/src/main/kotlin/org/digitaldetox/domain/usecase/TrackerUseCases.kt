package org.digitaldetox.domain.usecase

import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.repository.DomainEventHandler
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.time.Clock
import org.digitaldetox.domain.time.IdGenerator
import java.time.Instant
import java.time.ZoneId

enum class RejectReason {
    FUTURE_TIME,
    ALREADY_STARTED,
    NOT_STARTED,
    NOT_A_RESET_USE_CORRECTION,
    OVERLAP_CONFIRMATION_REQUIRED,
    NOT_FOUND,
}

/** Snapshot needed to undo an operation exactly (FR-014). */
data class UndoToken(
    val label: String,
    val trackerId: String,
    val before: List<Streak>,
    val after: List<Streak>,
)

sealed interface OpResult {
    data class Success(val undo: UndoToken) : OpResult
    data class Rejected(val reason: RejectReason) : OpResult
}

/**
 * All streak mutations (FR-010 to FR-015). Every mutation commits in one transaction and then notifies the handler.
 * Times are chosen by the user, now or in the past; future times are rejected.
 */
class TrackerUseCases(
    private val repository: TrackerRepository,
    private val clock: Clock,
    private val ids: IdGenerator,
) {
    var handler: DomainEventHandler = DomainEventHandler.None

    private fun isFuture(at: Instant, now: Instant): Boolean = at.isAfter(now)

    suspend fun start(trackerId: String, at: Instant, zone: ZoneId): OpResult {
        val now = clock.now()
        if (isFuture(at, now)) return OpResult.Rejected(RejectReason.FUTURE_TIME)
        val tracker = repository.trackers().firstOrNull { it.id == trackerId } ?: return OpResult.Rejected(RejectReason.NOT_FOUND)
        val streaks = repository.streaks().filter { it.trackerId == trackerId }
        if (streaks.any { it.isActive }) return OpResult.Rejected(RejectReason.ALREADY_STARTED)
        val created = Streak(id = ids.newId(), trackerId = tracker.id, startUtc = at, endUtc = null, startZone = zone.id, endReason = null)
        repository.writeStreaks(emptySet(), listOf(created))
        handler.onDataChanged()
        return OpResult.Success(UndoToken("start", trackerId, emptyList(), listOf(created)))
    }

    suspend fun reset(trackerId: String, at: Instant, zone: ZoneId): OpResult {
        val now = clock.now()
        if (isFuture(at, now)) return OpResult.Rejected(RejectReason.FUTURE_TIME)
        repository.trackers().firstOrNull { it.id == trackerId } ?: return OpResult.Rejected(RejectReason.NOT_FOUND)
        val active = repository.streaks().firstOrNull { it.trackerId == trackerId && it.isActive }
            ?: return OpResult.Rejected(RejectReason.NOT_STARTED)
        if (!at.isAfter(active.startUtc)) return OpResult.Rejected(RejectReason.NOT_A_RESET_USE_CORRECTION)
        val closed = active.copy(endUtc = at, endReason = Streak.END_REASON_RESET)
        val next = Streak(id = ids.newId(), trackerId = trackerId, startUtc = at, endUtc = null, startZone = zone.id)
        repository.writeStreaks(emptySet(), listOf(closed, next))
        handler.onDataChanged()
        return OpResult.Success(UndoToken("reset", trackerId, listOf(active), listOf(closed, next)))
    }

    suspend fun correctStart(trackerId: String, at: Instant, zone: ZoneId, confirmOverlapRemoval: Boolean = false): OpResult {
        val now = clock.now()
        if (isFuture(at, now)) return OpResult.Rejected(RejectReason.FUTURE_TIME)
        repository.trackers().firstOrNull { it.id == trackerId } ?: return OpResult.Rejected(RejectReason.NOT_FOUND)
        val all = repository.streaks().filter { it.trackerId == trackerId }
        val active = all.firstOrNull { it.isActive } ?: return OpResult.Rejected(RejectReason.NOT_STARTED)
        if (at == active.startUtc) return OpResult.Success(UndoToken("correct", trackerId, listOf(active), listOf(active)))

        val completed = all.filter { !it.isActive }
        val overlapped = completed.filter { previous ->
            val prevEnd = previous.endUtc!!
            prevEnd.isAfter(at) && previous.startUtc.isBefore(active.startUtc)
        }
        val corrected = active.copy(startUtc = at, startZone = zone.id)
        if (overlapped.isNotEmpty() && !confirmOverlapRemoval) {
            return OpResult.Rejected(RejectReason.OVERLAP_CONFIRMATION_REQUIRED)
        }
        val deleteIds = mutableSetOf<String>()
        val upserts = mutableListOf<Streak>()
        for (prev in overlapped) {
            val prevEnd = prev.endUtc!!
            if (!prev.startUtc.isBefore(at)) {
                // Fully inside the removed region: drop it.
                deleteIds += prev.id
            } else {
                // Partially overlapped: cut the history at the new start.
                upserts += prev.copy(endUtc = at)
            }
        }
        upserts += corrected
        repository.writeStreaks(deleteIds, upserts)
        handler.onDataChanged()
        return OpResult.Success(UndoToken("correct", trackerId, overlapped + active, upserts))
    }

    suspend fun stop(trackerId: String, at: Instant, zone: ZoneId): OpResult {
        val now = clock.now()
        if (isFuture(at, now)) return OpResult.Rejected(RejectReason.FUTURE_TIME)
        repository.trackers().firstOrNull { it.id == trackerId } ?: return OpResult.Rejected(RejectReason.NOT_FOUND)
        val active = repository.streaks().firstOrNull { it.trackerId == trackerId && it.isActive }
            ?: return OpResult.Rejected(RejectReason.NOT_STARTED)
        if (at.isBefore(active.startUtc)) return OpResult.Rejected(RejectReason.NOT_A_RESET_USE_CORRECTION)
        val closed = active.copy(endUtc = at, endReason = Streak.END_REASON_STOPPED)
        repository.writeStreaks(emptySet(), listOf(closed))
        handler.onDataChanged()
        return OpResult.Success(UndoToken("stop", trackerId, listOf(active), listOf(closed)))
    }

    /** Restores streaks and achievements exactly (FR-014). */
    suspend fun undo(token: UndoToken) {
        val afterIds = token.after.map { it.id }.toSet()
        repository.writeStreaks(afterIds, token.before)
        handler.onDataChanged()
    }
}

/** Name validation (FR-004): trimmed, 1-40 characters, unique within scope, case-insensitive. */
object NameValidator {
    const val MAX_LENGTH = 40

    sealed interface Result {
        data class Valid(val value: String) : Result
        data class Invalid(val message: String) : Result
    }

    fun validate(raw: String, existingNames: List<String>, excludeId: String? = null, excludeName: String? = null): Result {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Result.Invalid("Name cannot be empty")
        if (trimmed.length > MAX_LENGTH) return Result.Invalid("Name must be $MAX_LENGTH characters or fewer")
        val clash = existingNames.any { it.equals(trimmed, ignoreCase = true) && it != excludeName }
        if (clash) return Result.Invalid("That name is already in use")
        return Result.Valid(trimmed)
    }
}

/** FR-003 cascade: deleting a custom item removes its streaks, rules and pending reminders. */
object DeletionPlanner {
    fun streakIdsToDelete(streaks: List<Streak>, trackerIds: Set<String>): Set<String> =
        streaks.filter { it.trackerId in trackerIds }.map { it.id }.toSet()
}
