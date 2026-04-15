package com.neuronotify.data.local

import androidx.room.TypeConverter
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.neuronotify.data.model.*

/**
 * Room type converters for complex data types.
 */
class Converters {
    private val gson = Gson()

    @TypeConverter
    fun fromNotificationStatus(status: NotificationStatus): String = status.name

    @TypeConverter
    fun toNotificationStatus(value: String): NotificationStatus = 
        NotificationStatus.valueOf(value)

    @TypeConverter
    fun fromUserAction(action: UserAction?): String? = action?.name

    @TypeConverter
    fun toUserAction(value: String?): UserAction? = 
        value?.let { UserAction.valueOf(it) }

    @TypeConverter
    fun fromAIDecision(decision: AIDecision?): String? =
        decision?.let { gson.toJson(it) }

    @TypeConverter
    fun toAIDecision(value: String?): AIDecision? =
        value?.let { 
            gson.fromJson(it, object : TypeToken<AIDecision>() {}.type)
        }

    @TypeConverter
    fun fromAIAction(action: AIAction): String = action.name

    @TypeConverter
    fun toAIAction(value: String): AIAction = AIAction.valueOf(value)

    @TypeConverter
    fun fromPriority(priority: Priority): String = priority.name

    @TypeConverter
    fun toPriority(value: String): Priority = Priority.valueOf(value)

    @TypeConverter
    fun fromUserMode(mode: UserMode): String = mode.name

    @TypeConverter
    fun toUserMode(value: String): UserMode = UserMode.valueOf(value)

    @TypeConverter
    fun fromNullablePriority(priority: Priority?): String? = priority?.name

    @TypeConverter
    fun toNullablePriority(value: String?): Priority? = 
        value?.let { Priority.valueOf(it) }
}
