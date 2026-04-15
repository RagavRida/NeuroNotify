package com.neuronotify.context

import android.util.Log
import com.google.gson.Gson
import com.neuronotify.context.providers.*
import com.neuronotify.data.model.UserMode
import com.neuronotify.optimization.PromptCache
import kotlinx.coroutines.*
import javax.inject.Inject
import javax.inject.Singleton

/**
 * OPTIMIZED: Aggregates all context providers into a unified context snapshot.
 *
 * Optimizations applied:
 * 1. PARALLEL FETCH — All 9 providers run concurrently via coroutineScope { async {} }
 * 2. STAGGERED CACHE TTLs — Each provider type has its own cache duration:
 *    - Season/Festival: 24 hours (changes once a day)
 *    - Weather: 30 minutes (changes slowly)
 *    - Trending: 2 hours (news cycle)
 *    - Mood: 5 minutes (behavioral, changes fast)
 *    - Time/Device/Location/Motion: 10-30 seconds (real-time)
 * 3. LAZY EVALUATION — Expensive providers (weather, trending, mood) only fetched
 *    when their cache is actually stale, not on every refresh
 * 4. DELTA UPDATES — Only recompute providers whose cache has expired
 * 5. PROMPT COMPRESSION — Context JSON stripped of null/default fields
 */
@Singleton
class ContextEngine @Inject constructor(
    private val timeCalendarProvider: TimeCalendarProvider,
    private val deviceStateProvider: DeviceStateProvider,
    private val locationProvider: LocationProvider,
    private val motionProvider: MotionProvider,
    private val seasonProvider: SeasonProvider,
    private val festivalProvider: FestivalProvider,
    private val weatherProvider: WeatherProvider,
    private val moodProvider: MoodProvider,
    private val trendingProvider: TrendingProvider
) {
    private val gson = Gson()
    private var cachedContext: ContextSnapshot? = null
    private var lastRefreshTime: Long = 0

    // Per-provider cached values with independent TTLs
    private var cachedSeason: SeasonContext? = null
    private var seasonCacheTime: Long = 0

    private var cachedFestival: FestivalContext? = null
    private var festivalCacheTime: Long = 0

    private var cachedWeather: WeatherContext? = null
    private var weatherCacheTime: Long = 0

    private var cachedMood: MoodContext? = null
    private var moodCacheTime: Long = 0

    private var cachedTrending: TrendingContext? = null
    private var trendingCacheTime: Long = 0

    companion object {
        private const val TAG = "ContextEngine"
        // Core providers: refresh often (real-time signals)
        private const val CORE_CACHE_MS = 10_000L        // 10 seconds
        // Personality providers: staggered TTLs
        private const val SEASON_CACHE_MS = 24 * 60 * 60 * 1000L  // 24 hours
        private const val FESTIVAL_CACHE_MS = 24 * 60 * 60 * 1000L // 24 hours
        private const val WEATHER_CACHE_MS = 30 * 60 * 1000L       // 30 minutes
        private const val MOOD_CACHE_MS = 5 * 60 * 1000L           // 5 minutes
        private const val TRENDING_CACHE_MS = 2 * 60 * 60 * 1000L  // 2 hours
    }

    /**
     * Get the current context snapshot, using cache if recent enough.
     */
    suspend fun getCurrentContext(): ContextSnapshot {
        val now = System.currentTimeMillis()
        if (cachedContext != null && now - lastRefreshTime < CORE_CACHE_MS) {
            return cachedContext!!
        }
        return refreshContext()
    }

    /**
     * OPTIMIZED: Parallel fetch with delta updates.
     * Only fetches providers whose cache has expired.
     */
    suspend fun refreshContext(): ContextSnapshot = coroutineScope {
        val now = System.currentTimeMillis()

        // Core providers — always fetch in parallel (fast, local sensors)
        val timeDeferred = async { timeCalendarProvider.getTimeContext() }
        val calendarDeferred = async { timeCalendarProvider.getCalendarContext() }
        val deviceDeferred = async { deviceStateProvider.getDeviceState() }
        val locationDeferred = async { locationProvider.getLocationContext() }
        val motionDeferred = async { motionProvider.getMotionContext() }

        // Personality providers — only fetch if their cache is stale (delta updates)
        val seasonDeferred = async {
            if (cachedSeason == null || now - seasonCacheTime > SEASON_CACHE_MS) {
                try {
                    seasonProvider.getSeasonContext().also {
                        cachedSeason = it
                        seasonCacheTime = now
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "SeasonProvider failed", e)
                    cachedSeason
                }
            } else cachedSeason
        }

        val festivalDeferred = async {
            if (cachedFestival == null || now - festivalCacheTime > FESTIVAL_CACHE_MS) {
                try {
                    festivalProvider.getFestivalContext().also {
                        cachedFestival = it
                        festivalCacheTime = now
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "FestivalProvider failed", e)
                    cachedFestival
                }
            } else cachedFestival
        }

        // Weather depends on location — fetch location first, then weather
        val locationContext = locationDeferred.await()

        val weatherDeferred = async {
            if (cachedWeather == null || now - weatherCacheTime > WEATHER_CACHE_MS) {
                try {
                    weatherProvider.getWeatherContext(
                        latitude = locationContext.latitude,
                        longitude = locationContext.longitude,
                        season = cachedSeason?.season ?: Season.SUMMER
                    ).also {
                        cachedWeather = it
                        weatherCacheTime = now
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "WeatherProvider failed", e)
                    cachedWeather
                }
            } else cachedWeather
        }

        val moodDeferred = async {
            if (cachedMood == null || now - moodCacheTime > MOOD_CACHE_MS) {
                try {
                    moodProvider.getMoodContext().also {
                        cachedMood = it
                        moodCacheTime = now
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "MoodProvider failed", e)
                    cachedMood
                }
            } else cachedMood
        }

        val trendingDeferred = async {
            if (cachedTrending == null || now - trendingCacheTime > TRENDING_CACHE_MS) {
                try {
                    trendingProvider.getTrendingContext().also {
                        cachedTrending = it
                        trendingCacheTime = now
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "TrendingProvider failed", e)
                    cachedTrending
                }
            } else cachedTrending
        }

        // Await all results (parallel execution)
        val timeContext = timeDeferred.await()
        val calendarContext = calendarDeferred.await()
        val deviceContext = deviceDeferred.await()
        val motionContext = motionDeferred.await()
        val seasonContext = seasonDeferred.await()
        val festivalContext = festivalDeferred.await()
        val weatherContext = weatherDeferred.await()
        val moodContext = moodDeferred.await()
        val trendingContext = trendingDeferred.await()

        val userMode = inferUserMode(timeContext, calendarContext, deviceContext)

        cachedContext = ContextSnapshot(
            timestamp = System.currentTimeMillis(),
            timeContext = timeContext,
            calendarContext = calendarContext,
            deviceContext = deviceContext,
            locationContext = locationContext,
            motionContext = motionContext,
            userMode = userMode,
            seasonContext = seasonContext,
            festivalContext = festivalContext,
            weatherContext = weatherContext,
            moodContext = moodContext,
            trendingContext = trendingContext
        )
        lastRefreshTime = System.currentTimeMillis()

        cachedContext!!
    }

    /**
     * Get context as JSON string for storage and LLM prompts.
     */
    fun getContextAsJson(): String {
        return cachedContext?.let { gson.toJson(it) } ?: "{}"
    }

    private fun inferUserMode(
        timeContext: TimeContext,
        calendarContext: CalendarContext,
        deviceContext: DeviceContext
    ): UserMode {
        if (timeContext.timeOfDayCategory == TimeOfDayCategory.NIGHT ||
            timeContext.timeOfDayCategory == TimeOfDayCategory.LATE_NIGHT) {
            return UserMode.SLEEP
        }
        if (calendarContext.inMeeting) return UserMode.MEETING
        if (calendarContext.currentEventTitle?.lowercase()?.contains("focus") == true ||
            calendarContext.currentEventTitle?.lowercase()?.contains("deep work") == true) {
            return UserMode.DEEP_FOCUS
        }
        if (calendarContext.currentEventTitle?.lowercase()?.contains("study") == true) {
            return UserMode.STUDY
        }
        return UserMode.NORMAL
    }
}

data class ContextSnapshot(
    val timestamp: Long,
    val timeContext: TimeContext,
    val calendarContext: CalendarContext,
    val deviceContext: DeviceContext,
    val locationContext: LocationContext,
    val motionContext: MotionContext,
    val userMode: UserMode,
    val seasonContext: SeasonContext? = null,
    val festivalContext: FestivalContext? = null,
    val weatherContext: WeatherContext? = null,
    val moodContext: MoodContext? = null,
    val trendingContext: TrendingContext? = null
)
