package com.neuronotify.server.routes

import com.neuronotify.server.AuthenticationException
import com.neuronotify.server.engine.DecisionEngine
import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*

/**
 * NeuroNotify Cloud API — All routes.
 *
 * POST /v1/decide           — Single notification decision
 * POST /v1/decide/batch     — Batch notification decisions
 * POST /v1/feedback         — Record user feedback
 * POST /v1/replies          — Generate smart replies
 * POST /v1/digest           — Generate notification digest
 * GET  /v1/analytics/:appId — Get notification analytics
 * GET  /v1/profile/:userId  — Get user behavior profile
 * GET  /v1/health           — Health check
 */
fun Application.configureRouting() {
    val engine = DecisionEngine()

    routing {
        // Health check — no auth required
        get("/v1/health") {
            call.respond(mapOf(
                "status" to "healthy",
                "version" to "1.0.0",
                "timestamp" to System.currentTimeMillis()
            ))
        }

        // All API routes require authentication
        route("/v1") {
            // Auth middleware
            intercept(ApplicationCallPipeline.Call) {
                val apiKey = call.request.header("X-API-Key")
                if (apiKey.isNullOrBlank() || !engine.validateApiKey(apiKey)) {
                    throw AuthenticationException()
                }
            }

            // ──────────────────────────────────────
            // POST /v1/decide — Single decision
            // ──────────────────────────────────────
            post("/decide") {
                val request = call.receive<DecideRequest>()
                val startTime = System.currentTimeMillis()

                val decision = engine.decide(
                    notification = request.notification,
                    context = request.context,
                    brandConfig = request.brandConfig,
                    tonePreference = request.tonePreference,
                    customRules = request.customRules ?: emptyList()
                )

                val processingTime = System.currentTimeMillis() - startTime
                call.respond(decision.copy(processedInMs = processingTime))
            }

            // ──────────────────────────────────────
            // POST /v1/decide/batch — Batch decisions
            // ──────────────────────────────────────
            post("/decide/batch") {
                val request = call.receive<BatchDecideRequest>()

                if (request.notifications.size > 50) {
                    call.respond(HttpStatusCode.BadRequest, mapOf(
                        "error" to "Maximum 50 notifications per batch"
                    ))
                    return@post
                }

                val decisions = request.notifications.map { notification ->
                    engine.decide(
                        notification = notification,
                        context = request.context,
                        brandConfig = request.brandConfig,
                        tonePreference = null,
                        customRules = emptyList()
                    )
                }

                call.respond(mapOf("decisions" to decisions))
            }

            // ──────────────────────────────────────
            // POST /v1/feedback — Record feedback
            // ──────────────────────────────────────
            post("/feedback") {
                val request = call.receive<FeedbackRequest>()
                engine.recordFeedback(request)
                call.respond(mapOf("status" to "recorded"))
            }

            // ──────────────────────────────────────
            // POST /v1/replies — Smart replies
            // ──────────────────────────────────────
            post("/replies") {
                val request = call.receive<RepliesRequest>()
                val replies = engine.generateReplies(request)
                call.respond(mapOf("replies" to replies))
            }

            // ──────────────────────────────────────
            // POST /v1/digest — Generate digest
            // ──────────────────────────────────────
            post("/digest") {
                val request = call.receive<DigestRequest>()
                val digest = engine.generateDigest(request)
                call.respond(digest)
            }

            // ──────────────────────────────────────
            // GET /v1/analytics/:appId
            // ──────────────────────────────────────
            get("/analytics/{appId}") {
                val appId = call.parameters["appId"] ?: return@get call.respond(
                    HttpStatusCode.BadRequest, mapOf("error" to "appId required")
                )
                val days = call.request.queryParameters["days"]?.toIntOrNull() ?: 7
                val analytics = engine.getAnalytics(appId, days)
                call.respond(analytics)
            }

            // ──────────────────────────────────────
            // GET /v1/profile/:userId
            // ──────────────────────────────────────
            get("/profile/{userId}") {
                val userId = call.parameters["userId"] ?: return@get call.respond(
                    HttpStatusCode.BadRequest, mapOf("error" to "userId required")
                )
                val profile = engine.getUserProfile(userId)
                call.respond(profile)
            }
        }
    }
}

// ──────────────────────────────────────
// Request/Response models for the server
// ──────────────────────────────────────

data class NotificationInput(
    val id: String,
    val appId: String,
    val appName: String,
    val title: String,
    val body: String,
    val sender: String? = null,
    val category: String? = null,
    val timestamp: Long = System.currentTimeMillis(),
    val userId: String? = null,
    val metadata: Map<String, String> = emptyMap()
)

data class ContextInput(
    val timestamp: Long? = null,
    val timezone: String? = null,
    val userMode: String? = null,
    val isScreenOn: Boolean? = null,
    val isDndActive: Boolean? = null,
    val locationType: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
    val country: String? = null,
    val activity: String? = null,
    val inMeeting: Boolean? = null,
    val meetingTitle: String? = null,
    val meetingEndsAt: Long? = null,
    val weatherCondition: String? = null,
    val temperature: Int? = null,
    val recentDismissRate: Float? = null,
    val customSignals: Map<String, String> = emptyMap()
)

data class BrandConfigInput(
    val name: String = "",
    val personality: String = "friendly",
    val language: String = "en",
    val humor: Float = 0.5f,
    val useEmojis: Boolean = true,
    val festivalCalendar: String = "INDIA"
)

data class TonePreferenceInput(
    val style: String = "friendly",
    val language: String = "en",
    val humorLevel: Float = 0.5f,
    val useEmojis: Boolean = true,
    val culturalReferences: Boolean = true
)

data class DecideRequest(
    val notification: NotificationInput,
    val context: ContextInput? = null,
    val brandConfig: BrandConfigInput = BrandConfigInput(),
    val tonePreference: TonePreferenceInput? = null,
    val customRules: List<CustomRule>? = null
)

data class BatchDecideRequest(
    val notifications: List<NotificationInput>,
    val context: ContextInput? = null,
    val brandConfig: BrandConfigInput = BrandConfigInput()
)

data class CustomRule(
    val name: String,
    val condition: String,
    val action: String,
    val priority: String? = null
)

data class FeedbackRequest(
    val notificationId: String,
    val action: String,
    val responseTimeMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class RepliesRequest(
    val notification: NotificationInput,
    val context: ContextInput? = null,
    val language: String = "en",
    val humor: Float = 0.5f
)

data class DigestRequest(
    val notifications: List<NotificationInput>,
    val context: ContextInput? = null,
    val language: String = "en"
)

data class EngineDecision(
    val notificationId: String,
    val action: String,
    val priority: String,
    val rewrittenTitle: String,
    val rewrittenBody: String,
    val originalTitle: String,
    val originalBody: String,
    val toneApplied: String,
    val contextualEmoji: String? = null,
    val seasonalTag: String? = null,
    val culturalReference: String? = null,
    val delayUntilMs: Long? = null,
    val groupKey: String? = null,
    val isDuplicate: Boolean = false,
    val intent: String? = null,
    val requiresResponse: Boolean = false,
    val reasoning: String,
    val confidence: Float,
    val processedInMs: Long = 0,
    val modelUsed: String? = null
)
