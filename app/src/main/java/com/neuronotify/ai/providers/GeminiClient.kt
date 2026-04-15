package com.neuronotify.ai.providers

import android.util.Log
import com.google.gson.Gson
import com.neuronotify.ai.inference.LLMResponse
import com.neuronotify.ai.prompts.PromptBuilder
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GeminiClient : LLMClient {
    private val gson = Gson()
    
    companion object {
        private const val TAG = "GeminiClient"
        private const val MODEL = "gemini-1.5-flash"
        // Using "generateContent" since we don't need history, just single shot
        private const val URL_TEMPLATE = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent?key=%s"
    }

    override suspend fun execute(prompt: String, apiKey: String, httpClient: OkHttpClient): LLMResponse? {
        try {
            val url = URL_TEMPLATE.format(apiKey)
            // Combine system prompt and user prompt because Gemini REST API structure for system instructions is different
            // Simplest way is to prepend system prompt to user part for "generateContent"
            val fullPrompt = "${PromptBuilder.SYSTEM_PROMPT}\n\nUser Input:\n$prompt\n\nReturn ONLY the JSON."
            
            val requestBody = buildRequestBody(fullPrompt)
            val request = Request.Builder()
                .url(url)
                .header("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string()

            if (!response.isSuccessful || responseBody == null) {
                Log.e(TAG, "Gemini API call failed. Code: ${response.code}, Message: ${response.message}")
                Log.e(TAG, "Error Body: $responseBody")
                return null
            }
            
            // Log success for debugging
            Log.d(TAG, "Gemini API call successful. Code: ${response.code}")
            
            return parseResponse(responseBody)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing Gemini request", e)
            return null
        }
    }

    private fun buildRequestBody(fullPrompt: String): String {
        // Gemini JSON structure: { "contents": [{ "parts": [{ "text": "..." }] }] }
        val parts = listOf(mapOf("text" to fullPrompt))
        val contents = listOf(mapOf("parts" to parts))
        
        // We can request JSON response format in newer models, but prompt engineering usually works too
        // Adding generationConfig for standard JSON mimetype if supported by the model
        val generationConfig = mapOf(
            "response_mime_type" to "application/json"
        )
        
        val body = mapOf(
            "contents" to contents,
            "generationConfig" to generationConfig
        )
        
        return gson.toJson(body)
    }

    private fun parseResponse(responseBody: String): LLMResponse? {
        try {
            val json = gson.fromJson(responseBody, Map::class.java)
            val candidates = json["candidates"] as? List<*>
            val firstCandidate = candidates?.firstOrNull() as? Map<*, *>
            val content = firstCandidate?.get("content") as? Map<*, *>
            val parts = content?.get("parts") as? List<*>
            val firstPart = parts?.firstOrNull() as? Map<*, *>
            val text = firstPart?.get("text") as? String
            
            if (text != null) {
                val cleanContent = cleanJsonMarkdown(text)
                return gson.fromJson(cleanContent, LLMResponse::class.java)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse Gemini response", e)
        }
        return null
    }

    private fun cleanJsonMarkdown(content: String): String {
        var clean = content.trim()
        if (clean.startsWith("```json")) {
            clean = clean.substring(7)
        } else if (clean.startsWith("```")) {
            clean = clean.substring(3)
        }
        if (clean.endsWith("```")) {
            clean = clean.substring(0, clean.length - 3)
        }
        return clean.trim()
    }
}
