import Foundation

// MARK: - Input Models

/// A notification to be evaluated by the engine.
public struct NotificationInput: Codable, Sendable {
    public let id: String
    public let appId: String
    public let appName: String
    public let title: String
    public let body: String
    public var sender: String?
    public var category: String?
    public var timestamp: TimeInterval
    public var userId: String?
    public var metadata: [String: String]

    public init(
        id: String,
        appId: String,
        appName: String,
        title: String,
        body: String,
        sender: String? = nil,
        category: String? = nil,
        timestamp: TimeInterval = Date().timeIntervalSince1970 * 1000,
        userId: String? = nil,
        metadata: [String: String] = [:]
    ) {
        self.id = id
        self.appId = appId
        self.appName = appName
        self.title = title
        self.body = body
        self.sender = sender
        self.category = category
        self.timestamp = timestamp
        self.userId = userId
        self.metadata = metadata
    }
}

/// Context signals — all optional.
public struct ContextInput: Codable, Sendable {
    public var timestamp: TimeInterval?
    public var timezone: String?
    public var userMode: String?
    public var isScreenOn: Bool?
    public var isDndActive: Bool?
    public var locationType: String?
    public var latitude: Double?
    public var longitude: Double?
    public var country: String?
    public var activity: String?
    public var inMeeting: Bool?
    public var meetingTitle: String?
    public var meetingEndsAt: TimeInterval?
    public var weatherCondition: String?
    public var temperature: Int?
    public var recentDismissRate: Float?
    public var lastAppOpenMs: TimeInterval?
    public var userEngagementScore: Float?
    public var customSignals: [String: String]

    public init(
        timestamp: TimeInterval? = nil,
        timezone: String? = nil,
        userMode: String? = nil,
        isScreenOn: Bool? = nil,
        isDndActive: Bool? = nil,
        locationType: String? = nil,
        latitude: Double? = nil,
        longitude: Double? = nil,
        country: String? = nil,
        activity: String? = nil,
        inMeeting: Bool? = nil,
        meetingTitle: String? = nil,
        meetingEndsAt: TimeInterval? = nil,
        weatherCondition: String? = nil,
        temperature: Int? = nil,
        recentDismissRate: Float? = nil,
        lastAppOpenMs: TimeInterval? = nil,
        userEngagementScore: Float? = nil,
        customSignals: [String: String] = [:]
    ) {
        self.timestamp = timestamp
        self.timezone = timezone
        self.userMode = userMode
        self.isScreenOn = isScreenOn
        self.isDndActive = isDndActive
        self.locationType = locationType
        self.latitude = latitude
        self.longitude = longitude
        self.country = country
        self.activity = activity
        self.inMeeting = inMeeting
        self.meetingTitle = meetingTitle
        self.meetingEndsAt = meetingEndsAt
        self.weatherCondition = weatherCondition
        self.temperature = temperature
        self.recentDismissRate = recentDismissRate
        self.lastAppOpenMs = lastAppOpenMs
        self.userEngagementScore = userEngagementScore
        self.customSignals = customSignals
    }
}

public struct TonePreferenceInput: Codable, Sendable {
    public var style: String
    public var language: String
    public var humorLevel: Float
    public var useEmojis: Bool
    public var culturalReferences: Bool

    public init(
        style: String = "friendly",
        language: String = "en",
        humorLevel: Float = 0.5,
        useEmojis: Bool = true,
        culturalReferences: Bool = true
    ) {
        self.style = style
        self.language = language
        self.humorLevel = humorLevel
        self.useEmojis = useEmojis
        self.culturalReferences = culturalReferences
    }
}

// MARK: - Output Models

/// The engine's decision.
public struct EngineDecision: Codable, Sendable {
    public let notificationId: String
    public let action: DecisionAction
    public let priority: DecisionPriority
    public let rewrittenTitle: String
    public let rewrittenBody: String
    public let originalTitle: String
    public let originalBody: String
    public let toneApplied: String
    public let contextualEmoji: String?
    public let seasonalTag: String?
    public let culturalReference: String?
    public let delayUntilMs: TimeInterval?
    public let optimalDeliveryWindow: String?
    public let groupKey: String?
    public let isDuplicate: Bool
    public let duplicateOfId: String?
    public let intent: String?
    public let entities: [EntityResult]
    public let requiresResponse: Bool
    public let suggestedDeadlineMs: TimeInterval?
    public let reasoning: String
    public let confidence: Float
    public let processedInMs: Int
    public let modelUsed: String?
}

public enum DecisionAction: String, Codable, Sendable {
    case deliver = "DELIVER"
    case delay = "DELAY"
    case silence = "SILENCE"
    case discard = "DISCARD"
    case batch = "BATCH"
}

public enum DecisionPriority: String, Codable, Sendable {
    case critical = "CRITICAL"
    case high = "HIGH"
    case normal = "NORMAL"
    case low = "LOW"
}

public struct EntityResult: Codable, Sendable {
    public let type: String
    public let value: String
    public let confidence: Float
}

// MARK: - Feedback

public enum UserFeedbackAction: String, Codable, Sendable {
    case opened = "OPENED"
    case dismissed = "DISMISSED"
    case ignored = "IGNORED"
    case replied = "REPLIED"
    case actionClicked = "ACTION_CLICKED"
    case expanded = "EXPANDED"
    case mutedApp = "MUTED_APP"
}

// MARK: - Smart Replies

public struct SmartReplyResult: Codable, Sendable {
    public let text: String
    public let tone: String
    public let emoji: String?
    public let confidence: Float
    public let contextUsed: String
}

// MARK: - Digest

public struct DigestResult: Codable, Sendable {
    public let title: String
    public let story: String
    public let stats: DigestStats
    public let highlights: [DigestHighlightResult]
    public let toneUsed: String
}

public struct DigestStats: Codable, Sendable {
    public let totalReceived: Int
    public let delivered: Int
    public let silenced: Int
    public let timeSavedMinutes: Int
    public let topApp: String
    public let topAppCount: Int
}

public struct DigestHighlightResult: Codable, Sendable {
    public let title: String
    public let body: String
    public let app: String
    public let reason: String
}

// MARK: - Analytics

public struct NotificationAnalytics: Codable, Sendable {
    public let appId: String
    public let periodDays: Int
    public let totalSent: Int
    public let deliveredCount: Int
    public let silencedCount: Int
    public let discardedCount: Int
    public let openRate: Float
    public let dismissRate: Float
    public let avgResponseTimeMs: Int
    public let optimalSendHours: [Int]
    public let worstSendHours: [Int]
    public let fatigueScore: Float
    public let tonePerformance: [TonePerformance]
    public let categoryBreakdown: [String: Int]
}

public struct TonePerformance: Codable, Sendable {
    public let tone: String
    public let openRate: Float
    public let sampleSize: Int
}

// MARK: - User Profile

public struct UserProfileResult: Codable, Sendable {
    public let userId: String
    public let responseStyle: String
    public let peakEngagementHour: Int
    public let quietHours: [Int]
    public let notificationFatigue: Float
    public let preferredTone: String
    public let averageDailyNotifications: Int
    public let weekdayVsWeekend: String
}

// MARK: - Configuration

public struct ToneRule: Codable, Sendable {
    public let humor: Float
    public let warmth: Float

    public init(humor: Float, warmth: Float = 0.5) {
        self.humor = humor
        self.warmth = warmth
    }
}

public enum FestivalCalendar: String, Codable, Sendable {
    case india = "INDIA"
    case usa = "USA"
    case middleEast = "MIDDLE_EAST"
    case southeastAsia = "SOUTHEAST_ASIA"
    case europe = "EUROPE"
    case japan = "JAPAN"
    case china = "CHINA"
    case custom = "CUSTOM"
}

public struct CustomRule: Codable, Sendable {
    public let name: String
    public let condition: String
    public let action: String
    public var priority: String?
    public var delayUntil: String?
    public var overrideTone: String?

    public init(name: String, condition: String, action: String,
                priority: String? = nil, delayUntil: String? = nil, overrideTone: String? = nil) {
        self.name = name
        self.condition = condition
        self.action = action
        self.priority = priority
        self.delayUntil = delayUntil
        self.overrideTone = overrideTone
    }
}
