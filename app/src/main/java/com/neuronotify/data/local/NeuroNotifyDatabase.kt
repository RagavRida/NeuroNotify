package com.neuronotify.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.neuronotify.agents.AgentResult
import com.neuronotify.data.model.*

@Database(
    entities = [
        NotificationEntity::class,
        BehaviorRecord::class,
        PriorityScore::class,
        UserPreferencesEntity::class,
        AppOverride::class,
        AgentResult::class
    ],
    version = 3,
    exportSchema = false
)
@TypeConverters(Converters::class)
abstract class NeuroNotifyDatabase : RoomDatabase() {
    abstract fun notificationDao(): NotificationDao
    abstract fun behaviorDao(): BehaviorDao
    abstract fun priorityScoreDao(): PriorityScoreDao
    abstract fun userPreferencesDao(): UserPreferencesDao
    abstract fun appOverrideDao(): AppOverrideDao
    abstract fun agentResultDao(): AgentResultDao

    companion object {
        const val DATABASE_NAME = "neuronotify_db"
    }
}
