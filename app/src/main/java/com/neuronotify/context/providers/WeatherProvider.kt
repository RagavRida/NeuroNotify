package com.neuronotify.context.providers

import android.util.Log
import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Provides weather context by connecting to OpenWeatherMap API.
 * Uses location from LocationProvider to fetch current weather.
 * Falls back to season-based estimation if API unavailable.
 */
@Singleton
class WeatherProvider @Inject constructor() {

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Cache weather for 30 minutes (weather doesn't change that fast)
    private var cachedWeather: WeatherContext? = null
    private var lastFetchTime: Long = 0
    private var apiKey: String? = null

    companion object {
        private const val TAG = "WeatherProvider"
        private const val CACHE_DURATION_MS = 30 * 60 * 1000L // 30 minutes
        private const val BASE_URL = "https://api.openweathermap.org/data/2.5/weather"
    }

    fun setApiKey(key: String) {
        apiKey = key
    }

    /**
     * Get current weather context.
     * @param latitude User's current latitude (from LocationProvider)
     * @param longitude User's current longitude (from LocationProvider)
     * @param season Current season (fallback if API unavailable)
     */
    suspend fun getWeatherContext(
        latitude: Double?,
        longitude: Double?,
        season: Season
    ): WeatherContext {
        // Return cache if fresh
        val cached = cachedWeather
        if (cached != null && System.currentTimeMillis() - lastFetchTime < CACHE_DURATION_MS) {
            return cached
        }

        // Try API if we have location and key
        if (latitude != null && longitude != null && !apiKey.isNullOrBlank()) {
            try {
                val weather = fetchFromApi(latitude, longitude)
                if (weather != null) {
                    cachedWeather = weather
                    lastFetchTime = System.currentTimeMillis()
                    return weather
                }
            } catch (e: Exception) {
                Log.w(TAG, "Weather API failed, using season fallback", e)
            }
        }

        // Fallback: estimate from season
        return estimateFromSeason(season)
    }

    private suspend fun fetchFromApi(lat: Double, lon: Double): WeatherContext? =
        withContext(Dispatchers.IO) {
            val key = apiKey ?: return@withContext null
            val url = "$BASE_URL?lat=$lat&lon=$lon&appid=$key&units=metric"

            val request = Request.Builder().url(url).build()
            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                Log.w(TAG, "Weather API returned ${response.code}")
                return@withContext null
            }

            val body = response.body?.string() ?: return@withContext null
            val apiResponse = gson.fromJson(body, OpenWeatherResponse::class.java)

            mapApiResponse(apiResponse)
        }

    private fun mapApiResponse(response: OpenWeatherResponse): WeatherContext {
        val main = response.weather?.firstOrNull()?.main ?: "Clear"
        val description = response.weather?.firstOrNull()?.description ?: ""
        val temp = response.main?.temp?.toInt() ?: 25
        val humidity = response.main?.humidity ?: 50
        val windSpeed = response.wind?.speed ?: 0f

        val condition = mapCondition(main, description)
        val feelsLike = describeFeelsLike(temp, humidity)
        val isExtreme = isExtremeWeather(temp, windSpeed, main)
        val suggestion = weatherSuggestion(condition, temp, isExtreme)
        val notificationVibe = weatherVibe(condition, temp)

        return WeatherContext(
            condition = condition,
            temperature = temp,
            humidity = humidity,
            feelsLike = feelsLike,
            isExtreme = isExtreme,
            suggestion = suggestion,
            description = description,
            notificationVibe = notificationVibe,
            windSpeed = windSpeed
        )
    }

    private fun mapCondition(main: String, description: String): WeatherCondition {
        return when (main.lowercase()) {
            "thunderstorm" -> WeatherCondition.STORMY
            "drizzle" -> WeatherCondition.DRIZZLE
            "rain" -> if (description.contains("heavy")) WeatherCondition.HEAVY_RAIN
            else WeatherCondition.RAINY
            "snow" -> WeatherCondition.SNOWY
            "mist", "fog", "haze" -> WeatherCondition.FOGGY
            "smoke" -> WeatherCondition.SMOKY
            "dust", "sand" -> WeatherCondition.DUSTY
            "clouds" -> if (description.contains("overcast")) WeatherCondition.OVERCAST
            else WeatherCondition.CLOUDY
            "clear" -> WeatherCondition.SUNNY
            else -> WeatherCondition.CLEAR
        }
    }

    private fun describeFeelsLike(temp: Int, humidity: Int): String {
        return when {
            temp >= 42 -> "scorching"
            temp >= 38 -> "extremely hot"
            temp >= 33 && humidity > 70 -> "hot and humid"
            temp >= 33 -> "hot"
            temp >= 28 -> "warm"
            temp in 22..27 -> "pleasant"
            temp in 15..21 -> "cool"
            temp in 8..14 -> "cold"
            temp < 8 -> "freezing"
            else -> "moderate"
        }
    }

    private fun isExtremeWeather(temp: Int, windSpeed: Float, main: String): Boolean {
        return temp >= 42 || temp <= 2 || windSpeed >= 20 ||
                main.lowercase() in listOf("thunderstorm", "tornado", "hurricane")
    }

    private fun weatherSuggestion(condition: WeatherCondition, temp: Int, isExtreme: Boolean): String? {
        return when {
            isExtreme && temp >= 42 -> "Stay hydrated, avoid going out"
            isExtreme && temp <= 2 -> "Bundle up, extreme cold alert"
            condition == WeatherCondition.RAINY || condition == WeatherCondition.HEAVY_RAIN -> "Carry an umbrella"
            condition == WeatherCondition.DRIZZLE -> "Light rain outside"
            condition == WeatherCondition.FOGGY -> "Low visibility, drive carefully"
            condition == WeatherCondition.STORMY -> "Stay indoors if possible"
            temp >= 38 -> "Stay hydrated"
            condition == WeatherCondition.SUNNY && temp >= 33 -> "Use sunscreen"
            else -> null
        }
    }

    private fun weatherVibe(condition: WeatherCondition, temp: Int): String {
        return when {
            condition == WeatherCondition.RAINY -> "cozy_rain"
            condition == WeatherCondition.DRIZZLE -> "light_rain"
            condition == WeatherCondition.HEAVY_RAIN -> "heavy_rain"
            condition == WeatherCondition.STORMY -> "dramatic"
            condition == WeatherCondition.FOGGY -> "mysterious"
            condition == WeatherCondition.SNOWY -> "winter_wonderland"
            condition == WeatherCondition.SUNNY && temp >= 33 -> "hot_sunny"
            condition == WeatherCondition.SUNNY && temp in 22..32 -> "beautiful_day"
            condition == WeatherCondition.CLOUDY -> "mellow"
            temp in 22..27 -> "perfect_weather"
            temp < 15 -> "chilly"
            else -> "neutral"
        }
    }

    /**
     * Fallback: estimate weather from season when API is unavailable.
     */
    private fun estimateFromSeason(season: Season): WeatherContext {
        return when (season) {
            Season.SUMMER -> WeatherContext(
                condition = WeatherCondition.SUNNY,
                temperature = 38,
                humidity = 40,
                feelsLike = "hot",
                isExtreme = false,
                suggestion = "Stay hydrated",
                description = "typical summer day",
                notificationVibe = "hot_sunny",
                windSpeed = 5f
            )
            Season.MONSOON -> WeatherContext(
                condition = WeatherCondition.RAINY,
                temperature = 28,
                humidity = 85,
                feelsLike = "humid",
                isExtreme = false,
                suggestion = "Carry an umbrella",
                description = "monsoon showers expected",
                notificationVibe = "cozy_rain",
                windSpeed = 8f
            )
            Season.WINTER -> WeatherContext(
                condition = WeatherCondition.CLEAR,
                temperature = 15,
                humidity = 55,
                feelsLike = "cool",
                isExtreme = false,
                suggestion = null,
                description = "pleasant winter day",
                notificationVibe = "chilly",
                windSpeed = 4f
            )
            Season.SPRING -> WeatherContext(
                condition = WeatherCondition.SUNNY,
                temperature = 28,
                humidity = 45,
                feelsLike = "pleasant",
                isExtreme = false,
                suggestion = null,
                description = "lovely spring weather",
                notificationVibe = "beautiful_day",
                windSpeed = 6f
            )
            Season.AUTUMN -> WeatherContext(
                condition = WeatherCondition.CLEAR,
                temperature = 26,
                humidity = 50,
                feelsLike = "pleasant",
                isExtreme = false,
                suggestion = null,
                description = "pleasant autumn day",
                notificationVibe = "perfect_weather",
                windSpeed = 5f
            )
        }
    }
}

// OpenWeatherMap API response models
private data class OpenWeatherResponse(
    val weather: List<WeatherItem>?,
    val main: MainData?,
    val wind: WindData?,
    val name: String?
)

private data class WeatherItem(
    val id: Int,
    val main: String,
    val description: String,
    val icon: String
)

private data class MainData(
    val temp: Float,
    val humidity: Int,
    @SerializedName("feels_like") val feelsLike: Float
)

private data class WindData(
    val speed: Float
)

// Public data classes
data class WeatherContext(
    val condition: WeatherCondition,
    val temperature: Int,           // Celsius
    val humidity: Int,              // Percentage
    val feelsLike: String,          // "scorching", "pleasant", "freezing"
    val isExtreme: Boolean,         // Heatwave, cyclone, heavy rain
    val suggestion: String?,        // "carry umbrella", "stay hydrated"
    val description: String,        // Raw weather description
    val notificationVibe: String,   // "cozy_rain", "hot_sunny", "perfect_weather"
    val windSpeed: Float
)

enum class WeatherCondition {
    SUNNY,
    CLEAR,
    CLOUDY,
    OVERCAST,
    DRIZZLE,
    RAINY,
    HEAVY_RAIN,
    STORMY,
    SNOWY,
    FOGGY,
    SMOKY,
    DUSTY
}
