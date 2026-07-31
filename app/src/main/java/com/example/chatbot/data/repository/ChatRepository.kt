package com.example.chatbot.data.repository

import com.example.chatbot.BuildConfig
import com.example.chatbot.data.model.Content
import com.example.chatbot.data.model.GeminiRequest
import com.example.chatbot.data.model.GroqMessage
import com.example.chatbot.data.model.GroqRequest
import com.example.chatbot.data.model.Part
import com.example.chatbot.data.model.Tool
import com.example.chatbot.data.remote.RetrofitClient
import com.example.chatbot.domain.ChatMessage
import com.example.chatbot.domain.ChatResult
import com.example.chatbot.domain.GroundingSource
import retrofit2.HttpException
import java.io.IOException

class ChatRepository {

    private val modelFallbackChain = listOf(
        "gemini-3.5-flash",
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite"
    )

    private val groqModel = "llama-3.3-70b-versatile"

    suspend fun sendMessage(conversationHistory: List<ChatMessage>): ChatResult {
        val contents = conversationHistory.map { message ->
            Content(
                role = if (message.isFromUser) "user" else "model",
                parts = listOf(Part(text = message.text))
            )
        }

        val request = GeminiRequest(
            contents = contents,
            tools = listOf(Tool())
        )

        var lastError: ChatResult.Error? = null

        modelLoop@ for ((index, model) in modelFallbackChain.withIndex()) {
            val isLastModel = index == modelFallbackChain.lastIndex

            try {
                val response = RetrofitClient.apiService.generateContent(
                    model = model,
                    apiKey = BuildConfig.GEMINI_API_KEY,
                    request = request
                )

                val candidate = response.candidates?.firstOrNull()
                val replyText = candidate?.content?.parts?.firstOrNull()?.text

                if (replyText != null) {
                    val searchQueries = candidate.groundingMetadata?.webSearchQueries ?: emptyList()
                    val sources = candidate.groundingMetadata?.groundingChunks
                        ?.mapNotNull { chunk ->
                            val web = chunk.web
                            if (web?.uri != null) {
                                GroundingSource(
                                    title = web.title ?: web.uri,
                                    uri = web.uri
                                )
                            } else null
                        }
                        ?: emptyList()

                    return ChatResult.Success(
                        message = replyText,
                        searchQueries = searchQueries,
                        sources = sources
                    )
                } else {
                    lastError = ChatResult.Error("No response from the model. Please try again.")
                }
            } catch (e: HttpException) {
                when (e.code()) {
                    429 -> {
                        lastError = if (isLastModel) {
                            ChatResult.Error(
                                "All Gemini models have hit today's free-tier quota. Trying a backup model..."
                            )
                        } else {
                            ChatResult.Error("Rate limit reached on $model. Trying next model...")
                        }
                    }
                    401, 403 -> {
                        // Same key for all 3 Gemini models, so retrying the chain won't help.
                        // Stop the Gemini chain and let the Groq fallback below take over.
                        lastError = ChatResult.Error("Gemini API key invalid or unauthorized.")
                        break@modelLoop
                    }
                    else -> lastError = ChatResult.Error("Server error (${e.code()}) on $model. Please try again.")
                }
            } catch (e: IOException) {
                // No network at all - Groq would fail the same way, so stop here.
                return ChatResult.Error("Network error. Check your internet connection.")
            } catch (e: Exception) {
                lastError = ChatResult.Error("Something went wrong on $model: ${e.message}")
            }
        }

        // All Gemini models are unavailable - fall back to Groq.
        val groqResult = tryGroqFallback(conversationHistory)
        return groqResult
            ?: lastError
            ?: ChatResult.Error("All models are currently unavailable. Please try again.")
    }

    private suspend fun tryGroqFallback(conversationHistory: List<ChatMessage>): ChatResult.Success? {
        val messages = conversationHistory.map { message ->
            GroqMessage(
                role = if (message.isFromUser) "user" else "assistant",
                content = message.text
            )
        }

        val request = GroqRequest(
            model = groqModel,
            messages = messages
        )

        return try {
            val response = RetrofitClient.groqApiService.generateContent(
                authHeader = "Bearer ${BuildConfig.GROQ_API_KEY}",
                request = request
            )

            val replyText = response.choices?.firstOrNull()?.message?.content

            if (replyText != null) {
                ChatResult.Success(message = replyText)
            } else {
                null
            }
        } catch (e: Exception) {
            // Groq also failed - the original Gemini error will be returned instead.
            null
        }
    }
}