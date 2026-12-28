package org.digitaldetox.feature.trackers

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.reminder.ReminderPlanner
import org.digitaldetox.domain.reminder.RuleResolver
import org.digitaldetox.domain.repository.ReminderPreferencesRepository
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.time.Clock
import org.digitaldetox.domain.usecase.OpResult
import org.digitaldetox.domain.usecase.TrackerUseCases
import org.digitaldetox.domain.usecase.UndoToken
import java.time.Instant
import java.time.ZoneId

data class TrackerRow(
    val tracker: Tracker,
    val categoryName: String,
    val activeStreak: Streak?,
    val completedCount: Int,
    val restartedAfterReset: Boolean,
    val effectiveText: String,
    val nextReminder: Instant?,
)

data class CategoryGroup(val category: Category, val rows: List<TrackerRow>)

data class HomeUiState(
    val groups: List<CategoryGroup> = emptyList(),
    val loading: Boolean = true,
)

class TrackersViewModel(
    private val trackerRepository: TrackerRepository,
    private val preferences: ReminderPreferencesRepository,
    private val useCases: TrackerUseCases,
    private val clock: Clock,
    private val zoneProvider: () -> ZoneId,
) : ViewModel() {

    val state: StateFlow<HomeUiState> = combine(
        trackerRepository.observeCategories(),
        trackerRepository.observeTrackers(),
        trackerRepository.observeStreaks(),
        preferences.observeRules(),
        preferences.observeSettings(),
    ) { categories, trackers, streaks, rules, settings ->
        val now = clock.now()
        val zone = zoneProvider()
        val activeByTracker = streaks.filter { it.isActive }.associateBy { it.trackerId }
        val groups = categories.filter { !it.hidden }.sortedBy { it.sortOrder }.map { category ->
            val rows = trackers
                .filter { it.categoryId == category.id && !it.hidden }
                .sortedBy { it.sortOrder }
                .map { tracker ->
                    val active = activeByTracker[tracker.id]
                    val completed = streaks.filter { it.trackerId == tracker.id && !it.isActive }
                    TrackerRow(
                        tracker = tracker,
                        categoryName = category.name,
                        activeStreak = active,
                        completedCount = completed.size,
                        restartedAfterReset = active != null && completed.any { it.endReason == Streak.END_REASON_RESET },
                        effectiveText = RuleResolver.describeForTracker(tracker, category.name, settings, rules),
                        nextReminder = ReminderPlanner.nextForTracker(tracker, active, settings, rules, now, zone),
                    )
                }
            CategoryGroup(category, rows)
        }
        HomeUiState(groups, loading = false)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeUiState())

    fun now(): Instant = clock.now()
    fun zone(): ZoneId = zoneProvider()

    fun observeStreaks(trackerId: String): Flow<List<Streak>> =
        trackerRepository.observeStreaks().map { list -> list.filter { it.trackerId == trackerId } }

    suspend fun start(trackerId: String, at: Instant): OpResult = useCases.start(trackerId, at, zoneProvider())
    suspend fun reset(trackerId: String, at: Instant): OpResult = useCases.reset(trackerId, at, zoneProvider())
    suspend fun correctStart(trackerId: String, at: Instant, confirmOverlapRemoval: Boolean): OpResult =
        useCases.correctStart(trackerId, at, zoneProvider(), confirmOverlapRemoval)

    suspend fun stop(trackerId: String, at: Instant): OpResult = useCases.stop(trackerId, at, zoneProvider())
    suspend fun stopNow(trackerId: String): OpResult = useCases.stop(trackerId, clock.now(), zoneProvider())
    suspend fun undo(token: UndoToken) = useCases.undo(token)

    fun setCountsAsVideo(tracker: Tracker, enabled: Boolean) {
        viewModelScope.launch {
            trackerRepository.upsertTracker(tracker.copy(countsAsVideo = enabled))
            useCases.handler.onDataChanged()
        }
    }
}

class TrackersViewModelFactory(
    private val trackerRepository: TrackerRepository,
    private val preferences: ReminderPreferencesRepository,
    private val useCases: TrackerUseCases,
    private val clock: Clock,
    private val zoneProvider: () -> ZoneId,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        TrackersViewModel(trackerRepository, preferences, useCases, clock, zoneProvider) as T
}
