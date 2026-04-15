package com.neuronotify.ai.prompts

import com.google.gson.Gson
import com.neuronotify.ai.tone.ToneDirective
import com.neuronotify.context.ContextSnapshot
import com.neuronotify.data.model.NotificationEntity

/**
 * Builds structured prompts for the LLM decision engine.
 * Now includes contextual personality tone directives for
 * season-aware, festival-aware, weather-aware, mood-adaptive rewriting.
 */
class PromptBuilder {

    private val gson = Gson()

    companion object {
        const val SYSTEM_PROMPT = """You are NeuroNotify, an intelligent notification assistant with a contextual personality engine. Your role is to:

1. DECIDE the best action for each notification (deliver now, delay, silence, or discard)
2. REWRITE the notification text with contextual personality — adapting tone based on the user's current context (season, weather, festival, mood, time of day, trending events)

Guidelines:
1. CRITICAL notifications (emergencies, financial alerts, family) should always be delivered immediately — NEVER add humor to these
2. Consider the user's current context when deciding to delay
3. REWRITE notifications using the provided tone directive — match the style, humor level, language, and cultural references specified
4. Group related notifications when appropriate
5. Default to silence for promotional/spam content unless user has shown interest
6. When a festival is active, weave in festival flavor naturally (not forced)
7. Weather and season references should feel organic, not shoehorned
8. If the user mood is stressed/irritated, prioritize brevity over personality
9. Language preference must be respected — if "hinglish", mix Hindi and English naturally

Always respond with valid JSON in the specified format."""

        const val PROMPT_TEMPLATE = """## Notification
- **App**: {{app_name}}
- **Sender**: {{sender}}
- **Title**: {{title}}
- **Body**: {{body}}
- **Category**: {{category}}

## Current Context
{{context_json}}

## User Profile
- **Priority Score for this sender**: {{priority_score}}/100
- **User Preferences**: {{user_preferences}}
- **Current Mode**: {{user_mode}}

## Tone Directive
{{tone_directive}}

## Instructions
Analyze this notification and decide:
1. Should it be shown now, delayed, stored silently, or discarded?
2. What priority level (critical/important/low)?
3. REWRITE the notification text following the tone directive above. The rewrite should:
   - Match the specified style ({{tone_style}})
   - Use humor level: {{humor_level}} (0=serious, 1=maximum fun)
   - Use language: {{language}}
   - Include emojis: {{use_emojis}}
   - Incorporate these contextual references where natural:
     {{contextual_references}}
4. Should it be grouped with other notifications?

## Required Output (strict JSON)
{
  "action": "notify_now | delay | silent | discard",
  "priority": "critical | important | low",
  "rewrittenTitle": "Contextually rewritten title matching tone directive",
  "rewrittenBody": "Contextually rewritten body matching tone directive",
  "reasoning": "Brief explanation of your decision",
  "delayUntil": "ISO timestamp or null",
  "groupKey": "grouping identifier or null",
  "confidence": 0.0-1.0,
  "toneApplied": "the tone style you actually used",
  "contextualEmoji": "single emoji that captures the notification vibe",
  "seasonalTag": "season/event tag if applicable, else null",
  "culturalReference": "any cultural reference used, else null"
}"""
    }

    /**
     * Build a complete prompt for the LLM with tone directives.
     */
    fun buildPrompt(
        notification: NotificationEntity,
        context: ContextSnapshot,
        priorityScore: Float,
        userPreferences: String,
        toneDirective: ToneDirective? = null
    ): String {
        val contextJson = gson.toJson(context)
        val toneJson = if (toneDirective != null) buildToneSection(toneDirective) else "No tone directive — use concise, clear style."

        // Build contextual references string
        val references = buildContextualReferences(toneDirective)

        return PROMPT_TEMPLATE
            .replace("{{app_name}}", notification.appName)
            .replace("{{sender}}", notification.sender ?: "Unknown")
            .replace("{{title}}", notification.title)
            .replace("{{body}}", notification.body)
            .replace("{{category}}", notification.category ?: "Unknown")
            .replace("{{context_json}}", contextJson)
            .replace("{{priority_score}}", "%.1f".format(priorityScore))
            .replace("{{user_preferences}}", userPreferences.ifEmpty { "No specific preferences set" })
            .replace("{{user_mode}}", context.userMode.name)
            .replace("{{tone_directive}}", toneJson)
            .replace("{{tone_style}}", toneDirective?.style ?: "clear_and_concise")
            .replace("{{humor_level}}", "%.1f".format(toneDirective?.humorLevel ?: 0f))
            .replace("{{language}}", toneDirective?.language ?: "en")
            .replace("{{use_emojis}}", (toneDirective?.useEmojis ?: false).toString())
            .replace("{{contextual_references}}", references)
    }

    /**
     * Build a minimal prompt for on-device inference (smaller models).
     */
    fun buildMinimalPrompt(
        notification: NotificationEntity,
        context: ContextSnapshot,
        priorityScore: Float
    ): String {
        return """Notification from ${notification.appName}: "${notification.title}"
User mode: ${context.userMode.name}, Priority score: ${priorityScore.toInt()}/100
Decide: notify_now, delay, silent, or discard? Output JSON with action, priority, rewrittenTitle, rewrittenBody, confidence (0.0-1.0)."""
    }

    private fun buildToneSection(directive: ToneDirective): String {
        val sb = StringBuilder()
        sb.appendLine("**Style**: ${directive.style}")
        sb.appendLine("**Humor Level**: ${directive.humorLevel} (0=serious, 1=maximum fun)")
        sb.appendLine("**Warmth**: ${directive.warmth} (0=cold/robotic, 1=warm/personal)")
        sb.appendLine("**Brevity**: ${directive.brevity} (0=verbose ok, 1=ultra brief)")
        sb.appendLine("**Language**: ${directive.language}")
        sb.appendLine("**Use Emojis**: ${directive.useEmojis}")
        sb.appendLine("**Mood Adaptation**: ${directive.moodAdaptation}")

        directive.seasonReference?.let { sb.appendLine("**Season Context**: $it") }
        directive.festivalReference?.let { sb.appendLine("**Festival Context**: $it") }
        directive.weatherReference?.let { sb.appendLine("**Weather Context**: $it") }
        directive.trendingReference?.let { sb.appendLine("**Trending Context**: $it") }
        directive.culturalFlavor?.let { sb.appendLine("**Cultural Flavor**: $it") }

        sb.appendLine("**Tone Reasoning**: ${directive.reasoning}")

        return sb.toString()
    }

    private fun buildContextualReferences(directive: ToneDirective?): String {
        if (directive == null) return "None"

        val refs = mutableListOf<String>()
        directive.seasonReference?.let { refs.add("Season: $it") }
        directive.festivalReference?.let { refs.add("Festival: $it") }
        directive.weatherReference?.let { refs.add("Weather: $it") }
        directive.trendingReference?.let { refs.add("Trending: $it") }
        directive.culturalFlavor?.let { refs.add("Culture: $it") }

        return if (refs.isNotEmpty()) refs.joinToString("\n     ") else "None — use clean, context-free style"
    }
}
