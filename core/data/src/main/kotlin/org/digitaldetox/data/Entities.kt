package org.digitaldetox.data

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: String,
    val name: String,
    val sortOrder: Int,
    val builtin: Boolean,
    val hidden: Boolean,
)

@Entity(
    tableName = "trackers",
    foreignKeys = [ForeignKey(
        entity = CategoryEntity::class,
        parentColumns = ["id"],
        childColumns = ["categoryId"],
        onDelete = ForeignKey.NO_ACTION,
    )],
    indices = [Index("categoryId")],
)
data class TrackerEntity(
    @PrimaryKey val id: String,
    val categoryId: String,
    val name: String,
    val sortOrder: Int,
    val builtin: Boolean,
    val hidden: Boolean,
    val countsAsVideo: Boolean,
)

@Entity(
    tableName = "streaks",
    foreignKeys = [ForeignKey(
        entity = TrackerEntity::class,
        parentColumns = ["id"],
        childColumns = ["trackerId"],
        onDelete = ForeignKey.NO_ACTION,
    )],
    indices = [Index("trackerId"), Index(value = ["activeKey"], unique = true)],
)
data class StreakEntity(
    @PrimaryKey val id: String,
    val trackerId: String,
    val startUtc: Long,
    val endUtc: Long?,
    val startZone: String,
    val endReason: String?,
    /** Equals trackerId while active, else null; the unique index enforces one active streak per tracker. */
    val activeKey: String?,
)

@Entity(tableName = "reminder_rules", primaryKeys = ["scopeType", "scopeId"])
data class ReminderRuleEntity(
    val scopeType: String,
    val scopeId: String,
    val mode: String,
    val payloadVersion: Int,
    val payload: String,
    val pausedUntil: Long?,
)

@Entity(tableName = "achievement_unlocks", primaryKeys = ["achievementId", "scopeId"])
data class AchievementUnlockEntity(
    val achievementId: String,
    val scopeId: String,
    val unlockedAt: Long,
    val streakId: String,
)

@Entity(tableName = "delivery_log")
data class DeliveryLogEntity(
    @PrimaryKey val dedupeKey: String,
    val deliveredAt: Long,
    val kind: String,
    val countsTowardDaily: Boolean,
)

@Entity(tableName = "meta")
data class MetaEntity(
    @PrimaryKey val key: String,
    val value: String,
)

@Entity(tableName = "diagnostics")
data class DiagnosticEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val at: Long,
    val message: String,
)
