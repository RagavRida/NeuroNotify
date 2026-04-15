package com.neuronotify.context.providers

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.Cursor
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import dagger.hilt.android.qualifiers.ApplicationContext
import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides time and calendar context information.
 */
@Singleton
class TimeCalendarProvider @Inject constructor(
    @ApplicationContext private val context: Context
) {
    
    /**
     * Get current time context.
     */
    fun getTimeContext(): TimeContext {
        val calendar = Calendar.getInstance()
        val hourOfDay = calendar.get(Calendar.HOUR_OF_DAY)
        val dayOfWeek = DayOfWeek.fromCalendarDay(calendar.get(Calendar.DAY_OF_WEEK))
        val isWeekend = dayOfWeek == DayOfWeek.SATURDAY || dayOfWeek == DayOfWeek.SUNDAY
        
        val timeOfDayCategory = when (hourOfDay) {
            in 5..8 -> TimeOfDayCategory.EARLY_MORNING
            in 9..11 -> TimeOfDayCategory.MORNING
            in 12..13 -> TimeOfDayCategory.MIDDAY
            in 14..17 -> TimeOfDayCategory.AFTERNOON
            in 18..20 -> TimeOfDayCategory.EVENING
            in 21..23 -> TimeOfDayCategory.NIGHT
            else -> TimeOfDayCategory.LATE_NIGHT
        }
        
        return TimeContext(
            hourOfDay = hourOfDay,
            minute = calendar.get(Calendar.MINUTE),
            dayOfWeek = dayOfWeek,
            isWeekend = isWeekend,
            timeOfDayCategory = timeOfDayCategory,
            timestamp = System.currentTimeMillis()
        )
    }

    /**
     * Get calendar context (current/upcoming events).
     */
    suspend fun getCalendarContext(): CalendarContext {
        if (!hasCalendarPermission()) {
            return CalendarContext()
        }
        
        val now = System.currentTimeMillis()
        val lookaheadMs = 8 * 60 * 60 * 1000L // 8 hours ahead
        
        val events = queryCalendarEvents(now, now + lookaheadMs)
        
        // Check if currently in a meeting
        val currentEvent = events.find { now >= it.startTime && now <= it.endTime }
        val nextEvent = events.find { it.startTime > now }
        
        val nextEventInMinutes = nextEvent?.let {
            ((it.startTime - now) / 60_000).toInt()
        }
        
        return CalendarContext(
            inMeeting = currentEvent != null,
            currentEventTitle = currentEvent?.title,
            currentEventEndTime = currentEvent?.endTime,
            nextEventInMinutes = nextEventInMinutes,
            nextEventTitle = nextEvent?.title,
            upcomingEventCount = events.size
        )
    }

    private fun hasCalendarPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED
    }

    private fun queryCalendarEvents(startMs: Long, endMs: Long): List<CalendarEvent> {
        val events = mutableListOf<CalendarEvent>()
        
        val projection = arrayOf(
            CalendarContract.Events._ID,
            CalendarContract.Events.TITLE,
            CalendarContract.Events.DTSTART,
            CalendarContract.Events.DTEND
        )
        
        val selection = "(${CalendarContract.Events.DTSTART} >= ?) AND " +
                "(${CalendarContract.Events.DTSTART} <= ?) AND " +
                "(${CalendarContract.Events.DELETED} != 1)"
        
        val selectionArgs = arrayOf(startMs.toString(), endMs.toString())
        val sortOrder = "${CalendarContract.Events.DTSTART} ASC"
        
        try {
            context.contentResolver.query(
                CalendarContract.Events.CONTENT_URI,
                projection,
                selection,
                selectionArgs,
                sortOrder
            )?.use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.getLong(0)
                    val title = cursor.getString(1) ?: ""
                    val startTime = cursor.getLong(2)
                    val endTime = cursor.getLong(3)
                    
                    events.add(CalendarEvent(id, title, startTime, endTime))
                }
            }
        } catch (e: Exception) {
            // Calendar access failed, return empty list
        }
        
        return events
    }
}

data class TimeContext(
    val hourOfDay: Int,
    val minute: Int,
    val dayOfWeek: DayOfWeek,
    val isWeekend: Boolean,
    val timeOfDayCategory: TimeOfDayCategory,
    val timestamp: Long
)

enum class DayOfWeek {
    SUNDAY, MONDAY, TUESDAY, WEDNESDAY, THURSDAY, FRIDAY, SATURDAY;
    
    companion object {
        fun fromCalendarDay(calendarDay: Int): DayOfWeek {
            return when (calendarDay) {
                Calendar.SUNDAY -> SUNDAY
                Calendar.MONDAY -> MONDAY
                Calendar.TUESDAY -> TUESDAY
                Calendar.WEDNESDAY -> WEDNESDAY
                Calendar.THURSDAY -> THURSDAY
                Calendar.FRIDAY -> FRIDAY
                Calendar.SATURDAY -> SATURDAY
                else -> MONDAY
            }
        }
    }
}

enum class TimeOfDayCategory {
    EARLY_MORNING,  // 5-8 AM
    MORNING,        // 9-11 AM
    MIDDAY,         // 12-1 PM
    AFTERNOON,      // 2-5 PM
    EVENING,        // 6-8 PM
    NIGHT,          // 9-11 PM
    LATE_NIGHT      // 12-4 AM
}

data class CalendarContext(
    val inMeeting: Boolean = false,
    val currentEventTitle: String? = null,
    val currentEventEndTime: Long? = null,
    val nextEventInMinutes: Int? = null,
    val nextEventTitle: String? = null,
    val upcomingEventCount: Int = 0
)

private data class CalendarEvent(
    val id: Long,
    val title: String,
    val startTime: Long,
    val endTime: Long
)
