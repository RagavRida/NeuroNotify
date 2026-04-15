import Foundation

// MARK: - Main SDK Entry Point

/// NeuroNotify iOS SDK — AI-powered notification intelligence.
///
/// Integration:
/// ```swift
/// let engine = NeuroNotifySDK(apiKey: "nn_live_xxx") {
///     $0.brand(name: "Swiggy", personality: "fun, food-loving")
///     $0.festivalCalendar(.india)
///     $0.language("hinglish")
///     $0.humor(0.7)
/// }
///
/// let decision = try await engine.decide(notification: myNotification)
/// ```
public final class NeuroNotifySDK {
    private let config: SDKConfig
    private let apiClient: NeuroNotifyAPIClient

    /// Initialize the SDK with an API key and configuration.
    public init(apiKey: String, configure: ((inout SDKBuilder) -> Void)? = nil) {
        var builder = SDKBuilder(apiKey: apiKey)
        configure?(&builder)
        self.config = builder.build()
        self.apiClient = NeuroNotifyAPIClient(baseURL: config.baseURL)
    }

    // MARK: - Core API

    /// Make a notification decision.
    /// Returns action (deliver/delay/silence/discard) with contextually rewritten text.
    public func decide(
        notification: NotificationInput,
        context: ContextInput? = nil
    ) async throws -> EngineDecision {
        return try await apiClient.decide(
            notification: notification,
            context: context ?? config.cachedContext,
            config: config
        )
    }

    /// Batch decide — process multiple notifications at once.
    public func decideBatch(
        notifications: [NotificationInput],
        context: ContextInput? = nil
    ) async throws -> [EngineDecision] {
        return try await apiClient.decideBatch(
            notifications: notifications,
            context: context ?? config.cachedContext,
            config: config
        )
    }

    /// Record user feedback — this is how the engine learns.
    public func recordFeedback(
        notificationId: String,
        action: UserFeedbackAction,
        responseTimeMs: Int? = nil
    ) async throws {
        try await apiClient.recordFeedback(
            notificationId: notificationId,
            action: action,
            responseTimeMs: responseTimeMs,
            config: config
        )
    }

    /// Generate smart reply suggestions for a message notification.
    public func generateReplies(
        notification: NotificationInput,
        context: ContextInput? = nil
    ) async throws -> [SmartReplyResult] {
        return try await apiClient.generateReplies(
            notification: notification,
            context: context,
            config: config
        )
    }

    /// Generate a narrative digest summary.
    public func generateDigest(
        notifications: [NotificationInput],
        context: ContextInput? = nil
    ) async throws -> DigestResult {
        return try await apiClient.generateDigest(
            notifications: notifications,
            context: context,
            config: config
        )
    }

    /// Get notification analytics for an app.
    public func getAnalytics(
        appId: String,
        periodDays: Int = 7
    ) async throws -> NotificationAnalytics {
        return try await apiClient.getAnalytics(
            appId: appId,
            periodDays: periodDays,
            config: config
        )
    }

    /// Get user behavior profile.
    public func getUserProfile(userId: String) async throws -> UserProfileResult {
        return try await apiClient.getUserProfile(userId: userId, config: config)
    }

    // MARK: - Runtime Configuration

    /// Update tone preference at runtime.
    public func setTonePreference(_ preference: TonePreferenceInput) {
        config.tonePreference = preference
    }

    /// Update cached context.
    public func updateContext(_ context: ContextInput) {
        config.cachedContext = context
    }
}

// MARK: - SDK Builder

public struct SDKBuilder {
    let apiKey: String
    var brandName: String = ""
    var brandPersonality: String = "friendly and professional"
    var festivalCal: FestivalCalendar = .india
    var lang: String = "en"
    var humorLevel: Float = 0.5
    var emojis: Bool = true
    var culturalRefs: Bool = true
    var baseURL: String = "https://api.neuronotify.ai"
    var neverJoke: [String] = []
    var toneRules: [String: ToneRule] = [:]
    var webhookURL: String? = nil

    public init(apiKey: String) {
        self.apiKey = apiKey
    }

    public mutating func brand(name: String, personality: String) {
        brandName = name
        brandPersonality = personality
    }

    public mutating func festivalCalendar(_ calendar: FestivalCalendar) { festivalCal = calendar }
    public mutating func language(_ lang: String) { self.lang = lang }
    public mutating func humor(_ level: Float) { humorLevel = min(max(level, 0), 1) }
    public mutating func useEmojis(_ enabled: Bool) { emojis = enabled }
    public mutating func culturalReferences(_ enabled: Bool) { culturalRefs = enabled }
    public mutating func baseUrl(_ url: String) { baseURL = url }
    public mutating func neverJokeAbout(_ topics: [String]) { neverJoke = topics }
    public mutating func notificationTones(_ tones: [String: ToneRule]) { toneRules = tones }
    public mutating func webhook(_ url: String) { webhookURL = url }

    func build() -> SDKConfig {
        return SDKConfig(
            apiKey: apiKey,
            brandConfig: BrandConfig(
                name: brandName,
                personality: brandPersonality,
                festivalCalendar: festivalCal,
                language: lang,
                humorLevel: humorLevel,
                useEmojis: emojis,
                culturalReferences: culturalRefs,
                neverJokeAbout: neverJoke,
                notificationTones: toneRules
            ),
            baseURL: baseURL,
            webhookURL: webhookURL
        )
    }
}
