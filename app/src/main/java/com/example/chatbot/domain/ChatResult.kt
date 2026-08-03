package com.example.chatbot.domain

sealed class ChatResult {
    data class Success(
        val message: String,
        val searchQueries: List<String> = emptyList(),
        val sources: List<GroundingSource> = emptyList(),
        val provider: ModelProvider = ModelProvider.GEMINI,
        val geminiResetTime: String? = null,
        val wasFallback: Boolean = false
    ) : ChatResult()

    data class Error(val message: String) : ChatResult()
}