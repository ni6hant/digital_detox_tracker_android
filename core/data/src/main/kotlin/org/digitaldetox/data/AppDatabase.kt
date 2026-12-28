package org.digitaldetox.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        CategoryEntity::class,
        TrackerEntity::class,
        StreakEntity::class,
        ReminderRuleEntity::class,
        AchievementUnlockEntity::class,
        DeliveryLogEntity::class,
        MetaEntity::class,
        DiagnosticEntity::class,
    ],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        const val NAME = "digital_detox.db"

        /** NFR-009: no destructive fallback. Future versions add explicit migrations here. */
        fun create(context: Context): AppDatabase =
            Room.databaseBuilder(context.applicationContext, AppDatabase::class.java, NAME)
                .build()
    }
}
