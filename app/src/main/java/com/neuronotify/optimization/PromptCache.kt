package com.neuronotify.optimization

import android.util.Log
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Caches compiled prompts to avoid rebuilding the same prompt template
 * for identical context snapshots.
 *
 * The system prompt is always the same. The user prompt varies by notification
 * + context. If context hasn't changed since last call (within 30s cache window),
 * we reuse the context portion and only swap the notification-specific fields.
 *
 * Also implements prompt compression — strips null/default fields from
 * context JSON to produce shorter prompts (faster + cheaper LLM calls).
 */
@Singleton
class PromptCache @Inject constructor() {

    // Cache the context portion of the prompt (changes every ~30s)
    private var cachedContextJson: String? = null
    private var cachedContextHash: Int = 0
    private var contextCacheTime: Long = 0

    companion object {
        private const val TAG = "PromptCache"
        private const val CONTEXT_CACHE_TTL_MS = 30_000L // 30 seconds — matches ContextEngine cache
    }

    /**
     * Get cached context JSON or null if stale.
     */
    fun getCachedContextJson(contextHash: Int): String? {
        if (contextHash == cachedContextHash &&
            System.currentTimeMillis() - contextCacheTime < CONTEXT_CACHE_TTL_MS) {
            return cachedContextJson
        }
        return null
    }

    /**
     * Store context JSON in cache.
     */
    fun putContextJson(contextHash: Int, json: String) {
        cachedContextHash = contextHash
        cachedContextJson = json
        contextCacheTime = System.currentTimeMillis()
    }

    /**
     * Compress context JSON by removing null/empty/default fields.
     * This reduces prompt token count by ~30-40%.
     */
    fun compressContextJson(json: String): String {
        return json
            .replace(Regex(""""\\w+":\\s*null,?"""), "")  // Remove null fields
            .replace(Regex(""""\\w+":\\s*"",?"""), "")     // Remove empty strings
            .replace(Regex(""""\\w+":\\s*0\\.0,?"""), "")  // Remove 0.0 floats
            .replace(Regex(""""\\w+":\\s*false,?"""), "")   // Remove false booleans
            .replace(Regex(",\\s*}"), "}")                  // Clean trailing commas
            .replace(Regex(",\\s*]"), "]")
            .replace(Regex("\\s+"), " ")                    // Collapse whitespace
            .trim()
    }
}
