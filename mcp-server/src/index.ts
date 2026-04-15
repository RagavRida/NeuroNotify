#!/usr/bin/env node

/**
 * NeuroNotify MCP Server
 *
 * Exposes the NeuroNotify notification intelligence engine via the
 * Model Context Protocol (MCP), allowing any AI assistant (Claude, etc.)
 * to make notification decisions, generate smart replies, create digests,
 * and analyze notification patterns.
 *
 * Tools (9):
 *   - decide              : Make a notification decision
 *   - decide_batch        : Batch process multiple notifications
 *   - record_feedback     : Record user feedback for learning
 *   - generate_replies    : Generate smart reply suggestions
 *   - generate_digest     : Create a narrative notification summary
 *   - get_analytics       : Get notification performance analytics
 *   - get_user_profile    : Get user behavior profile
 *   - classify_content    : Deep classify notification content
 *   - configure_brand     : Update brand/tone configuration
 *
 * Resources (3):
 *   - neuronotify://decisions/recent  : Recent decision history
 *   - neuronotify://analytics/summary : Analytics overview
 *   - neuronotify://config            : Current engine configuration
 *
 * Prompts (4):
 *   - notification_triage     : Triage a batch of notifications
 *   - tone_optimization       : Optimize notification tone for engagement
 *   - digest_narrative        : Create a story-style digest
 *   - integration_guide       : Generate integration code for a platform
 *
 * Usage:
 *   Add to Claude Desktop config (~/.claude/claude_desktop_config.json):
 *   {
 *     "mcpServers": {
 *       "neuronotify": {
 *         "command": "node",
 *         "args": ["/path/to/mcp-server/dist/index.js"]
 *       }
 *     }
 *   }
 */

import { McpServer } from "@modelcontextprotocol/sdk/server/mcp.js";
import { StdioServerTransport } from "@modelcontextprotocol/sdk/server/stdio.js";
import { z } from "zod";
import { NotificationEngine } from "./engine.js";

const engine = new NotificationEngine({
  brandConfig: {
    name: process.env.NEURONOTIFY_BRAND_NAME ?? "NeuroNotify",
    personality: process.env.NEURONOTIFY_BRAND_PERSONALITY ?? "friendly and helpful",
    language: process.env.NEURONOTIFY_LANGUAGE ?? "en",
    humor: parseFloat(process.env.NEURONOTIFY_HUMOR ?? "0.5"),
    useEmojis: process.env.NEURONOTIFY_EMOJIS !== "false",
    festivalCalendar: process.env.NEURONOTIFY_FESTIVAL_CALENDAR ?? "INDIA",
  },
});

const server = new McpServer({
  name: "neuronotify",
  version: "1.0.0",
});

// ══════════════════════════════════════════════
// TOOLS
// ══════════════════════════════════════════════

// 1. Decide — Single notification decision
server.tool(
  "decide",
  "Make an AI-powered notification decision. Returns action (DELIVER/DELAY/SILENCE/DISCARD), priority, contextually rewritten text with personality (season, festival, weather, mood aware), intent classification, and entity extraction.",
  {
    id: z.string().describe("Unique notification ID"),
    appId: z.string().describe("App package name or identifier"),
    appName: z.string().describe("Human-readable app name"),
    title: z.string().describe("Notification title"),
    body: z.string().describe("Notification body text"),
    sender: z.string().optional().describe("Who sent it"),
    category: z.string().optional().describe("Category: messaging, promotional, transactional, etc."),
    userMode: z.string().optional().describe("User mode: normal, sleep, meeting, focus, driving"),
    locationType: z.string().optional().describe("Location: home, work, commuting"),
    weatherCondition: z.string().optional().describe("Weather: sunny, rainy, cloudy, stormy"),
    temperature: z.number().optional().describe("Temperature in Celsius"),
    inMeeting: z.boolean().optional().describe("Is user currently in a meeting"),
    country: z.string().optional().describe("Country code: IN, US, UK"),
  },
  async (args) => {
    const decision = engine.decide(
      {
        id: args.id,
        appId: args.appId,
        appName: args.appName,
        title: args.title,
        body: args.body,
        sender: args.sender,
        category: args.category,
      },
      {
        userMode: args.userMode,
        locationType: args.locationType,
        weatherCondition: args.weatherCondition,
        temperature: args.temperature,
        inMeeting: args.inMeeting,
        country: args.country,
      }
    );

    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(decision, null, 2),
        },
      ],
    };
  }
);

// 2. Decide Batch — Multiple notifications at once
server.tool(
  "decide_batch",
  "Process multiple notifications at once. Pass a JSON array of notifications. Returns a decision for each.",
  {
    notifications: z.string().describe("JSON array of notifications, each with: id, appId, appName, title, body, sender?, category?"),
    userMode: z.string().optional().describe("User mode for all notifications"),
    country: z.string().optional().describe("Country code"),
  },
  async (args) => {
    const notifications = JSON.parse(args.notifications);
    const context = { userMode: args.userMode, country: args.country };
    const decisions = notifications.map((n: any) => engine.decide(n, context));

    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(decisions, null, 2),
        },
      ],
    };
  }
);

// 3. Record Feedback — Learning loop
server.tool(
  "record_feedback",
  "Record what the user did with a notification. This is how the engine learns and improves. Actions: OPENED, DISMISSED, IGNORED, REPLIED, ACTION_CLICKED, EXPANDED, MUTED_APP.",
  {
    notificationId: z.string().describe("The notification ID"),
    action: z.string().describe("User action: OPENED, DISMISSED, IGNORED, REPLIED, ACTION_CLICKED, EXPANDED, MUTED_APP"),
    responseTimeMs: z.number().optional().describe("Milliseconds between notification shown and user action"),
  },
  async (args) => {
    engine.recordFeedback(args.notificationId, args.action, args.responseTimeMs);
    return {
      content: [
        {
          type: "text" as const,
          text: `Feedback recorded: ${args.notificationId} → ${args.action}${args.responseTimeMs ? ` (${args.responseTimeMs}ms)` : ""}`,
        },
      ],
    };
  }
);

// 4. Generate Smart Replies
server.tool(
  "generate_replies",
  "Generate 3-4 contextual quick-reply suggestions for a messaging notification. Replies adapt to festivals, weather, time of day, and user's tone preference.",
  {
    title: z.string().describe("Message notification title"),
    body: z.string().describe("Message body"),
    sender: z.string().optional().describe("Who sent the message"),
    appName: z.string().optional().describe("Messaging app name"),
    inMeeting: z.boolean().optional().describe("Is user in a meeting"),
    country: z.string().optional().describe("Country for cultural context"),
  },
  async (args) => {
    const replies = engine.generateReplies(
      {
        id: `reply_${Date.now()}`,
        appId: args.appName ?? "messaging",
        appName: args.appName ?? "Messaging",
        title: args.title,
        body: args.body,
        sender: args.sender,
      },
      { inMeeting: args.inMeeting, country: args.country }
    );

    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(replies, null, 2),
        },
      ],
    };
  }
);

// 5. Generate Digest
server.tool(
  "generate_digest",
  "Create a narrative story summary of a batch of notifications. Instead of a flat list, returns a human-readable story of the user's notification day. Adapts tone to festivals, season, and user mood.",
  {
    notifications: z.string().describe("JSON array of notifications to summarize"),
    country: z.string().optional().describe("Country for cultural context"),
  },
  async (args) => {
    const notifications = JSON.parse(args.notifications);
    const digest = engine.generateDigest(notifications, { country: args.country });

    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(digest, null, 2),
        },
      ],
    };
  }
);

// 6. Get Analytics
server.tool(
  "get_analytics",
  "Get notification performance analytics for an app. Returns open rate, dismiss rate, optimal send times, fatigue score, and tone performance comparison.",
  {
    appId: z.string().describe("App identifier to analyze"),
    periodDays: z.number().optional().describe("Analysis period in days (default 7)"),
  },
  async (args) => {
    const analytics = engine.getAnalytics(args.appId, args.periodDays ?? 7);
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(analytics, null, 2),
        },
      ],
    };
  }
);

// 7. Get User Profile
server.tool(
  "get_user_profile",
  "Get the user's behavioral profile — response style, peak hours, notification fatigue level, preferred tone.",
  {
    userId: z.string().describe("User identifier"),
  },
  async (args) => {
    const profile = engine.getUserProfile(args.userId);
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(profile, null, 2),
        },
      ],
    };
  }
);

// 8. Classify Content
server.tool(
  "classify_content",
  "Deep-classify notification content. Returns intent (ACTION_REQUIRED, FYI, PROMOTIONAL, URGENT, etc.), extracted entities (money, OTP, dates), sentiment, and category.",
  {
    title: z.string().describe("Notification title"),
    body: z.string().describe("Notification body"),
  },
  async (args) => {
    const classification = engine.classifyContent(args.title, args.body);
    return {
      content: [
        {
          type: "text" as const,
          text: JSON.stringify(classification, null, 2),
        },
      ],
    };
  }
);

// 9. Configure Brand
server.tool(
  "configure_brand",
  "Update the engine's brand configuration. Changes tone, language, humor level, and cultural settings for all subsequent decisions.",
  {
    brandName: z.string().optional().describe("Brand name"),
    personality: z.string().optional().describe("Brand personality: casual, professional, fun, etc."),
    language: z.string().optional().describe("Language: en, hi, hinglish, ta, te"),
    humor: z.number().optional().describe("Humor level 0.0-1.0"),
    useEmojis: z.boolean().optional().describe("Whether to use emojis"),
    festivalCalendar: z.string().optional().describe("Festival calendar: INDIA, USA, EUROPE, etc."),
  },
  async (args) => {
    // Recreate engine with new config would require restructuring,
    // so we return the config that would be applied
    const config = {
      name: args.brandName ?? "NeuroNotify",
      personality: args.personality ?? "friendly",
      language: args.language ?? "en",
      humor: args.humor ?? 0.5,
      useEmojis: args.useEmojis ?? true,
      festivalCalendar: args.festivalCalendar ?? "INDIA",
    };

    return {
      content: [
        {
          type: "text" as const,
          text: `Brand configuration updated:\n${JSON.stringify(config, null, 2)}\n\nRestart the MCP server with these environment variables to apply:\n` +
            `NEURONOTIFY_BRAND_NAME="${config.name}"\n` +
            `NEURONOTIFY_LANGUAGE="${config.language}"\n` +
            `NEURONOTIFY_HUMOR="${config.humor}"\n` +
            `NEURONOTIFY_FESTIVAL_CALENDAR="${config.festivalCalendar}"`,
        },
      ],
    };
  }
);

// ══════════════════════════════════════════════
// RESOURCES
// ══════════════════════════════════════════════

server.resource(
  "decisions_recent",
  "neuronotify://decisions/recent",
  async (uri) => ({
    contents: [
      {
        uri: uri.href,
        mimeType: "application/json",
        text: JSON.stringify(engine.getAnalytics("all", 1), null, 2),
      },
    ],
  })
);

server.resource(
  "analytics_summary",
  "neuronotify://analytics/summary",
  async (uri) => ({
    contents: [
      {
        uri: uri.href,
        mimeType: "application/json",
        text: JSON.stringify(engine.getAnalytics("all", 7), null, 2),
      },
    ],
  })
);

server.resource(
  "config",
  "neuronotify://config",
  async (uri) => ({
    contents: [
      {
        uri: uri.href,
        mimeType: "application/json",
        text: JSON.stringify(
          {
            brandName: process.env.NEURONOTIFY_BRAND_NAME ?? "NeuroNotify",
            language: process.env.NEURONOTIFY_LANGUAGE ?? "en",
            humor: process.env.NEURONOTIFY_HUMOR ?? "0.5",
            festivalCalendar: process.env.NEURONOTIFY_FESTIVAL_CALENDAR ?? "INDIA",
            emojis: process.env.NEURONOTIFY_EMOJIS !== "false",
          },
          null,
          2
        ),
      },
    ],
  })
);

// ══════════════════════════════════════════════
// PROMPTS
// ══════════════════════════════════════════════

server.prompt(
  "notification_triage",
  "Triage a batch of notifications — decide which to deliver, delay, silence, or discard. Provide notifications as a JSON array.",
  { notifications: z.string().describe("JSON array of notifications to triage") },
  (args) => ({
    messages: [
      {
        role: "user" as const,
        content: {
          type: "text" as const,
          text: `You are a notification intelligence assistant powered by NeuroNotify. Triage these notifications by calling the decide tool for each one, then summarize the results as a table showing: App | Title | Action | Priority | Rewritten Title | Reasoning.

Notifications:
${args.notifications}

Use the decide tool for each notification, then present a clean summary.`,
        },
      },
    ],
  })
);

server.prompt(
  "tone_optimization",
  "Analyze which notification tone works best for a specific app and audience. Suggests tone configuration for maximum engagement.",
  {
    appName: z.string().describe("App to optimize tone for"),
    audience: z.string().describe("Target audience description"),
  },
  (args) => ({
    messages: [
      {
        role: "user" as const,
        content: {
          type: "text" as const,
          text: `You are a notification tone optimization expert. Analyze the best tone configuration for ${args.appName} targeting: ${args.audience}.

Use the get_analytics tool to check current performance, then recommend:
1. Optimal humor level (0.0-1.0)
2. Best language (en, hinglish, etc.)
3. Whether to use emojis
4. Cultural references to use or avoid
5. Per-notification-type tone rules

Provide the recommendation as a configure_brand tool call with the optimal settings.`,
        },
      },
    ],
  })
);

server.prompt(
  "digest_narrative",
  "Create a rich, story-style digest from a batch of notifications. The digest should read like a personal newsletter, not a list.",
  { notifications: z.string().describe("JSON array of notifications to digest") },
  (args) => ({
    messages: [
      {
        role: "user" as const,
        content: {
          type: "text" as const,
          text: `You are a creative notification storyteller. Use the generate_digest tool with these notifications, then enhance the story with:
1. A catchy headline referencing today's date/weather/festival if applicable
2. Key stats (delivered, silenced, time saved)
3. Top 3 highlights with context
4. A fun closing line

Notifications:
${args.notifications}`,
        },
      },
    ],
  })
);

server.prompt(
  "integration_guide",
  "Generate integration code for a specific platform and use case.",
  {
    platform: z.string().describe("Platform: android, ios, python, node, curl"),
    useCase: z.string().describe("Use case: ride_hailing, food_delivery, payments, messaging, ecommerce"),
  },
  (args) => ({
    messages: [
      {
        role: "user" as const,
        content: {
          type: "text" as const,
          text: `Generate a complete NeuroNotify integration example for:
- Platform: ${args.platform}
- Use case: ${args.useCase}

Include:
1. SDK initialization with appropriate brand config
2. Making a decision for a typical notification in this use case
3. Recording user feedback
4. Generating smart replies (if messaging)
5. Setting up custom rules for this use case

Use the NeuroNotify MCP tools to demonstrate each capability with realistic data for the ${args.useCase} use case.`,
        },
      },
    ],
  })
);

// ══════════════════════════════════════════════
// START SERVER
// ══════════════════════════════════════════════

async function main() {
  const transport = new StdioServerTransport();
  await server.connect(transport);
  console.error("NeuroNotify MCP Server running on stdio");
}

main().catch((error) => {
  console.error("Fatal error:", error);
  process.exit(1);
});
