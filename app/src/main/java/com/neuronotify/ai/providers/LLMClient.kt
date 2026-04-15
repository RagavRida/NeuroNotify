package com.neuronotify.ai.providers

import com.neuronotify.ai.inference.LLMResponse
import okhttp3.OkHttpClient

interface LLMClient {
    /**
     * Executes the LLM request and returns the parsed response.
     * @return LLMResponse or null if failed/invalid
     */
    suspend fun execute(
        prompt: String,
        apiKey: String,
        httpClient: OkHttpClient
    ): LLMResponse?
}
