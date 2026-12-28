package org.digitaldetox.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.digitaldetox.domain.model.AchievementUnlock
import org.digitaldetox.domain.model.Category
import org.digitaldetox.domain.model.DailyState
import org.digitaldetox.domain.model.DeliveryLogEntry
import org.digitaldetox.domain.model.GlobalReminderSettings
import org.digitaldetox.domain.model.Milestone
import org.digitaldetox.domain.model.ReminderRule
import org.digitaldetox.domain.model.RuleMode
import org.digitaldetox.domain.model.ScopeType
import org.digitaldetox.domain.model.Streak
import org.digitaldetox.domain.model.Tracker
import org.digitaldetox.domain.repository.AchievementRepository
import org.digitaldetox.domain.repository.ReminderLogRepository
import org.digitaldetox.domain.repository.ReminderPreferencesRepository
import org.digitaldetox.domain.repository.TrackerRepository
import java.io.IOException
import java.time.Instant
import java.time.LocalTime

private val Context.reminderDataStore: DataStore<Preferences> by preferencesDataStore(name = "reminder_settings")

class RoomTrackerRepository(private val db: AppDatabase) : TrackerRepository {
    private val dao = db.dao()

    override fun observeCategories(): Flow<List<Category>> = dao.observeCategories().map { list -> list.map { it.toDomain() } }
    override fun observeTrackers(): Flow<List<Tracker>> = dao.observeTrackers().map { list -> list.map { it.toDomain() } }
    override fun observeStreaks(): Flow<List<Streak>> = dao.observeStreaks().map { list -> list.map { it.toDomain() } }

    override suspend fun categories(): List<Category> = dao.categories().map { it.toDomain() }
    override suspend fun trackers(): List<Tracker> = dao.trackers().map { it.toDomain() }
    override suspend fun streaks(): List<Streak> = dao.streaks().map { it.toDomain() }

    override suspend fun upsertCategory(category: Category) = dao.upsertCategory(category.toEntity())

    override suspend fun deleteCategory(id: String) = db.withTransaction {
        val trackerIds = dao.trackers().filter { it.categoryId == id }.map { it.id }
        for (trackerId in trackerIds) {
            dao.writeStreaks(dao.streaks().filter { it.trackerId == trackerId }.map { it.id }, emptyList())
            dao.deleteRule(ScopeType.TRACKER.name, trackerId)
            dao.deleteTracker(trackerId)
        }
        dao.deleteRule(ScopeType.CATEGORY.name, id)
        dao.deleteCategory(id)
    }

    override suspend fun upsertTracker(tracker: Tracker) = dao.upsertTracker(tracker.toEntity())

    override suspend fun deleteTracker(id: String) = db.withTransaction {
        dao.writeStreaks(dao.streaks().filter { it.trackerId == id }.map { it.id }, emptyList())
        dao.deleteRule(ScopeType.TRACKER.name, id)
        dao.deleteTracker(id)
    }

    override suspend fun writeStreaks(deleteIds: Set<String>, upsert: List<Streak>) {
        dao.writeStreaks(deleteIds.toList(), upsert.map { it.toEntity() })
    }
}

class RoomAchievementRepository(private val db: AppDatabase) : AchievementRepository {
    private val dao = db.dao()
    override fun observeUnlocks(): Flow<List<AchievementUnlock>> = dao.observeUnlocks().map { list ->
        list.map { AchievementUnlock(it.achievementId, it.scopeId, Instant.ofEpochMilli(it.unlockedAt), it.streakId) }
    }

    override suspend fun unlocks(): List<AchievementUnlock> =
        dao.unlocks().map { AchievementUnlock(it.achievementId, it.scopeId, Instant.ofEpochMilli(it.unlockedAt), it.streakId) }

    override suspend fun writeUnlocks(delete: List<Pair<String, String>>, upsert: List<AchievementUnlock>) {
        dao.writeUnlocks(delete, upsert.map { AchievementUnlockEntity(it.achievementId, it.scopeId, it.unlockedAt.toEpochMilli(), it.streakId) })
    }
}

class DefaultReminderPreferencesRepository(
    private val context: Context,
    private val db: AppDatabase,
) : ReminderPreferencesRepository {
    private val dao = db.dao()
    private val store get() = context.applicationContext.reminderDataStore

    private object Keys {
        val master = booleanPreferencesKey("master_enabled")
        val recurring = booleanPreferencesKey("recurring_enabled")
        val milestones = booleanPreferencesKey("milestones_enabled")
        val achievements = booleanPreferencesKey("achievements_enabled")
        val summary = booleanPreferencesKey("summary_enabled")
        val quietEnabled = booleanPreferencesKey("quiet_enabled")
        val quietStart = stringPreferencesKey("quiet_start")
        val quietEnd = stringPreferencesKey("quiet_end")
        val dailyMax = intPreferencesKey("daily_max")
        val summaryTime = stringPreferencesKey("summary_time")
        val pauseAll = longPreferencesKey("pause_all_until")
        val lockNames = booleanPreferencesKey("lock_screen_names")
        val lastTemplate = intPreferencesKey("last_template_index")
        val defaultSchedule = stringPreferencesKey("default_schedule")
        val defaultMilestones = stringPreferencesKey("default_milestones")
    }

    private fun mapPreferences(p: Preferences): GlobalReminderSettings {
        val defaults = GlobalReminderSettings()
        val schedule = p[Keys.defaultSchedule]?.let { RulePayloadCodec.decodeSchedule(it) } ?: defaults.defaultRule.schedule
        val milestones = p[Keys.defaultMilestones]?.split(",")?.mapNotNull { key -> Milestone.entries.firstOrNull { it.key == key } }?.toSet()
            ?: defaults.defaultRule.milestones
        return GlobalReminderSettings(
            masterEnabled = p[Keys.master] ?: defaults.masterEnabled,
            recurringEnabled = p[Keys.recurring] ?: defaults.recurringEnabled,
            milestonesEnabled = p[Keys.milestones] ?: defaults.milestonesEnabled,
            achievementsEnabled = p[Keys.achievements] ?: defaults.achievementsEnabled,
            summaryEnabled = p[Keys.summary] ?: defaults.summaryEnabled,
            quietHoursEnabled = p[Keys.quietEnabled] ?: defaults.quietHoursEnabled,
            quietStart = p[Keys.quietStart]?.let(::parseTime) ?: defaults.quietStart,
            quietEnd = p[Keys.quietEnd]?.let(::parseTime) ?: defaults.quietEnd,
            dailyMax = (p[Keys.dailyMax] ?: defaults.dailyMax).coerceIn(GlobalReminderSettings.MIN_DAILY_MAX, GlobalReminderSettings.MAX_DAILY_MAX),
            summaryTime = p[Keys.summaryTime]?.let(::parseTime) ?: defaults.summaryTime,
            pauseAllUntil = p[Keys.pauseAll]?.takeIf { it > 0 }?.let { Instant.ofEpochMilli(it) },
            showTrackerNamesOnLockScreen = p[Keys.lockNames] ?: defaults.showTrackerNamesOnLockScreen,
            lastRecurringTemplateIndex = p[Keys.lastTemplate]?.takeIf { it >= 0 },
            defaultRule = ReminderRule(
                scopeType = ScopeType.GLOBAL,
                scopeId = GlobalReminderSettings.GLOBAL_SCOPE_ID,
                mode = RuleMode.CUSTOM,
                schedule = schedule,
                milestones = milestones,
            ),
        )
    }

    private fun parseTime(raw: String): LocalTime? = runCatching {
        val (h, m) = raw.split(":", limit = 2)
        LocalTime.of(h.toInt(), m.toInt())
    }.getOrNull()

    private fun formatTime(t: LocalTime): String = String.format(java.util.Locale.US, "%02d:%02d", t.hour, t.minute)

    override fun observeSettings(): Flow<GlobalReminderSettings> = store.data
        .catch { e -> if (e is IOException) emit(androidx.datastore.preferences.core.emptyPreferences()) else throw e }
        .map { mapPreferences(it) }

    override suspend fun settings(): GlobalReminderSettings = observeSettings().first()

    override suspend fun updateSettings(settings: GlobalReminderSettings) {
        store.edit { p ->
            p[Keys.master] = settings.masterEnabled
            p[Keys.recurring] = settings.recurringEnabled
            p[Keys.milestones] = settings.milestonesEnabled
            p[Keys.achievements] = settings.achievementsEnabled
            p[Keys.summary] = settings.summaryEnabled
            p[Keys.quietEnabled] = settings.quietHoursEnabled
            p[Keys.quietStart] = formatTime(settings.quietStart)
            p[Keys.quietEnd] = formatTime(settings.quietEnd)
            p[Keys.dailyMax] = settings.dailyMax.coerceIn(GlobalReminderSettings.MIN_DAILY_MAX, GlobalReminderSettings.MAX_DAILY_MAX)
            p[Keys.summaryTime] = formatTime(settings.summaryTime)
            p[Keys.pauseAll] = settings.pauseAllUntil?.toEpochMilli() ?: 0L
            p[Keys.lockNames] = settings.showTrackerNamesOnLockScreen
            p[Keys.lastTemplate] = settings.lastRecurringTemplateIndex ?: -1
            p[Keys.defaultSchedule] = RulePayloadCodec.encodeSchedule(settings.defaultRule.schedule)
            p[Keys.defaultMilestones] = settings.defaultRule.milestones.joinToString(",") { it.key }
        }
    }

    override fun observeRules(): Flow<List<ReminderRule>> = dao.observeRules().map { list ->
        list.mapNotNull { RulePayloadCodec.decode(it) }.filter { it.mode != RuleMode.INHERIT }
    }

    override suspend fun rules(): List<ReminderRule> =
        dao.rules().mapNotNull { RulePayloadCodec.decode(it) }.filter { it.mode != RuleMode.INHERIT }

    override suspend fun setRule(scopeType: ScopeType, scopeId: String, rule: ReminderRule?) {
        if (rule == null || rule.mode == RuleMode.INHERIT) {
            dao.deleteRule(scopeType.name, scopeId)
        } else {
            dao.upsertRule(
                ReminderRuleEntity(
                    scopeType = scopeType.name,
                    scopeId = scopeId,
                    mode = rule.mode.name,
                    payloadVersion = RulePayloadCodec.VERSION,
                    payload = RulePayloadCodec.encode(rule),
                    pausedUntil = rule.pausedUntil?.toEpochMilli(),
                ),
            )
        }
    }
}

class RoomReminderLogRepository(private val db: AppDatabase) : ReminderLogRepository {
    private val dao = db.dao()

    override suspend fun deliveredKeys(): Set<String> = dao.deliveredKeys().toSet()

    override suspend fun record(entries: List<DeliveryLogEntry>) {
        if (entries.isEmpty()) return
        dao.insertLog(entries.map { DeliveryLogEntity(it.dedupeKey, it.deliveredAt.toEpochMilli(), it.kind, it.countsTowardDaily) })
    }

    override suspend fun deliveredTodayCount(dayStart: Instant, dayEnd: Instant): Int =
        dao.deliveredTodayCount(dayStart.toEpochMilli(), dayEnd.toEpochMilli())

    override suspend fun dailyState(): DailyState = DailyState(
        overflowSummarySentOn = dao.meta("overflowSummarySentOn"),
        lastTemplateIndex = dao.meta("lastTemplateIndex")?.toIntOrNull(),
        lastReconcileAt = dao.meta("lastReconcileAt")?.toLongOrNull()?.let { Instant.ofEpochMilli(it) },
    )

    override suspend fun setDailyState(state: DailyState) {
        state.overflowSummarySentOn?.let { dao.setMeta(MetaEntity("overflowSummarySentOn", it)) }
        state.lastTemplateIndex?.let { dao.setMeta(MetaEntity("lastTemplateIndex", it.toString())) }
        state.lastReconcileAt?.let { dao.setMeta(MetaEntity("lastReconcileAt", it.toEpochMilli().toString())) }
    }

    override suspend fun recordDiagnostic(message: String) {
        dao.insertDiagnostic(DiagnosticEntity(at = System.currentTimeMillis(), message = message))
    }

    override suspend fun diagnostics(): List<String> = dao.diagnostics()
}

internal fun CategoryEntity.toDomain() = Category(id, name, sortOrder, builtin, hidden)
internal fun Category.toEntity() = CategoryEntity(id, name, sortOrder, builtin, hidden)
internal fun TrackerEntity.toDomain() = Tracker(id, categoryId, name, sortOrder, builtin, hidden, countsAsVideo)
internal fun Tracker.toEntity() = TrackerEntity(id, categoryId, name, sortOrder, builtin, hidden, countsAsVideo)
internal fun StreakEntity.toDomain() = Streak(id, trackerId, Instant.ofEpochMilli(startUtc), endUtc?.let { Instant.ofEpochMilli(it) }, startZone, endReason)
internal fun Streak.toEntity() = StreakEntity(id, trackerId, startUtc.toEpochMilli(), endUtc?.toEpochMilli(), startZone, endReason, if (endUtc == null) trackerId else null)
