package com.example.chatbot.data.model


data class GeminiRequest(
    val contents: List<Content>
)


data class Content(
    val role: String? = null,
    val parts: List<Part>
)

data class Part(
    val text: String
)


data class GeminiResponse(
    val candidates: List<Candidate>? = null
)

data class Candidate(
    val content: Content? = null,
    val finishReason: String? = null
)