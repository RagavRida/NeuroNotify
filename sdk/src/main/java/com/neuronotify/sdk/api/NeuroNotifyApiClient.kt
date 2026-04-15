package com.neuronotify.sdk.api

import com.google.gson.Gson
import com.neuronotify.sdk.config.SDKConfig
import com.neuronotify.sdk.models.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/**
 * HTTP client that communicates with the NeuroNotify Cloud API.
 *
 * API Endpoints:
 *
 *   POST /v1/decide           — Single notification decision
 *   POST /v1/decide/batch     — Batch notification decisions
 *   POST /v1/feedback         — Record user feedback
 *   POST /v1/replies          — Generate smart replies
 *   POST /v1/digest           — Generate notification digest
 *   GET  /v1/analytics/:appId — Get notification analytics
 *   GET  /v1/profile/:userId  — Get user behavior profile
 *
 * Authentication: Bearer token via X-API-Key header
 */
class NeuroNotifyApiClient(
    private val baseUrl: String
) {
    private val gson = Gson()
    private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    // ──────────────────────────────────────────────
    // CORE — Notification Decision
    // ──────────────────────────────────────────────

    suspend fun decide(
        notification: NotificationInput,
        context: ContextInput?,
        config: SDKConfig
    ): EngineDecision = withContext(Dispatchers.IO) {
        val request = DecideRequest(
            notification = notification,
            context = context ?: config.cachedContext,
            brandConfig = BrandConfigRequest(
                name = config.brandConfig.name,
                personality = config.brandConfig.personality,
                language = config.brandConfig.language,
                humor = config.brandConfig.humorLevel,
                useEmojis = config.brandConfig.useEmojis,
                festivalCalendar = config.brandConfig.festivalCalendar.name
            ),
            tonePreference = config.tonePreference,
            customRules = config.customRules
        )

        val response = post("/v1/decide", request, config.apiKey)
        gson.fromJson(response, EngineDecision::class.java)
    }

    suspend fun decideBatch(
        notifications: List<NotificationInput>,
        context: ContextInput?,
        config: SDKConfig
    ): List<EngineDecision> = withContext(Dispatchers.IO) {
        val request = BatchDecideRequest(
            notifications = notifications,
            context = context ?: config.cachedContext,
            brandConfig = BrandConfigRequest(
                name = config.brandConfig.name,
                personality = config.brandConfig.personality,
                language = config.brandConfig.language,
                humor = config.brandConfig.humorLevel,
                useEmojis = config.brandConfig.useEmojis,
                festivalCalendar = config.brandConfig.festivalCalendar.name
            )
        )

        val response = post("/v1/decide/batch", request, config.apiKey)
        val result = gson.fromJson(response, BatchDecideResponse::class.java)
        result.decisions
    }

    // ──────────────────────────────────────────────
    // FEEDBACK — Learning loop
    // ──────────────────────────────────────────────

    suspend fun recordFeedback(
        notificationId: String,
        action: UserFeedbackAction,
        responseTimeMs: Long?,
        config: SDKConfig
    ) = withContext(Dispatchers.IO) {
        val request = FeedbackRequest(
            notificationId = notificationId,
            action = action.name,
            responseTimeMs = responseTimeMs,
            timestamp = System.currentTimeMillis()
        )
        post("/v1/feedback", request, config.apiKey)
    }

    // ──────────────────────────────────────────────
    // SMART REPLIES
    // ──────────────────────────────────────────────

    suspend fun generateReplies(
        notification: NotificationInput,
        context: ContextInput?,
        config: SDKConfig
    ): List<SmartReplyResult> = withContext(Dispatchers.IO) {
        val request = RepliesRequest(
            notification = notification,
            context = context ?: config.cachedContext,
            language = config.brandConfig.language,
            humor = config.brandConfig.humorLevel
        )
        val response = post("/v1/replies", request, config.apiKey)
        val result = gson.fromJson(response, RepliesResponse::class.java)
        result.replies
    }

    // ──────────────────────────────────────────────
    // DIGEST
    // ──────────────────────────────────────────────

    suspend fun generateDigest(
        notifications: List<NotificationInput>,
        context: ContextInput?,
        config: SDKConfig
    ): DigestResult = withContext(Dispatchers.IO) {
        val request = DigestRequest(
            notifications = notifications,
            context = context ?: config.cachedContext,
            language = config.brandConfig.language
        )
        val response = post("/v1/digest", request, config.apiKey)
        gson.fromJson(response, DigestResult::class.java)
    }

    // ──────────────────────────────────────────────
    // ANALYTICS
    // ──────────────────────────────────────────────

    suspend fun getAnalytics(
        appId: String,
        periodDays: Int,
        config: SDKConfig
    ): NotificationAnalytics = withContext(Dispatchers.IO) {
        val response = get("/v1/analytics/$appId?days=$periodDays", config.apiKey)
        gson.fromJson(response, NotificationAnalytics::class.java)
    }

    // ──────────────────────────────────────────────
    // USER PROFILE
    // ──────────────────────────────────────────────

    suspend fun getUserProfile(
        userId: String,
        config: SDKConfig
    ): UserProfileResult = withContext(Dispatchers.IO) {
        val response = get("/v1/profile/$userId", config.apiKey)
        gson.fromJson(response, UserProfileResult::class.java)
    }

    // ──────────────────────────────────────────────
    // HTTP helpers
    // ──────────────────────────────────────────────

    private fun post(path: String, body: Any, apiKey: String): String {
        val json = gson.toJson(body)
        val requestBody = json.toRequestBody(JSON_MEDIA)

        val request = Request.Builder()
            .url("$baseUrl$path")
            .addHeader("X-API-Key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(requestBody)
            .build()

        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            throw NeuroNotifyApiException(
                statusCode = response.code,
                message = "API error: ${response.code} ${response.message}",
                body = response.body?.string()
            )
        }
        return response.body?.string() ?: throw NeuroNotifyApiException(
            statusCode = response.code,
            message = "Empty response body"
        )
    }

    private fun get(path: String, apiKey: String): String {
        val request = Request.Builder()
            .url("$baseUrl$path")
            .addHeader("X-API-Key", apiKey)
            .get()
            .build()

        val response = httpClient.newCall(request).execute()
        if (!response.isSuccessful) {
            throw NeuroNotifyApiException(
                statusCode = response.code,
                message = "API error: ${response.code} ${response.message}",
                body = response.body?.string()
            )
        }
        return response.body?.string() ?: throw NeuroNotifyApiException(
            statusCode = response.code,
            message = "Empty response body"
        )
    }
}

class NeuroNotifyApiException(
    val statusCode: Int,
    message: String,
    val body: String? = null
) : Exception(message)

// ──────────────────────────────────────────────
// Internal request/response models
// ──────────────────────────────────────────────

internal data class DecideRequest(
    val notification: NotificationInput,
    val context: ContextInput?,
    val brandConfig: BrandConfigRequest,
    val tonePreference: TonePreferenceInput?,
    val customRules: List<CustomRule>
)

internal data class BatchDecideRequest(
    val notifications: List<NotificationInput>,
    val context: ContextInput?,
    val brandConfig: BrandConfigRequest
)

internal data class BatchDecideResponse(
    val decisions: List<EngineDecision>
)

internal data class BrandConfigRequest(
    val name: String,
    val personality: String,
    val language: String,
    val humor: Float,
    val useEmojis: Boolean,
    val festivalCalendar: String
)

internal data class FeedbackRequest(
    val notificationId: String,
    val action: String,
    val responseTimeMs: Long?,
    val timestamp: Long
)

internal data class RepliesRequest(
    val notification: NotificationInput,
    val context: ContextInput?,
    val language: String,
    val humor: Float
)

internal data class RepliesResponse(
    val replies: List<SmartReplyResult>
)

internal data class DigestRequest(
    val notifications: List<NotificationInput>,
    val context: ContextInput?,
    val language: String
)
