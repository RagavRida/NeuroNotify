package com.neuronotify.ai.providers

import android.util.Log
import com.google.gson.Gson
import com.neuronotify.ai.inference.LLMResponse
import com.neuronotify.ai.prompts.PromptBuilder
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class GroqClient : LLMClient {
    private val gson = Gson()
    
    companion object {
        private const val TAG = "GroqClient"
        private const val URL = "https://api.groq.com/openai/v1/chat/completions"
        // Using Llama 3 8B as a default fast model
        private const val MODEL = "llama3-8b-8192"
    }

    override suspend fun execute(prompt: String, apiKey: String, httpClient: OkHttpClient): LLMResponse? {
        try {
            val requestBody = buildRequestBody(prompt)
            val request = Request.Builder()
                .url(URL)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(requestBody.toRequestBody("application/json".toMediaType()))
                .build()

            val response = httpClient.newCall(request).execute()
            val responseBody = response.body?.string()

            if (!response.isSuccessful || responseBody == null) {
                Log.e(TAG, "Groq API call failed: ${response.code} $responseBody")
                return null
            }

            return parseResponse(responseBody)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing Groq request", e)
            return null
        }
    }

    private fun buildRequestBody(prompt: String): String {
        val messages = listOf(
            mapOf("role" to "system", "content" to PromptBuilder.SYSTEM_PROMPT),
            mapOf("role" to "user", "content" to prompt)
        )
        
        val body = mapOf(
            "model" to MODEL,
            "messages" to messages,
            "temperature" to 0.3,
            "max_tokens" to 500,
            "response_format" to mapOf("type" to "json_object")
        )
        
        return gson.toJson(body)
    }

    private fun parseResponse(responseBody: String): LLMResponse? {
        try {
            // Groq response format is OpenAI compatible
            val json = gson.fromJson(responseBody, Map::class.java)
            val choices = json["choices"] as? List<*>
            val firstChoice = choices?.firstOrNull() as? Map<*, *>
            val message = firstChoice?.get("message") as? Map<*, *>
            val content = message?.get("content") as? String
            
            if (content != null) {
                // Groq usually returns valid JSON if requested, but let's be safe
                // It might contain markdown code blocks ```json ... ```
                val cleanContent = cleanJsonMarkdown(content)
                return gson.fromJson(cleanContent, LLMResponse::class.java)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse Groq response", e)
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
