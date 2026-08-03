package com.example.chatbot.data.model

import com.google.gson.annotations.SerializedName

data class GeminiRequest(
    val contents: List<Content>,
    val tools: List<Tool>? = null,
    val systemInstruction: Content? = null,
    val generationConfig: GenerationConfig? = null
)

data class GenerationConfig(
    val maxOutputTokens: Int? = null
)

data class Content(
    val role: String? = null,
    val parts: List<Part>
)

data class Part(
    val text: String
)

data class Tool(
    @SerializedName("google_search")
    val googleSearch: GoogleSearchTool = GoogleSearchTool()
)

class GoogleSearchTool

data class GeminiResponse(
    val candidates: List<Candidate>? = null
)

data class Candidate(
    val content: Content? = null,
    val finishReason: String? = null,
    val groundingMetadata: GroundingMetadata? = null
)

data class GroundingMetadata(
    val webSearchQueries: List<String>? = null,
    val groundingChunks: List<GroundingChunk>? = null
)

data class GroundingChunk(
    val web: WebSource? = null
)

data class WebSource(
    val uri: String? = null,
    val title: String? = null
)