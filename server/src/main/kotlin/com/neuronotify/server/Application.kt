package com.neuronotify.server

import com.neuronotify.server.routes.configureRouting
import io.ktor.serialization.gson.*
import io.ktor.server.application.*
import io.ktor.server.engine.*
import io.ktor.server.netty.*
import io.ktor.server.plugins.calllogging.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.plugins.statuspages.*
import io.ktor.http.*
import io.ktor.server.response.*

fun main() {
    embeddedServer(Netty, port = 8080, host = "0.0.0.0") {
        configurePlugins()
        configureRouting()
    }.start(wait = true)
}

fun Application.configurePlugins() {
    // JSON serialization
    install(ContentNegotiation) {
        gson {
            setPrettyPrinting()
            disableHtmlEscaping()
        }
    }

    // CORS for web clients
    install(CORS) {
        anyHost()
        allowHeader(HttpHeaders.ContentType)
        allowHeader("X-API-Key")
        allowMethod(HttpMethod.Post)
        allowMethod(HttpMethod.Get)
    }

    // Request logging
    install(CallLogging)

    // Error handling
    install(StatusPages) {
        exception<AuthenticationException> { call, _ ->
            call.respond(HttpStatusCode.Unauthorized, ErrorResponse(
                error = ErrorDetail("INVALID_API_KEY", "Invalid or missing API key")
            ))
        }
        exception<RateLimitException> { call, cause ->
            call.respond(HttpStatusCode.TooManyRequests, ErrorResponse(
                error = ErrorDetail("RATE_LIMITED", cause.message ?: "Rate limit exceeded",
                    retryAfterMs = 30000)
            ))
        }
        exception<Exception> { call, cause ->
            call.application.log.error("Unhandled exception", cause)
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse(
                error = ErrorDetail("SERVER_ERROR", "Internal server error")
            ))
        }
    }
}

// Error models
data class ErrorResponse(val error: ErrorDetail)
data class ErrorDetail(
    val code: String,
    val message: String,
    val retryAfterMs: Int? = null
)

class AuthenticationException : Exception("Invalid API key")
class RateLimitException(message: String = "Rate limit exceeded") : Exception(message)
