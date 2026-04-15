package com.neuronotify.ai.inference

enum class LLMProvider {
    OPENAI,
    GEMINI,
    GROQ
}

data class ProviderConfig(
    val provider: LLMProvider,
    val apiKey: String,
    val modelName: String? = null // Optional override
)
