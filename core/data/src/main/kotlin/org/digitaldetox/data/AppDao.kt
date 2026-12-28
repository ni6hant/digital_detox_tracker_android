package org.digitaldetox.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("SELECT * FROM trackers ORDER BY sortOrder, name")
    fun observeTrackers(): Flow<List<TrackerEntity>>

    @Query("SELECT * FROM streaks ORDER BY startUtc DESC")
    fun observeStreaks(): Flow<List<StreakEntity>>

    @Query("SELECT * FROM categories ORDER BY sortOrder, name")
    suspend fun categories(): List<CategoryEntity>

    @Query("SELECT * FROM trackers ORDER BY sortOrder, name")
    suspend fun trackers(): List<TrackerEntity>

    @Query("SELECT * FROM streaks ORDER BY startUtc DESC")
    suspend fun streaks(): List<StreakEntity>

    @Upsert
    suspend fun upsertCategory(category: CategoryEntity)

    @Query("DELETE FROM categories WHERE id = :id")
    suspend fun deleteCategory(id: String)

    @Upsert
    suspend fun upsertTracker(tracker: TrackerEntity)

    @Query("DELETE FROM trackers WHERE id = :id")
    suspend fun deleteTracker(id: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertStreaks(streaks: List<StreakEntity>)

    @Query("DELETE FROM streaks WHERE id IN (:ids)")
    suspend fun deleteStreaks(ids: List<String>)

    @Transaction
    suspend fun writeStreaks(deleteIds: List<String>, upsert: List<StreakEntity>) {
        if (deleteIds.isNotEmpty()) deleteStreaks(deleteIds)
        if (upsert.isNotEmpty()) insertStreaks(upsert)
    }

    @Query("SELECT * FROM reminder_rules")
    fun observeRules(): Flow<List<ReminderRuleEntity>>

    @Query("SELECT * FROM reminder_rules")
    suspend fun rules(): List<ReminderRuleEntity>

    @Upsert
    suspend fun upsertRule(rule: ReminderRuleEntity)

    @Query("DELETE FROM reminder_rules WHERE scopeType = :scopeType AND scopeId = :scopeId")
    suspend fun deleteRule(scopeType: String, scopeId: String)

    @Query("SELECT * FROM achievement_unlocks")
    fun observeUnlocks(): Flow<List<AchievementUnlockEntity>>

    @Query("SELECT * FROM achievement_unlocks")
    suspend fun unlocks(): List<AchievementUnlockEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertUnlocks(unlocks: List<AchievementUnlockEntity>)

    @Query("DELETE FROM achievement_unlocks WHERE achievementId = :achievementId AND scopeId = :scopeId")
    suspend fun deleteUnlock(achievementId: String, scopeId: String)

    @Transaction
    suspend fun writeUnlocks(delete: List<Pair<String, String>>, upsert: List<AchievementUnlockEntity>) {
        for ((achievementId, scopeId) in delete) deleteUnlock(achievementId, scopeId)
        if (upsert.isNotEmpty()) insertUnlocks(upsert)
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertLog(entries: List<DeliveryLogEntity>)

    @Query("SELECT dedupeKey FROM delivery_log")
    suspend fun deliveredKeys(): List<String>

    @Query("SELECT COUNT(*) FROM delivery_log WHERE countsTowardDaily = 1 AND deliveredAt >= :dayStart AND deliveredAt < :dayEnd")
    suspend fun deliveredTodayCount(dayStart: Long, dayEnd: Long): Int

    @Query("DELETE FROM delivery_log WHERE deliveredAt < :before")
    suspend fun pruneLog(before: Long)

    @Query("SELECT value FROM meta WHERE `key` = :key")
    suspend fun meta(key: String): String?

    @Upsert
    suspend fun setMeta(meta: MetaEntity)

    @Insert
    suspend fun insertDiagnostic(diagnostic: DiagnosticEntity)

    @Query("SELECT message FROM diagnostics ORDER BY at DESC LIMIT 50")
    suspend fun diagnostics(): List<String>
}
