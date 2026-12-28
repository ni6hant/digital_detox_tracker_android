package org.digitaldetox.app

import android.content.Context
import org.digitaldetox.data.AppDatabase
import org.digitaldetox.data.DefaultReminderPreferencesRepository
import org.digitaldetox.data.RoomAchievementRepository
import org.digitaldetox.data.RoomReminderLogRepository
import org.digitaldetox.data.RoomTrackerRepository
import org.digitaldetox.data.Seeder
import org.digitaldetox.domain.time.Clock
import org.digitaldetox.domain.time.SystemClock
import org.digitaldetox.domain.time.UuidIdGenerator
import org.digitaldetox.domain.usecase.TrackerUseCases
import org.digitaldetox.domain.widget.LatestVideoStreakProvider
import org.digitaldetox.feature.achievements.AchievementsViewModelFactory
import org.digitaldetox.feature.reminders.RemindersViewModelFactory
import org.digitaldetox.feature.settings.SettingsViewModelFactory
import org.digitaldetox.feature.trackers.TrackersViewModelFactory
import org.digitaldetox.platform.notifications.AndroidNotifier
import org.digitaldetox.platform.notifications.AndroidReminderScheduler
import org.digitaldetox.platform.notifications.AndroidReminderServices
import org.digitaldetox.platform.notifications.CoordinatorLocator
import org.digitaldetox.platform.notifications.NotificationChannels
import org.digitaldetox.platform.notifications.ReminderCoordinator
import org.digitaldetox.platform.notifications.ReminderWork
import org.digitaldetox.platform.widget.WidgetLocator
import org.digitaldetox.platform.widget.WidgetRefreshHandler
import java.time.ZoneId

/**
 * Small manual dependency container (ARCHITECTURE §1 allows this when Hilt is unavailable for the toolchain:
 * Hilt/KSP artifacts were not in the offline cache, so constructor injection with this container is used).
 */
class AppGraph(context: Context) {
    val appContext: Context = context.applicationContext
    val database: AppDatabase = AppDatabase.create(appContext)
    val trackerRepository = RoomTrackerRepository(database)
    val achievementRepository = RoomAchievementRepository(database)
    val preferencesRepository = DefaultReminderPreferencesRepository(appContext, database)
    val logRepository = RoomReminderLogRepository(database)

    val clock: Clock = if (BuildConfig.DEBUG) DebugClock(appContext, SystemClock) else SystemClock
    val zoneProvider: () -> ZoneId = { ZoneId.systemDefault() }

    val useCases = TrackerUseCases(trackerRepository, clock, UuidIdGenerator)
    val notifier = AndroidNotifier(appContext)
    val scheduler = AndroidReminderScheduler(appContext)
    val widgetProvider = LatestVideoStreakProvider(trackerRepository)
    val widgetHandler = WidgetRefreshHandler(appContext)
    val coordinator = ReminderCoordinator(
        trackerRepository = trackerRepository,
        achievementRepository = achievementRepository,
        preferencesRepository = preferencesRepository,
        logRepository = logRepository,
        notifier = notifier,
        scheduler = scheduler,
        clock = clock,
        zoneProvider = zoneProvider,
        extraHandlers = listOf(widgetHandler),
    )
    val reminderServices = AndroidReminderServices(appContext, coordinator)

    val trackersViewModelFactory = TrackersViewModelFactory(trackerRepository, preferencesRepository, useCases, clock, zoneProvider)
    val remindersViewModelFactory = RemindersViewModelFactory(trackerRepository, preferencesRepository, reminderServices, reminderServices, clock, zoneProvider)
    val achievementsViewModelFactory = AchievementsViewModelFactory(achievementRepository, trackerRepository)
    val settingsViewModelFactory = SettingsViewModelFactory(trackerRepository, useCases)

    fun initialize() {
        WidgetLocator.provider = widgetProvider
        CoordinatorLocator.coordinator = coordinator
        useCases.handler = coordinator
        NotificationChannels.createAll(appContext)
        runCatching { ReminderWork.schedule(appContext) }
    }

    /** Runs on app start: seed built-ins if missing, then run an idempotent reconcile pass (FR-001, FR-033). */
    suspend fun onAppStart() {
        try {
            Seeder(database.dao()).seedIfNeeded()
        } catch (t: Throwable) {
            logRepository.recordDiagnostic("seed failed: ${t.javaClass.simpleName}")
        }
        coordinator.reconcile()
    }
}
