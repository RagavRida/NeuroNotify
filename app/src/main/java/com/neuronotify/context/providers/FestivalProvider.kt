package com.neuronotify.context.providers

import java.util.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides festival and cultural context.
 * Built-in Indian festival calendar with regional awareness.
 * Festivals with variable dates (lunar calendar) use approximate dates
 * and should be updated yearly via a remote config or local update.
 */
@Singleton
class FestivalProvider @Inject constructor() {

    /**
     * Get the current festival context.
     */
    fun getFestivalContext(): FestivalContext {
        val calendar = Calendar.getInstance()
        val month = calendar.get(Calendar.MONTH)
        val day = calendar.get(Calendar.DAY_OF_MONTH)

        val festivals = getFestivalsForDate(calendar.get(Calendar.YEAR), month, day)
        val activeFestival = festivals.firstOrNull { it.phase == FestivalPhase.DURING }
        val upcomingFestival = festivals.firstOrNull { it.phase == FestivalPhase.PRE }

        val culturalMood = determineCulturalMood(activeFestival, upcomingFestival, month, day)
        val isNationalHoliday = isNationalHoliday(month, day)

        return FestivalContext(
            activeFestival = activeFestival?.festival,
            activeFestivalName = activeFestival?.festival?.displayName,
            upcomingFestival = upcomingFestival?.festival,
            upcomingFestivalName = upcomingFestival?.festival?.displayName,
            daysUntilNextFestival = upcomingFestival?.daysUntil,
            festivalPhase = activeFestival?.phase ?: upcomingFestival?.phase,
            isNationalHoliday = isNationalHoliday,
            culturalMood = culturalMood,
            greeting = activeFestival?.festival?.greeting,
            festivalEmoji = activeFestival?.festival?.emoji ?: upcomingFestival?.festival?.emoji
        )
    }

    /**
     * Get festivals relevant to a specific date.
     * Returns festivals that are active (during) or upcoming (pre-festival excitement).
     */
    private fun getFestivalsForDate(year: Int, month: Int, day: Int): List<FestivalMatch> {
        val matches = mutableListOf<FestivalMatch>()
        val today = calendarFor(year, month, day)

        for (festival in Festival.values()) {
            val festivalDates = festival.getDates(year)
            for (date in festivalDates) {
                val diffDays = daysBetween(today, date)

                when {
                    // Currently the festival day (or within multi-day window)
                    diffDays in 0..festival.durationDays -> {
                        matches.add(FestivalMatch(festival, FestivalPhase.DURING, 0))
                    }
                    // Post-festival (1-2 days after)
                    diffDays in (-2..-1) -> {
                        matches.add(FestivalMatch(festival, FestivalPhase.POST, -diffDays))
                    }
                    // Pre-festival excitement (up to 7 days before)
                    diffDays in 1..7 -> {
                        matches.add(FestivalMatch(festival, FestivalPhase.PRE, diffDays))
                    }
                }
            }
        }

        // Sort: DURING first, then PRE (closest first), then POST
        return matches.sortedWith(compareBy(
            { it.phase.ordinal },
            { it.daysUntil }
        ))
    }

    private fun determineCulturalMood(
        active: FestivalMatch?,
        upcoming: FestivalMatch?,
        month: Int,
        day: Int
    ): String {
        return when {
            active != null -> active.festival.mood
            upcoming != null && upcoming.daysUntil <= 3 -> "anticipation"
            isNationalHoliday(month, day) -> "patriotic"
            month == Calendar.MARCH && day in 1..20 -> "studious" // Exam season
            month == Calendar.DECEMBER && day >= 25 -> "celebratory"
            else -> "casual"
        }
    }

    private fun isNationalHoliday(month: Int, day: Int): Boolean {
        return when {
            month == Calendar.JANUARY && day == 26 -> true   // Republic Day
            month == Calendar.AUGUST && day == 15 -> true     // Independence Day
            month == Calendar.OCTOBER && day == 2 -> true     // Gandhi Jayanti
            else -> false
        }
    }

    private fun calendarFor(year: Int, month: Int, day: Int): Calendar {
        return Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, day)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
    }

    private fun daysBetween(from: Calendar, to: Calendar): Int {
        val diffMs = to.timeInMillis - from.timeInMillis
        return (diffMs / (24 * 60 * 60 * 1000L)).toInt()
    }
}

data class FestivalContext(
    val activeFestival: Festival? = null,
    val activeFestivalName: String? = null,
    val upcomingFestival: Festival? = null,
    val upcomingFestivalName: String? = null,
    val daysUntilNextFestival: Int? = null,
    val festivalPhase: FestivalPhase? = null,
    val isNationalHoliday: Boolean = false,
    val culturalMood: String = "casual",   // festive, solemn, patriotic, studious, casual, anticipation
    val greeting: String? = null,
    val festivalEmoji: String? = null
)

enum class FestivalPhase {
    DURING,    // Festival is happening now
    PRE,       // Building up excitement
    POST       // Day after, recovery/reflection
}

private data class FestivalMatch(
    val festival: Festival,
    val phase: FestivalPhase,
    val daysUntil: Int
)

/**
 * Indian festival calendar.
 * Variable-date festivals use 2026 approximations based on lunar calendar.
 * In production, these dates would be fetched from a remote config.
 */
enum class Festival(
    val displayName: String,
    val emoji: String,
    val greeting: String,
    val mood: String,
    val region: FestivalRegion,
    val durationDays: Int = 0 // 0 = single day
) {
    // Fixed-date festivals
    REPUBLIC_DAY("Republic Day", "\uD83C\uDDEE\uD83C\uDDF3", "Jai Hind!", "patriotic", FestivalRegion.PAN_INDIA),
    INDEPENDENCE_DAY("Independence Day", "\uD83C\uDDEE\uD83C\uDDF3", "Happy Independence Day!", "patriotic", FestivalRegion.PAN_INDIA),
    GANDHI_JAYANTI("Gandhi Jayanti", "\uD83D\uDD4A\uFE0F", "Remembering Bapu", "solemn", FestivalRegion.PAN_INDIA),
    CHRISTMAS("Christmas", "\uD83C\uDF84", "Merry Christmas!", "festive", FestivalRegion.PAN_INDIA),
    NEW_YEAR("New Year", "\uD83C\uDF89", "Happy New Year!", "celebratory", FestivalRegion.PAN_INDIA),

    // Variable-date festivals (approximate for 2026, should be updated annually)
    MAKAR_SANKRANTI("Makar Sankranti", "\uD83C\uDF2C\uFE0F", "Happy Sankranti!", "festive", FestivalRegion.PAN_INDIA),
    PONGAL("Pongal", "\uD83C\uDF3E", "Pongal-o-Pongal!", "festive", FestivalRegion.SOUTH_INDIA, durationDays = 3),
    HOLI("Holi", "\uD83C\uDFA8", "Happy Holi!", "playful", FestivalRegion.NORTH_INDIA, durationDays = 1),
    UGADI("Ugadi", "\uD83C\uDF3A", "Happy Ugadi!", "festive", FestivalRegion.SOUTH_INDIA),
    GUDI_PADWA("Gudi Padwa", "\uD83C\uDFC1", "Happy Gudi Padwa!", "festive", FestivalRegion.WEST_INDIA),
    BAISAKHI("Baisakhi", "\uD83C\uDF3E", "Happy Baisakhi!", "festive", FestivalRegion.NORTH_INDIA),
    EID_UL_FITR("Eid ul-Fitr", "\u2615", "Eid Mubarak!", "festive", FestivalRegion.PAN_INDIA),
    RAKSHA_BANDHAN("Raksha Bandhan", "\uD83E\uDDF5", "Happy Raksha Bandhan!", "festive", FestivalRegion.PAN_INDIA),
    JANMASHTAMI("Janmashtami", "\uD83C\uDF6F", "Happy Janmashtami!", "devotional", FestivalRegion.PAN_INDIA),
    GANESH_CHATURTHI("Ganesh Chaturthi", "\uD83D\uDC18", "Ganpati Bappa Morya!", "festive", FestivalRegion.WEST_INDIA, durationDays = 10),
    ONAM("Onam", "\uD83D\uDEA3", "Happy Onam!", "festive", FestivalRegion.SOUTH_INDIA, durationDays = 9),
    NAVRATRI("Navratri", "\uD83D\uDC83", "Happy Navratri!", "energetic", FestivalRegion.PAN_INDIA, durationDays = 8),
    DUSSEHRA("Dussehra", "\uD83C\uDFF9", "Happy Dussehra!", "festive", FestivalRegion.PAN_INDIA),
    DIWALI("Diwali", "\uD83E\uDE94", "Happy Diwali!", "festive", FestivalRegion.PAN_INDIA, durationDays = 4),
    EID_UL_ADHA("Eid ul-Adha", "\u2615", "Eid Mubarak!", "festive", FestivalRegion.PAN_INDIA);

    /**
     * Get the dates for this festival in a given year.
     * Fixed-date festivals return exact dates.
     * Variable-date festivals return approximate dates (2026 defaults).
     */
    fun getDates(year: Int): List<Calendar> {
        val cal = { m: Int, d: Int ->
            Calendar.getInstance().apply {
                set(Calendar.YEAR, year)
                set(Calendar.MONTH, m)
                set(Calendar.DAY_OF_MONTH, d)
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
        }

        return when (this) {
            // Fixed dates
            REPUBLIC_DAY -> listOf(cal(Calendar.JANUARY, 26))
            INDEPENDENCE_DAY -> listOf(cal(Calendar.AUGUST, 15))
            GANDHI_JAYANTI -> listOf(cal(Calendar.OCTOBER, 2))
            CHRISTMAS -> listOf(cal(Calendar.DECEMBER, 25))
            NEW_YEAR -> listOf(cal(Calendar.JANUARY, 1))

            // Variable dates — 2026 approximations
            MAKAR_SANKRANTI -> listOf(cal(Calendar.JANUARY, 14))
            PONGAL -> listOf(cal(Calendar.JANUARY, 14))
            HOLI -> listOf(cal(Calendar.MARCH, 17))
            UGADI -> listOf(cal(Calendar.MARCH, 29))
            GUDI_PADWA -> listOf(cal(Calendar.MARCH, 29))
            BAISAKHI -> listOf(cal(Calendar.APRIL, 13))
            EID_UL_FITR -> listOf(cal(Calendar.MARCH, 21))
            RAKSHA_BANDHAN -> listOf(cal(Calendar.AUGUST, 22))
            JANMASHTAMI -> listOf(cal(Calendar.AUGUST, 26))
            GANESH_CHATURTHI -> listOf(cal(Calendar.SEPTEMBER, 7))
            ONAM -> listOf(cal(Calendar.SEPTEMBER, 3))
            NAVRATRI -> listOf(cal(Calendar.OCTOBER, 1))
            DUSSEHRA -> listOf(cal(Calendar.OCTOBER, 10))
            DIWALI -> listOf(cal(Calendar.OCTOBER, 20))
            EID_UL_ADHA -> listOf(cal(Calendar.MAY, 28))
        }
    }
}

enum class FestivalRegion {
    PAN_INDIA,
    NORTH_INDIA,
    SOUTH_INDIA,
    WEST_INDIA,
    EAST_INDIA
}
