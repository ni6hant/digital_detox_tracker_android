package org.digitaldetox.platform.notifications

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.digitaldetox.domain.achievement.AchievementDefinitions
import org.digitaldetox.domain.achievement.AchievementEvaluator
import org.digitaldetox.domain.model.DailyState
import org.digitaldetox.domain.model.DeliveryLogEntry
import org.digitaldetox.domain.model.NotificationKind
import org.digitaldetox.domain.reminder.PendingAchievement
import org.digitaldetox.domain.reminder.PlannerInput
import org.digitaldetox.domain.reminder.ReminderLogView
import org.digitaldetox.domain.reminder.ReminderMessages
import org.digitaldetox.domain.reminder.ReminderPlanner
import org.digitaldetox.domain.repository.AchievementRepository
import org.digitaldetox.domain.repository.DomainEventHandler
import org.digitaldetox.domain.repository.Notifier
import org.digitaldetox.domain.repository.ReminderLogRepository
import org.digitaldetox.domain.repository.ReminderPreferencesRepository
import org.digitaldetox.domain.repository.ReminderScheduler
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.time.Clock
import java.time.Duration
import java.time.ZoneId

/**
 * Runs one reconcile pass: evaluate achievements, plan reminders, post due notifications,
 * log identities and replace the single pending alarm (ARCHITECTURE §6).
 * Serialised with a mutex; failures go to a content-free local diagnostic (SRS §8, SEC-006).
 */
class ReminderCoordinator(
    private val trackerRepository: TrackerRepository,
    private val achievementRepository: AchievementRepository,
    private val preferencesRepository: ReminderPreferencesRepository,
    private val logRepository: ReminderLogRepository,
    private val notifier: Notifier,
    private val scheduler: ReminderScheduler,
    private val clock: Clock,
    private val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() },
    private val extraHandlers: List<DomainEventHandler> = emptyList(),
) : DomainEventHandler {

    private val mutex = Mutex()

    override suspend fun onDataChanged() {
        reconcile()
    }

    /** Idempotent: safe to run from alarm, boot, time change, app start and data change. */
    suspend fun reconcile() {
        mutex.withLock {
            try {
                doReconcile()
            } catch (t: Throwable) {
                runCatching { logRepository.recordDiagnostic("reconcile failed: ${t.javaClass.simpleName}") }
            }
        }
    }

    suspend fun sendTestNotification() {
        val settings = preferencesRepository.settings()
        notifier.post(
            notificationId = AndroidNotifier.idFor("test|${clock.now().epochSecond}"),
            kind = NotificationKind.TEST,
            title = ReminderMessages.TITLE_TEST,
            body = ReminderMessages.testMessage(),
            showNamesOnLockScreen = settings.showTrackerNamesOnLockScreen,
        )
    }

    suspend fun diagnostics(): List<String> = logRepository.diagnostics()

    private suspend fun doReconcile() {
        val now = clock.now()
        val zone = zoneProvider()
        val settings = preferencesRepository.settings()

        // FR-020: with the master switch off nothing is posted and no reminder alarm stays pending.
        if (!settings.masterEnabled) {
            scheduler.cancel()
            return
        }

        val categories = trackerRepository.categories()
        val trackers = trackerRepository.trackers()
        val streaks = trackerRepository.streaks()
        val activeStreaks = streaks.filter { it.isActive }
        val rules = preferencesRepository.rules()

        // FR-043: evaluate achievements from elapsed time, revoke unlocks that are no longer justified (undo/correction).
        val existingUnlocks = achievementRepository.unlocks()
        val existingKeys = existingUnlocks.map { it.achievementId to it.scopeId }.toSet()
        val newUnlocks = AchievementEvaluator.evaluate(AchievementDefinitions.all, categories, trackers, streaks, existingKeys, now, zone)
        if (newUnlocks.isNotEmpty()) achievementRepository.writeUnlocks(emptyList(), newUnlocks)
        val revoked = AchievementEvaluator.revokeUnjustified(AchievementDefinitions.all, categories, trackers, streaks, existingKeys, now, zone)
        if (revoked.isNotEmpty()) achievementRepository.writeUnlocks(revoked, emptyList())
        val allUnlocks = existingUnlocks.filterNot { (it.achievementId to it.scopeId) in revoked } + newUnlocks

        val delivered = logRepository.deliveredKeys()
        val pendingAchievements = allUnlocks.mapNotNull { unlock ->
            val key = ReminderPlanner.achievementKey(unlock.achievementId, unlock.scopeId)
            if (key in delivered) return@mapNotNull null
            val def = AchievementDefinitions.all.firstOrNull { it.id == unlock.achievementId } ?: return@mapNotNull null
            PendingAchievement(
                achievementId = unlock.achievementId,
                scopeId = unlock.scopeId,
                title = AchievementEvaluator.displayTitle(def, unlock.scopeId, categories),
                description = def.description,
                unlockedAt = unlock.unlockedAt,
            )
        }

        val dayStart = now.atZone(zone).toLocalDate().atStartOfDay(zone).toInstant()
        val dayEnd = dayStart.plus(Duration.ofDays(1))
        val deliveredToday = logRepository.deliveredTodayCount(dayStart, dayEnd)

        val plan = ReminderPlanner.plan(
            PlannerInput(
                now = now,
                zone = zone,
                categories = categories,
                trackers = trackers,
                activeStreaks = activeStreaks,
                settings = settings,
                rules = rules,
                log = ReminderLogView(delivered, deliveredToday, settings.lastRecurringTemplateIndex),
                pendingAchievements = pendingAchievements,
            ),
        )

        val entries = mutableListOf<DeliveryLogEntry>()
        var newTemplateIndex: Int? = null
        for (notification in plan.due) {
            try {
                notifier.post(
                    notificationId = AndroidNotifier.idFor(notification.notificationKey),
                    kind = notification.kind,
                    title = notification.title,
                    body = notification.body,
                    showNamesOnLockScreen = settings.showTrackerNamesOnLockScreen,
                )
                entries += DeliveryLogEntry(notification.notificationKey, now, notification.kind.name, countsTowardDaily = true)
                entries += notification.eventKeys.map { DeliveryLogEntry(it, now, notification.kind.name, countsTowardDaily = false) }
                notification.templateIndex?.let { newTemplateIndex = it }
            } catch (t: Throwable) {
                // Posting failed: nothing is logged, so the event is retried at the next reconcile.
                logRepository.recordDiagnostic("post failed: ${t.javaClass.simpleName}")
            }
        }
        for (key in plan.suppressedEventKeys) {
            entries += DeliveryLogEntry(key, now, "suppressed", countsTowardDaily = false)
        }
        logRepository.record(entries)

        val today = now.atZone(zone).toLocalDate().toString()
        val previousState = logRepository.dailyState()
        val overflowSentToday = plan.due.any { it.kind == NotificationKind.OVERFLOW }
        logRepository.setDailyState(
            previousState.copy(
                overflowSummarySentOn = if (overflowSentToday) today else previousState.overflowSummarySentOn,
                lastTemplateIndex = newTemplateIndex ?: previousState.lastTemplateIndex,
                lastReconcileAt = now,
            ),
        )
        if (newTemplateIndex != null && newTemplateIndex != settings.lastRecurringTemplateIndex) {
            preferencesRepository.updateSettings(settings.copy(lastRecurringTemplateIndex = newTemplateIndex))
        }

        // Replace the single pending alarm (or cancel it when nothing is pending).
        scheduler.schedule(plan.nextWake)

        // Widget refresh and other handlers are idempotent.
        extraHandlers.forEach { it.onDataChanged() }
    }

    companion object {
        fun emptyState() = DailyState()
    }
}
