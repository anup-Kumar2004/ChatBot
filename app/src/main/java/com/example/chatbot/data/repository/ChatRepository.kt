package com.example.chatbot.data.repository

import com.example.chatbot.BuildConfig
import com.example.chatbot.data.model.Content
import com.example.chatbot.data.model.GeminiRequest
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

        for (model in modelFallbackChain) {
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
                    429 -> return ChatResult.Error("Rate limit reached. Please wait a moment and try again.")
                    401, 403 -> return ChatResult.Error("API key invalid or unauthorized.")
                    else -> lastError = ChatResult.Error("Server error (${e.code()}). Please try again.")
                }
            } catch (e: IOException) {
                return ChatResult.Error("Network error. Check your internet connection.")
            } catch (e: Exception) {
                return ChatResult.Error("Something went wrong: ${e.message}")
            }
        }

        return lastError ?: ChatResult.Error("All models are currently unavailable. Please try again.")
    }
}