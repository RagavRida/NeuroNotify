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
 * Provides trending events context by connecting to news APIs.
 * Fetches top headlines relevant to the user's region.
 * Falls back to well-known recurring events if API unavailable.
 */
@Singleton
class TrendingProvider @Inject constructor() {

    private val gson = Gson()
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()

    // Cache trending data for 2 hours
    private var cachedTrending: TrendingContext? = null
    private var lastFetchTime: Long = 0
    private var newsApiKey: String? = null

    companion object {
        private const val TAG = "TrendingProvider"
        private const val CACHE_DURATION_MS = 2 * 60 * 60 * 1000L // 2 hours
        private const val NEWS_API_URL = "https://newsapi.org/v2/top-headlines"
    }

    fun setApiKey(key: String) {
        newsApiKey = key
    }

    /**
     * Get current trending context.
     */
    suspend fun getTrendingContext(country: String = "in"): TrendingContext {
        // Return cache if fresh
        val cached = cachedTrending
        if (cached != null && System.currentTimeMillis() - lastFetchTime < CACHE_DURATION_MS) {
            return cached
        }

        // Try news API
        if (!newsApiKey.isNullOrBlank()) {
            try {
                val trending = fetchFromNewsApi(country)
                if (trending != null) {
                    cachedTrending = trending
                    lastFetchTime = System.currentTimeMillis()
                    return trending
                }
            } catch (e: Exception) {
                Log.w(TAG, "News API failed, using fallback", e)
            }
        }

        // Fallback: detect from well-known events
        return detectKnownEvents()
    }

    private suspend fun fetchFromNewsApi(country: String): TrendingContext? =
        withContext(Dispatchers.IO) {
            val key = newsApiKey ?: return@withContext null
            val url = "$NEWS_API_URL?country=$country&pageSize=10&apiKey=$key"

            val request = Request.Builder().url(url).build()
            val response = httpClient.newCall(request).execute()

            if (!response.isSuccessful) {
                Log.w(TAG, "News API returned ${response.code}")
                return@withContext null
            }

            val body = response.body?.string() ?: return@withContext null
            val apiResponse = gson.fromJson(body, NewsApiResponse::class.java)

            parseNewsResponse(apiResponse)
        }

    private fun parseNewsResponse(response: NewsApiResponse): TrendingContext {
        val articles = response.articles ?: emptyList()
        if (articles.isEmpty()) return detectKnownEvents()

        // Extract topics from headlines
        val headlines = articles.mapNotNull { it.title }
        val topics = mutableListOf<TrendingTopic>()

        // Detect categories from headlines
        val cricketKeywords = listOf("cricket", "ipl", "bcci", "virat", "rohit", "match", "innings", "wicket", "t20", "odi", "test match")
        val sportKeywords = listOf("football", "fifa", "olympics", "medal", "tournament", "champion")
        val techKeywords = listOf("ai", "tech", "startup", "launch", "google", "apple", "microsoft", "app")
        val entertainmentKeywords = listOf("bollywood", "movie", "film", "actor", "actress", "song", "album", "release")
        val financeKeywords = listOf("market", "sensex", "nifty", "stock", "rbi", "rupee", "economy")

        val allText = headlines.joinToString(" ").lowercase()

        if (cricketKeywords.any { allText.contains(it) }) {
            val headline = headlines.first { h -> cricketKeywords.any { h.lowercase().contains(it) } }
            topics.add(TrendingTopic("cricket", headline, TrendingCategory.SPORTS))
        }
        if (sportKeywords.any { allText.contains(it) }) {
            topics.add(TrendingTopic("sports", "Major sports event trending", TrendingCategory.SPORTS))
        }
        if (techKeywords.any { allText.contains(it) }) {
            val headline = headlines.firstOrNull { h -> techKeywords.any { h.lowercase().contains(it) } }
            topics.add(TrendingTopic("tech", headline ?: "Tech news trending", TrendingCategory.TECH))
        }
        if (entertainmentKeywords.any { allText.contains(it) }) {
            topics.add(TrendingTopic("entertainment", "Entertainment buzz", TrendingCategory.ENTERTAINMENT))
        }
        if (financeKeywords.any { allText.contains(it) }) {
            topics.add(TrendingTopic("finance", "Financial markets in focus", TrendingCategory.FINANCE))
        }

        val topHeadline = headlines.firstOrNull() ?: "No major news"
        val dominantCategory = topics.firstOrNull()?.category ?: TrendingCategory.GENERAL
        val vibeFromTrending = when (dominantCategory) {
            TrendingCategory.SPORTS -> "excited"
            TrendingCategory.ENTERTAINMENT -> "fun"
            TrendingCategory.TECH -> "innovative"
            TrendingCategory.FINANCE -> "informed"
            TrendingCategory.GENERAL -> "aware"
        }

        return TrendingContext(
            topHeadline = topHeadline,
            topics = topics,
            dominantCategory = dominantCategory,
            isCricketLive = topics.any { it.key == "cricket" },
            vibeFromTrending = vibeFromTrending,
            hasBreakingNews = articles.any {
                it.title?.lowercase()?.contains("breaking") == true
            }
        )
    }

    /**
     * Fallback: detect well-known recurring events based on calendar.
     */
    private fun detectKnownEvents(): TrendingContext {
        val cal = java.util.Calendar.getInstance()
        val month = cal.get(java.util.Calendar.MONTH)

        // Known recurring Indian events by month
        val topics = mutableListOf<TrendingTopic>()

        when (month) {
            java.util.Calendar.APRIL, java.util.Calendar.MAY -> {
                topics.add(TrendingTopic("ipl", "IPL season is on!", TrendingCategory.SPORTS))
            }
            java.util.Calendar.JUNE, java.util.Calendar.JULY -> {
                topics.add(TrendingTopic("monsoon", "Monsoon season arrived", TrendingCategory.GENERAL))
            }
            java.util.Calendar.OCTOBER, java.util.Calendar.NOVEMBER -> {
                topics.add(TrendingTopic("festive_season", "Festive season shopping", TrendingCategory.GENERAL))
            }
        }

        return TrendingContext(
            topHeadline = topics.firstOrNull()?.headline ?: "Nothing major trending",
            topics = topics,
            dominantCategory = topics.firstOrNull()?.category ?: TrendingCategory.GENERAL,
            isCricketLive = topics.any { it.key == "ipl" || it.key == "cricket" },
            vibeFromTrending = "neutral",
            hasBreakingNews = false
        )
    }
}

// News API response models
private data class NewsApiResponse(
    val status: String,
    val totalResults: Int,
    val articles: List<NewsArticle>?
)

private data class NewsArticle(
    val title: String?,
    val description: String?,
    @SerializedName("publishedAt") val publishedAt: String?
)

// Public data classes
data class TrendingContext(
    val topHeadline: String,
    val topics: List<TrendingTopic>,
    val dominantCategory: TrendingCategory,
    val isCricketLive: Boolean,         // Special handling for cricket-crazy India
    val vibeFromTrending: String,       // "excited", "fun", "informed", "neutral"
    val hasBreakingNews: Boolean
)

data class TrendingTopic(
    val key: String,                    // "cricket", "tech", "bollywood"
    val headline: String,
    val category: TrendingCategory
)

enum class TrendingCategory {
    SPORTS,
    ENTERTAINMENT,
    TECH,
    FINANCE,
    GENERAL
}
