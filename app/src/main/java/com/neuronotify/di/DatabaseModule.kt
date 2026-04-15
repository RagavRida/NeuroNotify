package com.neuronotify.di

import android.content.Context
import androidx.room.Room
import com.neuronotify.data.local.*
import com.neuronotify.optimization.DecisionCache
import com.neuronotify.optimization.OfflineQueue
import com.neuronotify.optimization.PromptCache
import com.neuronotify.optimization.RequestDeduplicator
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): NeuroNotifyDatabase {
        return Room.databaseBuilder(
            context,
            NeuroNotifyDatabase::class.java,
            NeuroNotifyDatabase.DATABASE_NAME
        )
            .fallbackToDestructiveMigration()
            // OPTIMIZATION: WAL mode for concurrent reads during writes
            // Allows agents to read while notifications are being written
            .setJournalMode(androidx.room.RoomDatabase.JournalMode.WRITE_AHEAD_LOGGING)
            .build()
    }

    @Provides
    fun provideNotificationDao(database: NeuroNotifyDatabase): NotificationDao {
        return database.notificationDao()
    }

    @Provides
    fun provideBehaviorDao(database: NeuroNotifyDatabase): BehaviorDao {
        return database.behaviorDao()
    }

    @Provides
    fun providePriorityScoreDao(database: NeuroNotifyDatabase): PriorityScoreDao {
        return database.priorityScoreDao()
    }

    @Provides
    fun provideUserPreferencesDao(database: NeuroNotifyDatabase): UserPreferencesDao {
        return database.userPreferencesDao()
    }

    @Provides
    fun provideAppOverrideDao(database: NeuroNotifyDatabase): AppOverrideDao {
        return database.appOverrideDao()
    }

    @Provides
    fun provideAgentResultDao(database: NeuroNotifyDatabase): AgentResultDao {
        return database.agentResultDao()
    }

    // OPTIMIZATION: Provide singleton optimization utilities

    @Provides
    @Singleton
    fun provideDecisionCache(): DecisionCache = DecisionCache()

    @Provides
    @Singleton
    fun providePromptCache(): PromptCache = PromptCache()

    @Provides
    @Singleton
    fun provideOfflineQueue(): OfflineQueue = OfflineQueue()

    @Provides
    @Singleton
    fun provideRequestDeduplicator(): RequestDeduplicator = RequestDeduplicator()
}
