import Foundation

// MARK: - API Client

/// Communicates with the NeuroNotify Cloud API using URLSession.
/// No third-party dependencies — pure Foundation networking.
final class NeuroNotifyAPIClient {
    private let baseURL: String
    private let session: URLSession
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    init(baseURL: String) {
        self.baseURL = baseURL
        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 60
        self.session = URLSession(configuration: config)
    }

    // MARK: - Decision

    func decide(
        notification: NotificationInput,
        context: ContextInput?,
        config: SDKConfig
    ) async throws -> EngineDecision {
        let body = DecideRequest(
            notification: notification,
            context: context,
            brandConfig: BrandConfigRequest(from: config.brandConfig),
            tonePreference: config.tonePreference,
            customRules: []
        )
        return try await post(path: "/v1/decide", body: body, apiKey: config.apiKey)
    }

    func decideBatch(
        notifications: [NotificationInput],
        context: ContextInput?,
        config: SDKConfig
    ) async throws -> [EngineDecision] {
        let body = BatchDecideRequest(
            notifications: notifications,
            context: context,
            brandConfig: BrandConfigRequest(from: config.brandConfig)
        )
        let response: BatchDecideResponse = try await post(
            path: "/v1/decide/batch", body: body, apiKey: config.apiKey
        )
        return response.decisions
    }

    // MARK: - Feedback

    func recordFeedback(
        notificationId: String,
        action: UserFeedbackAction,
        responseTimeMs: Int?,
        config: SDKConfig
    ) async throws {
        let body = FeedbackRequest(
            notificationId: notificationId,
            action: action.rawValue,
            responseTimeMs: responseTimeMs,
            timestamp: Int(Date().timeIntervalSince1970 * 1000)
        )
        let _: EmptyResponse = try await post(path: "/v1/feedback", body: body, apiKey: config.apiKey)
    }

    // MARK: - Smart Replies

    func generateReplies(
        notification: NotificationInput,
        context: ContextInput?,
        config: SDKConfig
    ) async throws -> [SmartReplyResult] {
        let body = RepliesRequest(
            notification: notification,
            context: context,
            language: config.brandConfig.language,
            humor: config.brandConfig.humorLevel
        )
        let response: RepliesResponse = try await post(
            path: "/v1/replies", body: body, apiKey: config.apiKey
        )
        return response.replies
    }

    // MARK: - Digest

    func generateDigest(
        notifications: [NotificationInput],
        context: ContextInput?,
        config: SDKConfig
    ) async throws -> DigestResult {
        let body = DigestRequest(
            notifications: notifications,
            context: context,
            language: config.brandConfig.language
        )
        return try await post(path: "/v1/digest", body: body, apiKey: config.apiKey)
    }

    // MARK: - Analytics

    func getAnalytics(
        appId: String,
        periodDays: Int,
        config: SDKConfig
    ) async throws -> NotificationAnalytics {
        return try await get(
            path: "/v1/analytics/\(appId)?days=\(periodDays)",
            apiKey: config.apiKey
        )
    }

    // MARK: - User Profile

    func getUserProfile(userId: String, config: SDKConfig) async throws -> UserProfileResult {
        return try await get(path: "/v1/profile/\(userId)", apiKey: config.apiKey)
    }

    // MARK: - HTTP Helpers

    private func post<Body: Encodable, Response: Decodable>(
        path: String, body: Body, apiKey: String
    ) async throws -> Response {
        guard let url = URL(string: "\(baseURL)\(path)") else {
            throw NeuroNotifyError.invalidURL
        }

        var request = URLRequest(url: url)
        request.httpMethod = "POST"
        request.addValue(apiKey, forHTTPHeaderField: "X-API-Key")
        request.addValue("application/json", forHTTPHeaderField: "Content-Type")
        request.httpBody = try encoder.encode(body)

        let (data, response) = try await session.data(for: request)

        guard let httpResponse = response as? HTTPURLResponse else {
            throw NeuroNotifyError.invalidResponse
        }

        guard (200...299).contains(httpResponse.statusCode) else {
            let errorBody = String(data: data, encoding: .utf8)
            throw NeuroNotifyError.apiError(
                statusCode: httpResponse.statusCode,
                message: errorBody ?? "Unknown error"
            )
        }

        return try decoder.decode(Response.self, from: data)
    }

    private func get<Response: Decodable>(
        path: String, apiKey: String
    ) async throws -> Response {
        guard let url = URL(string: "\(baseURL)\(path)") else {
            throw NeuroNotifyError.invalidURL
        }

        var request = URLRequest(url: url)
        request.httpMethod = "GET"
        request.addValue(apiKey, forHTTPHeaderField: "X-API-Key")

        let (data, response) = try await session.data(for: request)

        guard let httpResponse = response as? HTTPURLResponse else {
            throw NeuroNotifyError.invalidResponse
        }

        guard (200...299).contains(httpResponse.statusCode) else {
            let errorBody = String(data: data, encoding: .utf8)
            throw NeuroNotifyError.apiError(
                statusCode: httpResponse.statusCode,
                message: errorBody ?? "Unknown error"
            )
        }

        return try decoder.decode(Response.self, from: data)
    }
}

// MARK: - Errors

public enum NeuroNotifyError: Error, LocalizedError {
    case invalidURL
    case invalidResponse
    case apiError(statusCode: Int, message: String)

    public var errorDescription: String? {
        switch self {
        case .invalidURL: return "Invalid API URL"
        case .invalidResponse: return "Invalid response from server"
        case .apiError(let code, let msg): return "API error \(code): \(msg)"
        }
    }
}

// MARK: - Internal Request/Response Models

struct DecideRequest: Codable {
    let notification: NotificationInput
    let context: ContextInput?
    let brandConfig: BrandConfigRequest
    let tonePreference: TonePreferenceInput?
    let customRules: [CustomRule]
}

struct BatchDecideRequest: Codable {
    let notifications: [NotificationInput]
    let context: ContextInput?
    let brandConfig: BrandConfigRequest
}

struct BatchDecideResponse: Codable {
    let decisions: [EngineDecision]
}

struct BrandConfigRequest: Codable {
    let name: String
    let personality: String
    let language: String
    let humor: Float
    let useEmojis: Bool
    let festivalCalendar: String

    init(from config: BrandConfig) {
        name = config.name
        personality = config.personality
        language = config.language
        humor = config.humorLevel
        useEmojis = config.useEmojis
        festivalCalendar = config.festivalCalendar.rawValue
    }
}

struct FeedbackRequest: Codable {
    let notificationId: String
    let action: String
    let responseTimeMs: Int?
    let timestamp: Int
}

struct RepliesRequest: Codable {
    let notification: NotificationInput
    let context: ContextInput?
    let language: String
    let humor: Float
}

struct RepliesResponse: Codable {
    let replies: [SmartReplyResult]
}

struct DigestRequest: Codable {
    let notifications: [NotificationInput]
    let context: ContextInput?
    let language: String
}

struct EmptyResponse: Codable {}
