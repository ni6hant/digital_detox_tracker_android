package org.digitaldetox.domain.repository

import kotlinx.coroutines.flow.Flow
import org.digitaldetox.domain.model.AchievementUnlock
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.DailyState
import org.digitaldetox.domain.model.DeliveryLogEntry
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker

/** Persistence boundary for trackers, categories and streaks (ARCHITECTURE §3). */
interface TrackerRepository {
    fun observeCategories(): Flow<List<Category>>
    fun observeTrackers(): Flow<List<Tracker>>
    fun observeStreaks(): Flow<List<Streak>>
    suspend fun categories(): List<Category>
    suspend fun trackers(): List<Tracker>
    suspend fun streaks(): List<Streak>
    suspend fun upsertCategory(category: Category)
    suspend fun deleteCategory(id: String)
    suspend fun upsertTracker(tracker: Tracker)
    suspend fun deleteTracker(id: String)
    /** Writes streak rows in one transaction: deleteIds first, then upsert. */
    suspend fun writeStreaks(deleteIds: Set<String>, upsert: List<Streak>)
}

interface AchievementRepository {
    fun observeUnlocks(): Flow<List<AchievementUnlock>>
    suspend fun unlocks(): List<AchievementUnlock>
    suspend fun writeUnlocks(delete: List<Pair<String, String>>, upsert: List<AchievementUnlock>)
}

interface ReminderPreferencesRepository {
    fun observeSettings(): Flow<GlobalReminderSettings>
    suspend fun settings(): GlobalReminderSettings
    suspend fun updateSettings(settings: GlobalReminderSettings)
    fun observeRules(): Flow<List<ReminderRule>>
    suspend fun rules(): List<ReminderRule>
    suspend fun setRule(scopeType: ScopeType, scopeId: String, rule: ReminderRule?)
}

interface ReminderLogRepository {
    suspend fun deliveredKeys(): Set<String>
    suspend fun record(entries: List<DeliveryLogEntry>)
    suspend fun deliveredTodayCount(dayStart: java.time.Instant, dayEnd: java.time.Instant): Int
    suspend fun dailyState(): DailyState
    suspend fun setDailyState(state: DailyState)
    suspend fun recordDiagnostic(message: String)
    suspend fun diagnostics(): List<String>
}

/** "Tracker data changed": replan, evaluate achievements, refresh widget. Handlers are idempotent (ARCHITECTURE §3). */
interface DomainEventHandler {
    suspend fun onDataChanged()

    companion object {
        val None = object : DomainEventHandler {
            override suspend fun onDataChanged() = Unit
        }
    }
}

/** OS ports (ARCHITECTURE §3). */
interface ReminderScheduler {
    /** Replaces the single pending alarm. Null cancels it. */
    fun schedule(wakeAt: java.time.Instant?)
    fun cancel()
}

interface Notifier {
    fun post(notificationId: Int, kind: org.digitaldetox.domain.model.NotificationKind, title: String, body: String, showNamesOnLockScreen: Boolean)
}

/** FR-029: send a test notification (does not count toward the daily maximum or logs). */
interface ReminderTester {
    suspend fun sendTest()
}

/** Local content-free diagnostics and channel state for the delivery help page (FR-034, SRS §8). */
interface ReminderDiagnostics {
    suspend fun diagnostics(): List<String>
    fun isChannelBlocked(kind: org.digitaldetox.domain.model.NotificationKind): Boolean
}
