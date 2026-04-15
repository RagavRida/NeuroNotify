import Foundation

// MARK: - Internal Configuration

public final class SDKConfig {
    let apiKey: String
    let brandConfig: BrandConfig
    let baseURL: String
    let webhookURL: String?
    var tonePreference: TonePreferenceInput?
    var cachedContext: ContextInput?

    init(
        apiKey: String,
        brandConfig: BrandConfig,
        baseURL: String,
        webhookURL: String?
    ) {
        self.apiKey = apiKey
        self.brandConfig = brandConfig
        self.baseURL = baseURL
        self.webhookURL = webhookURL
    }
}

public struct BrandConfig: Codable, Sendable {
    public let name: String
    public let personality: String
    public let festivalCalendar: FestivalCalendar
    public let language: String
    public let humorLevel: Float
    public let useEmojis: Bool
    public let culturalReferences: Bool
    public let neverJokeAbout: [String]
    public let notificationTones: [String: ToneRule]
}
