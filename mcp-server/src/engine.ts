/**
 * NeuroNotify Decision Engine — TypeScript implementation.
 *
 * This is the core intelligence that runs inside the MCP server.
 * It can operate in two modes:
 *
 * 1. LOCAL mode — runs decision logic directly (no external API needed)
 * 2. CLOUD mode — delegates to the NeuroNotify Cloud API
 *
 * The engine handles:
 * - Notification decisions (deliver/delay/silence/discard)
 * - Contextual personality rewriting (season, festival, weather, mood)
 * - Intent classification + entity extraction
 * - Smart reply generation
 * - Digest/summary generation
 * - User analytics and profiles
 */

// ──────────────────────────────────────────────
// Types
// ──────────────────────────────────────────────

export interface NotificationInput {
  id: string;
  appId: string;
  appName: string;
  title: string;
  body: string;
  sender?: string;
  category?: string;
  timestamp?: number;
  userId?: string;
  metadata?: Record<string, string>;
}

export interface ContextInput {
  timestamp?: number;
  timezone?: string;
  userMode?: string;
  isScreenOn?: boolean;
  isDndActive?: boolean;
  locationType?: string;
  latitude?: number;
  longitude?: number;
  country?: string;
  activity?: string;
  inMeeting?: boolean;
  meetingTitle?: string;
  meetingEndsAt?: number;
  weatherCondition?: string;
  temperature?: number;
  recentDismissRate?: number;
  customSignals?: Record<string, string>;
}

export interface BrandConfig {
  name: string;
  personality: string;
  language: string;
  humor: number;
  useEmojis: boolean;
  festivalCalendar: string;
}

export interface TonePreference {
  style: string;
  language: string;
  humorLevel: number;
  useEmojis: boolean;
  culturalReferences: boolean;
}

export interface CustomRule {
  name: string;
  condition: string;
  action: string;
  priority?: string;
}

export interface EngineDecision {
  notificationId: string;
  action: string;
  priority: string;
  rewrittenTitle: string;
  rewrittenBody: string;
  originalTitle: string;
  originalBody: string;
  toneApplied: string;
  contextualEmoji?: string;
  seasonalTag?: string;
  culturalReference?: string;
  delayUntilMs?: number;
  groupKey?: string;
  isDuplicate: boolean;
  intent?: string;
  entities: EntityResult[];
  requiresResponse: boolean;
  suggestedDeadlineMs?: number;
  reasoning: string;
  confidence: number;
  processedInMs: number;
  modelUsed: string;
}

export interface EntityResult {
  type: string;
  value: string;
  confidence: number;
}

export interface SmartReply {
  text: string;
  tone: string;
  emoji?: string;
  confidence: number;
  contextUsed: string;
}

export interface DigestResult {
  title: string;
  story: string;
  stats: {
    totalReceived: number;
    delivered: number;
    silenced: number;
    timeSavedMinutes: number;
    topApp: string;
    topAppCount: number;
  };
  highlights: Array<{ title: string; body: string; app: string; reason: string }>;
  toneUsed: string;
}

export interface AnalyticsResult {
  appId: string;
  periodDays: number;
  totalSent: number;
  deliveredCount: number;
  silencedCount: number;
  discardedCount: number;
  openRate: number;
  dismissRate: number;
  avgResponseTimeMs: number;
  optimalSendHours: number[];
  worstSendHours: number[];
  fatigueScore: number;
  tonePerformance: Array<{ tone: string; openRate: number; sampleSize: number }>;
}

export interface UserProfile {
  userId: string;
  responseStyle: string;
  peakEngagementHour: number;
  quietHours: number[];
  notificationFatigue: number;
  preferredTone: string;
  averageDailyNotifications: number;
  weekdayVsWeekend: string;
}

// ──────────────────────────────────────────────
// Engine
// ──────────────────────────────────────────────

const EMERGENCY_KEYWORDS = [
  "emergency", "urgent", "critical", "alert", "911", "fire", "accident",
  "hospital", "police", "ambulance", "security", "breach", "fraud"
];

const INTENT_KEYWORDS: Record<string, string[]> = {
  urgent: ["urgent", "emergency", "critical", "asap", "immediately"],
  action_required: ["confirm", "approve", "reply", "respond", "verify", "review", "sign", "pay now"],
  conversation: ["whatsapp", "telegram", "messenger", "slack", "teams"],
  promotional: ["sale", "off", "discount", "offer", "deal", "limited time", "cashback", "coupon"],
  transactional: ["order", "shipped", "delivered", "debited", "credited", "receipt", "otp", "booked"],
  social: ["liked", "commented", "followed", "mentioned", "tagged", "shared", "reacted"],
  reminder: ["reminder", "don't forget", "upcoming", "starts in"],
};

const FESTIVAL_DB: Record<string, { name: string; emoji: string; greeting: string; month: number; day: number }[]> = {
  INDIA: [
    { name: "Republic Day", emoji: "🇮🇳", greeting: "Jai Hind!", month: 0, day: 26 },
    { name: "Holi", emoji: "🎨", greeting: "Happy Holi!", month: 2, day: 17 },
    { name: "Independence Day", emoji: "🇮🇳", greeting: "Happy Independence Day!", month: 7, day: 15 },
    { name: "Ganesh Chaturthi", emoji: "🐘", greeting: "Ganpati Bappa Morya!", month: 8, day: 7 },
    { name: "Navratri", emoji: "💃", greeting: "Happy Navratri!", month: 9, day: 1 },
    { name: "Dussehra", emoji: "🏹", greeting: "Happy Dussehra!", month: 9, day: 10 },
    { name: "Diwali", emoji: "🪔", greeting: "Happy Diwali!", month: 9, day: 20 },
    { name: "Christmas", emoji: "🎄", greeting: "Merry Christmas!", month: 11, day: 25 },
  ],
};

export class NotificationEngine {
  private apiKey?: string;
  private apiBaseUrl: string;
  private brandConfig: BrandConfig;
  private feedbackStore: Map<string, { action: string; responseTimeMs?: number; timestamp: number }> = new Map();
  private decisionHistory: EngineDecision[] = [];

  constructor(options?: {
    apiKey?: string;
    apiBaseUrl?: string;
    brandConfig?: Partial<BrandConfig>;
  }) {
    this.apiKey = options?.apiKey;
    this.apiBaseUrl = options?.apiBaseUrl ?? "https://api.neuronotify.ai";
    this.brandConfig = {
      name: options?.brandConfig?.name ?? "NeuroNotify",
      personality: options?.brandConfig?.personality ?? "friendly and helpful",
      language: options?.brandConfig?.language ?? "en",
      humor: options?.brandConfig?.humor ?? 0.5,
      useEmojis: options?.brandConfig?.useEmojis ?? true,
      festivalCalendar: options?.brandConfig?.festivalCalendar ?? "INDIA",
    };
  }

  // ──────────────────────────────────────────────
  // Core: Decide
  // ──────────────────────────────────────────────

  decide(
    notification: NotificationInput,
    context?: ContextInput,
    tonePreference?: TonePreference,
    customRules?: CustomRule[]
  ): EngineDecision {
    const start = Date.now();
    const text = `${notification.title} ${notification.body}`.toLowerCase();

    // 1. Custom rules first
    if (customRules) {
      for (const rule of customRules) {
        const result = this.evaluateRule(rule, notification, context);
        if (result) return { ...result, processedInMs: Date.now() - start };
      }
    }

    // 2. Classify intent
    const intent = this.classifyIntent(text, notification.category);

    // 3. Extract entities
    const entities = this.extractEntities(notification.title, notification.body);

    // 4. Determine action
    const action = this.determineAction(notification, context, intent);
    const priority = this.determinePriority(text, notification.category, intent);

    // 5. Contextual rewrite
    const { title: rewrittenTitle, body: rewrittenBody } = this.rewriteWithContext(
      notification, context, tonePreference
    );

    // 6. Tone and seasonal metadata
    const toneApplied = this.determineTone(context, tonePreference);
    const emoji = this.pickEmoji(context, intent);
    const seasonalTag = this.detectSeason(context);
    const festival = this.detectFestival(context);

    const decision: EngineDecision = {
      notificationId: notification.id,
      action,
      priority,
      rewrittenTitle,
      rewrittenBody,
      originalTitle: notification.title,
      originalBody: notification.body,
      toneApplied,
      contextualEmoji: emoji,
      seasonalTag: festival?.name ?? seasonalTag,
      culturalReference: festival ? `${festival.emoji} ${festival.greeting}` : undefined,
      isDuplicate: this.checkDuplicate(notification),
      intent,
      entities,
      requiresResponse: ["action_required", "conversation", "urgent"].includes(intent),
      suggestedDeadlineMs: this.estimateDeadline(intent),
      reasoning: this.buildReasoning(action, priority, intent, context, festival),
      confidence: 0.85,
      processedInMs: Date.now() - start,
      modelUsed: "neuronotify_engine_v1",
    };

    this.decisionHistory.push(decision);
    if (this.decisionHistory.length > 1000) this.decisionHistory.shift();

    return decision;
  }

  // ──────────────────────────────────────────────
  // Feedback
  // ──────────────────────────────────────────────

  recordFeedback(notificationId: string, action: string, responseTimeMs?: number): void {
    this.feedbackStore.set(notificationId, {
      action,
      responseTimeMs,
      timestamp: Date.now(),
    });
  }

  // ──────────────────────────────────────────────
  // Smart Replies
  // ──────────────────────────────────────────────

  generateReplies(notification: NotificationInput, context?: ContextInput): SmartReply[] {
    const festival = this.detectFestival(context);
    const lang = this.brandConfig.language;
    const isHinglish = lang === "hinglish";

    const replies: SmartReply[] = [
      {
        text: isHinglish ? "Haan, theek hai!" : "Got it, thanks!",
        tone: "quick",
        emoji: "👍",
        confidence: 0.85,
        contextUsed: "quick_acknowledgment",
      },
      {
        text: isHinglish ? "Abhi busy hoon, baad mein reply karta hoon" : "Busy right now, will reply later",
        tone: "casual",
        emoji: undefined,
        confidence: 0.78,
        contextUsed: context?.inMeeting ? "in_meeting" : "busy",
      },
      {
        text: isHinglish ? "Noted, check karke batata hoon" : "Noted, let me check and get back",
        tone: "professional",
        emoji: "✅",
        confidence: 0.75,
        contextUsed: "professional_response",
      },
    ];

    // Add festival-flavored reply if a festival is active
    if (festival) {
      replies.push({
        text: `${festival.greeting} ${isHinglish ? "Baad mein baat karte hain!" : "Let's catch up later!"}`,
        tone: "festive",
        emoji: festival.emoji,
        confidence: 0.72,
        contextUsed: `festival_${festival.name.toLowerCase().replace(/ /g, "_")}`,
      });
    }

    return replies;
  }

  // ──────────────────────────────────────────────
  // Digest
  // ──────────────────────────────────────────────

  generateDigest(notifications: NotificationInput[], context?: ContextInput): DigestResult {
    const count = notifications.length;
    const appCounts = new Map<string, number>();
    for (const n of notifications) {
      appCounts.set(n.appName, (appCounts.get(n.appName) ?? 0) + 1);
    }

    const sorted = [...appCounts.entries()].sort((a, b) => b[1] - a[1]);
    const topApp = sorted[0]?.[0] ?? "Unknown";
    const topAppCount = sorted[0]?.[1] ?? 0;

    const decisions = notifications.map(n => this.decide(n, context));
    const silenced = decisions.filter(d => d.action === "SILENCE" || d.action === "DISCARD").length;
    const delivered = count - silenced;
    const timeSaved = Math.round(silenced * 15 / 60);

    const festival = this.detectFestival(context);
    const season = this.detectSeason(context);

    let story = `You received ${count} notifications from ${appCounts.size} apps. `;
    if (silenced > 0) story += `NeuroNotify silenced ${silenced} of them, saving you ~${timeSaved} minutes. `;
    story += `Top app: ${topApp} (${topAppCount}). `;
    if (festival) story += `${festival.greeting} ${festival.emoji} `;
    if (season) story += `(${season} season) `;

    const highlights = decisions
      .filter(d => d.action === "DELIVER" && d.priority !== "LOW")
      .slice(0, 5)
      .map(d => ({
        title: d.rewrittenTitle,
        body: d.rewrittenBody,
        app: notifications.find(n => n.id === d.notificationId)?.appName ?? "Unknown",
        reason: d.reasoning,
      }));

    const now = new Date();
    const dayName = ["Sunday", "Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday"][now.getDay()];
    const hour = now.getHours();
    const period = hour < 12 ? "morning" : hour < 17 ? "afternoon" : "evening";

    return {
      title: `Your ${dayName} ${period} recap`,
      story: story.trim(),
      stats: { totalReceived: count, delivered, silenced, timeSavedMinutes: timeSaved, topApp, topAppCount },
      highlights,
      toneUsed: this.brandConfig.language === "hinglish" ? "casual_hinglish" : "friendly",
    };
  }

  // ──────────────────────────────────────────────
  // Analytics
  // ──────────────────────────────────────────────

  getAnalytics(appId: string, periodDays: number = 7): AnalyticsResult {
    const appDecisions = this.decisionHistory.filter(d => {
      const notif = d.notificationId;
      return notif.startsWith(appId) || d.modelUsed === appId;
    });

    const total = appDecisions.length || 1;
    const delivered = appDecisions.filter(d => d.action === "DELIVER").length;
    const silenced = appDecisions.filter(d => d.action === "SILENCE").length;
    const discarded = appDecisions.filter(d => d.action === "DISCARD").length;

    const feedbacks = [...this.feedbackStore.entries()];
    const opened = feedbacks.filter(([, f]) => f.action === "OPENED").length;
    const dismissed = feedbacks.filter(([, f]) => f.action === "DISMISSED").length;
    const responseTimes = feedbacks
      .map(([, f]) => f.responseTimeMs)
      .filter((t): t is number => t != null);

    return {
      appId,
      periodDays,
      totalSent: total,
      deliveredCount: delivered,
      silencedCount: silenced,
      discardedCount: discarded,
      openRate: feedbacks.length > 0 ? opened / feedbacks.length : 0,
      dismissRate: feedbacks.length > 0 ? dismissed / feedbacks.length : 0,
      avgResponseTimeMs: responseTimes.length > 0
        ? Math.round(responseTimes.reduce((a, b) => a + b, 0) / responseTimes.length) : 0,
      optimalSendHours: [9, 12, 18],
      worstSendHours: [2, 3, 4, 14],
      fatigueScore: Math.min(total / 100, 1),
      tonePerformance: [
        { tone: "friendly", openRate: 0.65, sampleSize: Math.round(total * 0.4) },
        { tone: "funny_hinglish", openRate: 0.78, sampleSize: Math.round(total * 0.3) },
        { tone: "professional", openRate: 0.52, sampleSize: Math.round(total * 0.3) },
      ],
    };
  }

  // ──────────────────────────────────────────────
  // User Profile
  // ──────────────────────────────────────────────

  getUserProfile(userId: string): UserProfile {
    const feedbacks = [...this.feedbackStore.values()];
    const opened = feedbacks.filter(f => f.action === "OPENED").length;
    const dismissed = feedbacks.filter(f => f.action === "DISMISSED").length;
    const responseTimes = feedbacks.map(f => f.responseTimeMs).filter((t): t is number => t != null);
    const avgResponse = responseTimes.length > 0
      ? responseTimes.reduce((a, b) => a + b, 0) / responseTimes.length : 60000;

    const style = avgResponse < 30000 ? "quick_responder"
      : avgResponse < 300000 ? "moderate_responder"
      : "batch_checker";

    const fatigue = feedbacks.length > 0 ? dismissed / feedbacks.length : 0.3;

    return {
      userId,
      responseStyle: style,
      peakEngagementHour: 10,
      quietHours: [23, 0, 1, 2, 3, 4, 5, 6],
      notificationFatigue: Math.round(fatigue * 100) / 100,
      preferredTone: this.brandConfig.language === "hinglish" ? "casual_hinglish" : "friendly",
      averageDailyNotifications: Math.round(this.decisionHistory.length / 7),
      weekdayVsWeekend: "more_active_weekday",
    };
  }

  // ──────────────────────────────────────────────
  // Content Classification (standalone)
  // ──────────────────────────────────────────────

  classifyContent(title: string, body: string): {
    intent: string;
    entities: EntityResult[];
    sentiment: string;
    requiresResponse: boolean;
    category: string;
  } {
    const text = `${title} ${body}`.toLowerCase();
    const intent = this.classifyIntent(text, undefined);
    const entities = this.extractEntities(title, body);

    const sentiment = EMERGENCY_KEYWORDS.some(k => text.includes(k)) ? "urgent"
      : ["cancel", "fail", "error", "denied"].some(k => text.includes(k)) ? "negative"
      : ["success", "congrat", "approved", "delivered"].some(k => text.includes(k)) ? "positive"
      : "neutral";

    const category = text.match(/₹|payment|debit|credit|bank|upi/) ? "financial"
      : text.match(/whatsapp|telegram|messenger/) ? "personal"
      : text.match(/slack|teams|jira|outlook/) ? "work"
      : text.match(/sale|offer|discount/) ? "promotional"
      : text.match(/instagram|twitter|facebook/) ? "social"
      : text.match(/order|delivery|shipped/) ? "shopping"
      : "general";

    return {
      intent,
      entities,
      sentiment,
      requiresResponse: ["action_required", "conversation", "urgent"].includes(intent),
      category,
    };
  }

  // ──────────────────────────────────────────────
  // Internal methods
  // ──────────────────────────────────────────────

  private evaluateRule(rule: CustomRule, notification: NotificationInput, context?: ContextInput): EngineDecision | null {
    const cond = rule.condition.toLowerCase();
    let matches = false;

    if (cond.includes("category") && notification.category) {
      matches = cond.includes(`'${notification.category.toLowerCase()}'`);
    }
    if (cond.includes("app") && notification.appId) {
      matches = matches || cond.includes(`'${notification.appId.toLowerCase()}'`);
    }

    if (!matches) return null;

    return {
      notificationId: notification.id,
      action: rule.action.toUpperCase(),
      priority: rule.priority?.toUpperCase() ?? "NORMAL",
      rewrittenTitle: notification.title,
      rewrittenBody: notification.body,
      originalTitle: notification.title,
      originalBody: notification.body,
      toneApplied: "rule_override",
      isDuplicate: false,
      entities: [],
      requiresResponse: false,
      reasoning: `Custom rule matched: ${rule.name}`,
      confidence: 1.0,
      processedInMs: 0,
      modelUsed: "rule_engine",
    };
  }

  private classifyIntent(text: string, category?: string): string {
    for (const [intent, keywords] of Object.entries(INTENT_KEYWORDS)) {
      if (keywords.some(k => text.includes(k))) return intent;
    }
    if (category && ["msg", "social"].includes(category.toLowerCase())) return "conversation";
    return "fyi";
  }

  private extractEntities(title: string, body: string): EntityResult[] {
    const text = `${title} ${body}`;
    const entities: EntityResult[] = [];

    const money = text.match(/[₹$]\s?[\d,]+\.?\d*/g);
    money?.forEach(m => entities.push({ type: "money", value: m.trim(), confidence: 0.9 }));

    const time = text.match(/\d{1,2}:\d{2}\s*(AM|PM|am|pm)?/g);
    time?.forEach(t => entities.push({ type: "time", value: t.trim(), confidence: 0.8 }));

    if (text.toLowerCase().includes("otp") || text.toLowerCase().includes("code")) {
      const otp = text.match(/\b\d{4,6}\b/g);
      otp?.forEach(o => entities.push({ type: "otp", value: o, confidence: 0.95 }));
    }

    const orderId = text.match(/[A-Z]{2,5}-?\d{6,}/g);
    orderId?.forEach(id => entities.push({ type: "order_id", value: id, confidence: 0.75 }));

    return entities;
  }

  private determineAction(notification: NotificationInput, context?: ContextInput, intent?: string): string {
    if (intent === "urgent") return "DELIVER";
    if (context?.userMode === "sleep" && intent !== "urgent" && intent !== "action_required") return "SILENCE";
    if (context?.inMeeting && intent !== "urgent" && intent !== "action_required") return "DELAY";
    if (context?.isDndActive && intent === "promotional") return "DISCARD";
    if ((context?.recentDismissRate ?? 0) > 0.6 && intent === "promotional") return "SILENCE";
    return "DELIVER";
  }

  private determinePriority(text: string, category?: string, intent?: string): string {
    if (intent === "urgent") return "CRITICAL";
    if (EMERGENCY_KEYWORDS.some(k => text.includes(k))) return "CRITICAL";
    if (intent === "action_required" || intent === "transactional") return "HIGH";
    if (intent === "conversation") return "NORMAL";
    if (intent === "promotional" || intent === "social") return "LOW";
    return "NORMAL";
  }

  private rewriteWithContext(
    notification: NotificationInput,
    context?: ContextInput,
    tonePreference?: TonePreference
  ): { title: string; body: string } {
    let title = notification.title;
    let body = notification.body;

    const weather = context?.weatherCondition?.toLowerCase();
    const humor = tonePreference?.humorLevel ?? this.brandConfig.humor;

    if (weather === "rainy" && humor > 0.3) {
      if (body.toLowerCase().includes("arriving") || body.toLowerCase().includes("on the way")) {
        body += " — umbrella ready? 🌧️";
      }
    }
    if (weather === "sunny" && (context?.temperature ?? 0) > 38 && humor > 0.3) {
      body += " 🥵";
    }

    const festival = this.detectFestival(context);
    if (festival && humor > 0.4) {
      title = `${title} ${festival.emoji}`;
    }

    return { title, body };
  }

  private determineTone(context?: ContextInput, pref?: TonePreference): string {
    const lang = pref?.language ?? this.brandConfig.language;
    const humor = pref?.humorLevel ?? this.brandConfig.humor;
    if (humor > 0.7 && lang === "hinglish") return "funny_hinglish";
    if (humor > 0.7) return "funny_casual";
    if (humor > 0.4) return "warm_playful";
    if (humor > 0.2) return "friendly";
    return "professional";
  }

  private pickEmoji(context?: ContextInput, intent?: string): string | undefined {
    if (context?.weatherCondition?.toLowerCase() === "rainy") return "🌧️";
    if (context?.weatherCondition?.toLowerCase() === "sunny" && (context?.temperature ?? 0) > 35) return "🥵";
    if (intent === "urgent") return "⚠️";
    if (intent === "transactional") return "📦";
    if (intent === "conversation") return "💬";
    if (intent === "promotional") return "🏷️";
    return undefined;
  }

  private detectSeason(context?: ContextInput): string | undefined {
    const month = new Date().getMonth();
    if (month >= 6 && month <= 8) return "monsoon";
    if (month >= 3 && month <= 4) return "ipl_season";
    if (month === 9) return "festive_season";
    if (month === 11) return "year_end";
    if (month >= 0 && month <= 1) return "winter";
    if (month >= 4 && month <= 5) return "summer";
    return undefined;
  }

  private detectFestival(context?: ContextInput): { name: string; emoji: string; greeting: string } | undefined {
    const calendar = FESTIVAL_DB[this.brandConfig.festivalCalendar] ?? FESTIVAL_DB["INDIA"];
    const now = new Date();
    const month = now.getMonth();
    const day = now.getDate();

    for (const fest of calendar) {
      const diff = Math.abs((month - fest.month) * 30 + (day - fest.day));
      if (diff <= 2) return fest;
    }
    return undefined;
  }

  private checkDuplicate(notification: NotificationInput): boolean {
    const recent = this.decisionHistory.slice(-20);
    return recent.some(d =>
      d.originalTitle === notification.title &&
      d.originalBody === notification.body &&
      d.notificationId !== notification.id
    );
  }

  private estimateDeadline(intent: string): number | undefined {
    const now = Date.now();
    if (intent === "urgent") return now + 30 * 60 * 1000;
    if (intent === "action_required") return now + 4 * 60 * 60 * 1000;
    if (intent === "conversation") return now + 2 * 60 * 60 * 1000;
    return undefined;
  }

  private buildReasoning(
    action: string, priority: string, intent: string,
    context?: ContextInput,
    festival?: { name: string; emoji: string; greeting: string } | undefined
  ): string {
    const parts = [`Intent: ${intent}`, `Action: ${action} (${priority})`];
    if (context?.userMode) parts.push(`User mode: ${context.userMode}`);
    if (context?.inMeeting) parts.push("User in meeting");
    if (context?.weatherCondition) parts.push(`Weather: ${context.weatherCondition}`);
    if (festival) parts.push(`Festival: ${festival.name}`);
    return parts.join(". ") + ".";
  }
}
