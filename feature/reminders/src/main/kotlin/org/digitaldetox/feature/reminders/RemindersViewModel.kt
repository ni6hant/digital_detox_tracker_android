package org.digitaldetox.feature.reminders

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.reminder.ReminderMessages
import org.digitaldetox.domain.reminder.ReminderPlanner
import org.digitaldetox.domain.reminder.RuleResolver
import org.digitaldetox.domain.repository.ReminderDiagnostics
import org.digitaldetox.domain.repository.ReminderPreferencesRepository
import org.digitaldetox.domain.repository.ReminderTester
import org.digitaldetox.domain.repository.TrackerRepository
import org.digitaldetox.domain.time.Clock
import java.time.Instant
import java.time.ZoneId

data class ScopeSummary(
    val scopeType: ScopeType,
    val scopeId: String,
    val name: String,
    val mode: String,
    val effectiveText: String,
    val nextReminder: Instant?,
)

data class RemindersUiState(
    val settings: GlobalReminderSettings = GlobalReminderSettings(),
    val rules: List<ReminderRule> = emptyList(),
    val scopes: List<ScopeSummary> = emptyList(),
    val blockedChannels: List<String> = emptyList(),
)

class RemindersViewModel(
    private val trackerRepository: TrackerRepository,
    private val preferences: ReminderPreferencesRepository,
    private val tester: ReminderTester,
    private val diagnostics: ReminderDiagnostics,
    private val clock: Clock,
    private val zoneProvider: () -> ZoneId,
) : ViewModel() {

    private val tick = kotlinx.coroutines.flow.MutableStateFlow(0)

    val state: StateFlow<RemindersUiState> = combine(
        preferences.observeSettings(),
        preferences.observeRules(),
        trackerRepository.observeCategories(),
        trackerRepository.observeTrackers(),
        trackerRepository.observeStreaks(),
        tick,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val settings = values[0] as GlobalReminderSettings
        @Suppress("UNCHECKED_CAST")
        val rules = values[1] as List<ReminderRule>
        @Suppress("UNCHECKED_CAST")
        val categories = values[2] as List<org.digitaldetox.domain.model.Category>
        @Suppress("UNCHECKED_CAST")
        val trackers = values[3] as List<org.digitaldetox.domain.model.Tracker>
        @Suppress("UNCHECKED_CAST")
        val streaks = values[4] as List<org.digitaldetox.domain.model.Streak>
        val now = clock.now()
        val zone = zoneProvider()
        val active = streaks.filter { it.isActive }.associateBy { it.trackerId }
        val scopes = mutableListOf<ScopeSummary>()

        // Category scopes
        for (category in categories.filter { !it.hidden }.sortedBy { it.sortOrder }) {
            val explicit = rules.firstOrNull { it.scopeType == ScopeType.CATEGORY && it.scopeId == category.id }
            val effective = RuleResolver.effectiveCategoryRule(category.id, settings, rules)
            val text = when (explicit?.mode) {
                org.digitaldetox.domain.model.RuleMode.CUSTOM -> "Custom: " + RuleResolver.describeRule(explicit)
                org.digitaldetox.domain.model.RuleMode.OFF -> "Off"
                else -> "Inherited from default: " + RuleResolver.describeRule(settings.defaultRule)
            }
            val memberTrackers = trackers.filter { it.categoryId == category.id && !it.hidden }
            val next = memberTrackers.mapNotNull { t ->
                if (effective.mode == org.digitaldetox.domain.model.RuleMode.OFF) null
                else ReminderPlanner.nextForTracker(t, active[t.id], settings, rules, now, zone)
            }.minOrNull()
            scopes += ScopeSummary(ScopeType.CATEGORY, category.id, category.name, explicit?.mode?.name ?: "INHERIT", text, next)
        }
        // Tracker scopes
        for (category in categories.filter { !it.hidden }.sortedBy { it.sortOrder }) {
            for (tracker in trackers.filter { it.categoryId == category.id && !it.hidden }.sortedBy { it.sortOrder }) {
                val explicit = rules.firstOrNull { it.scopeType == ScopeType.TRACKER && it.scopeId == tracker.id }
                scopes += ScopeSummary(
                    scopeType = ScopeType.TRACKER,
                    scopeId = tracker.id,
                    name = "${category.name} · ${tracker.name}",
                    mode = explicit?.mode?.name ?: "INHERIT",
                    effectiveText = RuleResolver.describeForTracker(tracker, category.name, settings, rules),
                    nextReminder = ReminderPlanner.nextForTracker(tracker, active[tracker.id], settings, rules, now, zone),
                )
            }
        }
        val blocked = org.digitaldetox.domain.model.NotificationKind.entries.filter { kind ->
            kind != org.digitaldetox.domain.model.NotificationKind.OVERFLOW && diagnostics.isChannelBlocked(kind)
        }.map { it.name }
        RemindersUiState(settings, rules, scopes, blocked)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RemindersUiState())

    fun now(): Instant = clock.now()
    fun zone(): ZoneId = zoneProvider()

    fun updateSettings(transform: (GlobalReminderSettings) -> GlobalReminderSettings) {
        viewModelScope.launch {
            val current = preferences.settings()
            preferences.updateSettings(transform(current))
            tick.value++
        }
    }

    fun setRule(scopeType: ScopeType, scopeId: String, rule: ReminderRule?) {
        viewModelScope.launch {
            preferences.setRule(scopeType, scopeId, rule)
            tick.value++
        }
    }

    fun previewSample(): Pair<String, String> {
        val settings = state.value.settings
        val (body, _) = ReminderMessages.recurring("preview", "Reddit", "3 days", settings.lastRecurringTemplateIndex)
        return ReminderMessages.TITLE_RECURRING to body
    }

    fun sendTest(onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching { tester.sendTest() }.isSuccess
            onDone(ok)
        }
    }

    fun loadDiagnostics(onResult: (List<String>) -> Unit) {
        viewModelScope.launch { onResult(runCatching { diagnostics.diagnostics() }.getOrDefault(emptyList())) }
    }
}

class RemindersViewModelFactory(
    private val trackerRepository: TrackerRepository,
    private val preferences: ReminderPreferencesRepository,
    private val tester: ReminderTester,
    private val diagnostics: ReminderDiagnostics,
    private val clock: Clock,
    private val zoneProvider: () -> ZoneId,
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T =
        RemindersViewModel(trackerRepository, preferences, tester, diagnostics, clock, zoneProvider) as T
}
