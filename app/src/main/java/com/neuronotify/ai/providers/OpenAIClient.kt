package com.neuronotify.ai.providers

import android.util.Log
import com.google.gson.Gson
import com.neuronotify.ai.inference.LLMResponse
import com.neuronotify.ai.prompts.PromptBuilder
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

class OpenAIClient : LLMClient {
    private val gson = Gson()
    
    companion object {
        private const val TAG = "OpenAIClient"
        private const val URL = "https://api.openai.com/v1/chat/completions"
        private const val MODEL = "gpt-4o-mini"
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
                Log.e(TAG, "API call failed: ${response.code}")
                return null
            }

            return parseResponse(responseBody)
        } catch (e: Exception) {
            Log.e(TAG, "Error executing OpenAI request", e)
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
            val json = gson.fromJson(responseBody, Map::class.java)
            val choices = json["choices"] as? List<*>
            val firstChoice = choices?.firstOrNull() as? Map<*, *>
            val message = firstChoice?.get("message") as? Map<*, *>
            val content = message?.get("content") as? String
            
            if (content != null) {
                return gson.fromJson(content, LLMResponse::class.java)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to parse OpenAI response", e)
        }
        return null
    }
}
