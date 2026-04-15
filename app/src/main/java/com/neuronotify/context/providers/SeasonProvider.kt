package com.neuronotify.context.providers

import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides season, month-level events, and day type context.
 * Pure logic — no external APIs needed.
 */
@Singleton
class SeasonProvider @Inject constructor() {

    fun getSeasonContext(): SeasonContext {
        val calendar = Calendar.getInstance()
        val month = calendar.get(Calendar.MONTH) // 0-based
        val dayOfMonth = calendar.get(Calendar.DAY_OF_MONTH)
        val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val weekOfMonth = calendar.get(Calendar.WEEK_OF_MONTH)

        val season = detectSeason(month)
        val monthEvent = detectMonthEvent(month, dayOfMonth)
        val dayType = detectDayType(calendar)
        val daysUntilWeekend = daysUntilWeekend(dayOfWeek)
        val isPayday = isPaydayWeek(dayOfMonth, calendar.getActualMaximum(Calendar.DAY_OF_MONTH))
        val quarter = "Q${(month / 3) + 1}"
        val yearProgress = ((month * 30 + dayOfMonth).toFloat() / 365 * 100).toInt()

        return SeasonContext(
            season = season,
            monthEvent = monthEvent,
            dayType = dayType,
            daysUntilWeekend = daysUntilWeekend,
            isPayday = isPayday,
            quarter = quarter,
            yearProgress = yearProgress,
            month = month + 1, // 1-based for readability
            dayOfMonth = dayOfMonth
        )
    }

    private fun detectSeason(month: Int): Season {
        // India-centric seasons (can be configured per region)
        return when (month) {
            Calendar.DECEMBER, Calendar.JANUARY, Calendar.FEBRUARY -> Season.WINTER
            Calendar.MARCH, Calendar.APRIL -> Season.SPRING
            Calendar.MAY, Calendar.JUNE -> Season.SUMMER
            Calendar.JULY, Calendar.AUGUST, Calendar.SEPTEMBER -> Season.MONSOON
            Calendar.OCTOBER, Calendar.NOVEMBER -> Season.AUTUMN
            else -> Season.SUMMER
        }
    }

    private fun detectMonthEvent(month: Int, day: Int): String? {
        return when {
            // New Year
            month == Calendar.JANUARY && day <= 7 -> "new_year_week"
            // Valentine's week
            month == Calendar.FEBRUARY && day in 7..14 -> "valentines_week"
            // Exam season (India board exams)
            month == Calendar.MARCH && day in 1..20 -> "exam_season"
            // Tax season (India financial year end)
            month == Calendar.MARCH && day in 20..31 -> "tax_season"
            // April Fools
            month == Calendar.APRIL && day == 1 -> "april_fools"
            // IPL season (roughly April-May)
            month == Calendar.APRIL || month == Calendar.MAY -> "ipl_season"
            // School holidays (May-June)
            month == Calendar.MAY && day >= 15 -> "summer_holidays"
            month == Calendar.JUNE && day <= 15 -> "summer_holidays"
            // Mango season
            month == Calendar.MAY || month == Calendar.JUNE -> "mango_season"
            // Back to school
            month == Calendar.JUNE && day >= 15 -> "back_to_school"
            // Monsoon arrival
            month == Calendar.JULY && day <= 10 -> "monsoon_arrival"
            // Year-end
            month == Calendar.DECEMBER && day >= 25 -> "year_end_holidays"
            // Shopping season (pre-Diwali, October)
            month == Calendar.OCTOBER -> "shopping_season"
            else -> null
        }
    }

    private fun detectDayType(calendar: Calendar): DayType {
        val dayOfWeek = calendar.get(Calendar.DAY_OF_WEEK)
        val isWeekend = dayOfWeek == Calendar.SATURDAY || dayOfWeek == Calendar.SUNDAY

        // Check for long weekend (Friday or Monday adjacent to weekend)
        val isFriday = dayOfWeek == Calendar.FRIDAY
        val isMonday = dayOfWeek == Calendar.MONDAY

        return when {
            isWeekend -> DayType.WEEKEND
            isFriday -> DayType.FRIDAY_VIBES // Friday feeling
            isMonday -> DayType.MONDAY_BLUES
            dayOfWeek == Calendar.WEDNESDAY -> DayType.MIDWEEK
            else -> DayType.WEEKDAY
        }
    }

    private fun daysUntilWeekend(dayOfWeek: Int): Int {
        return when (dayOfWeek) {
            Calendar.SATURDAY, Calendar.SUNDAY -> 0
            Calendar.FRIDAY -> 1
            Calendar.THURSDAY -> 2
            Calendar.WEDNESDAY -> 3
            Calendar.TUESDAY -> 4
            Calendar.MONDAY -> 5
            else -> 0
        }
    }

    private fun isPaydayWeek(dayOfMonth: Int, maxDay: Int): Boolean {
        // Most Indian companies pay between 25th and 1st
        return dayOfMonth >= 25 || dayOfMonth <= 2
    }
}

data class SeasonContext(
    val season: Season,
    val monthEvent: String?,         // "ipl_season", "exam_season", etc.
    val dayType: DayType,
    val daysUntilWeekend: Int,
    val isPayday: Boolean,
    val quarter: String,             // "Q1", "Q2", etc.
    val yearProgress: Int,           // 0-100, percentage of year elapsed
    val month: Int,                  // 1-12
    val dayOfMonth: Int
)

enum class Season {
    SUMMER,
    MONSOON,
    WINTER,
    SPRING,
    AUTUMN
}

enum class DayType {
    WEEKDAY,
    WEEKEND,
    FRIDAY_VIBES,
    MONDAY_BLUES,
    MIDWEEK,
    HOLIDAY,
    LONG_WEEKEND
}
