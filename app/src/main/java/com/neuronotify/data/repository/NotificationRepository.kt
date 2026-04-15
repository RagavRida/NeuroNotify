package com.neuronotify.data.repository

import com.neuronotify.data.local.NotificationDao
import com.neuronotify.data.local.UserPreferencesDao
import com.neuronotify.data.local.AppOverrideDao
import com.neuronotify.data.model.*
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Repository for notification data operations.
 */
@Singleton
class NotificationRepository @Inject constructor(
    private val notificationDao: NotificationDao,
    private val userPreferencesDao: UserPreferencesDao,
    private val appOverrideDao: AppOverrideDao
) {
    fun getRecentNotifications(limit: Int = 100): Flow<List<NotificationEntity>> {
        return notificationDao.getRecent(limit)
    }

    fun getNotificationsByStatus(status: NotificationStatus): Flow<List<NotificationEntity>> {
        return notificationDao.getByStatus(status)
    }

    suspend fun getNotificationById(id: String): NotificationEntity? {
        return notificationDao.getById(id)
    }

    suspend fun updateNotificationStatus(id: String, status: NotificationStatus) {
        notificationDao.updateStatus(id, status)
    }

    suspend fun cleanupOldNotifications(retentionHours: Int = 24) {
        val cutoff = System.currentTimeMillis() - (retentionHours * 60 * 60 * 1000L)
        notificationDao.deleteOlderThan(cutoff)
    }

    // User Preferences
    suspend fun getUserPreferences(): UserPreferencesEntity? {
        return userPreferencesDao.get()
    }

    fun observeUserPreferences(): Flow<UserPreferencesEntity?> {
        return userPreferencesDao.observe()
    }

    suspend fun updateUserPreferences(preferences: UserPreferencesEntity) {
        userPreferencesDao.upsert(preferences)
    }

    suspend fun updateUserMode(mode: UserMode) {
        userPreferencesDao.updateMode(mode)
    }

    suspend fun updateNaturalLanguagePreferences(preferences: String) {
        userPreferencesDao.updateNaturalLanguagePreferences(preferences)
    }

    // App Overrides
    suspend fun getAppOverride(packageName: String): AppOverride? {
        return appOverrideDao.getOverride(packageName)
    }

    fun observeAllOverrides(): Flow<List<AppOverride>> {
        return appOverrideDao.getAllOverrides()
    }

    suspend fun setAppOverride(override: AppOverride) {
        appOverrideDao.upsert(override)
    }

    suspend fun removeAppOverride(override: AppOverride) {
        appOverrideDao.delete(override)
    }
}
