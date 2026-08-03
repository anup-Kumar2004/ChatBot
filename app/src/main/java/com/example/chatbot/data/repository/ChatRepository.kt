package com.example.chatbot.data.repository

import com.example.chatbot.BuildConfig
import com.example.chatbot.data.model.Content
import com.example.chatbot.data.model.GenerationConfig
import com.example.chatbot.data.model.GeminiRequest
import com.example.chatbot.data.model.GroqMessage
import com.example.chatbot.data.model.GroqRequest
import com.example.chatbot.data.model.Part
import com.example.chatbot.data.model.Tool
import com.example.chatbot.data.remote.RetrofitClient
import com.example.chatbot.domain.ChatMessage
import com.example.chatbot.domain.ChatResult
import com.example.chatbot.domain.GroundingSource
import com.example.chatbot.domain.ModelProvider
import retrofit2.HttpException
import java.io.IOException
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

class ChatRepository {

    private val modelFallbackChain = listOf(
        "gemini-3.5-flash-lite",
        "gemini-3.1-flash-lite",
        "gemini-3.5-flash"
    )

    private val groqModel = "openai/gpt-oss-120b"

    suspend fun sendMessage(conversationHistory: List<ChatMessage>): ChatResult {
        val contents = conversationHistory.map { message ->
            Content(
                role = if (message.isFromUser) "user" else "model",
                parts = listOf(Part(text = message.text))
            )
        }

        val latestUserMessage = conversationHistory.lastOrNull { it.isFromUser }?.text ?: ""
        val needsGrounding = requiresRealTimeInfo(latestUserMessage)
        val needsDetailed = requiresDetailedAnswer(latestUserMessage)
        val dynamicMaxTokens = estimateMaxOutputTokens(latestUserMessage)

        val geminiRequest = GeminiRequest(
            contents = contents,
            tools = if (needsGrounding) listOf(Tool()) else null,
            systemInstruction = buildSystemInstruction(needsDetailed),
            generationConfig = GenerationConfig(maxOutputTokens = dynamicMaxTokens)
        )

        return if (needsGrounding) {
            val geminiResult = tryGeminiModels(geminiRequest)
            if (geminiResult is ChatResult.Success) {
                geminiResult
            } else {
                val groqResult = tryGroqFallback(conversationHistory, dynamicMaxTokens, needsDetailed)
                groqResult?.copy(wasFallback = true) ?: geminiResult
            }
        } else {
            val groqResult = tryGroqFallback(conversationHistory, dynamicMaxTokens, needsDetailed)
            if (groqResult != null) {
                groqResult
            } else {
                val geminiResult = tryGeminiModels(geminiRequest)
                if (geminiResult is ChatResult.Success) {
                    geminiResult.copy(wasFallback = true)
                } else {
                    geminiResult
                }
            }
        }
    }

    private fun requiresRealTimeInfo(message: String): Boolean {
        val keywords = listOf(
            "today", "now", "current", "currently", "latest", "recent",
            "price", "stock", "weather", "news", "score", "live",
            "this week", "this month", "this year",
            "who won", "won the", "winner", "champion", "result",
            "what happened", "happening", "release", "released", "update"
        )
        val lowerMessage = message.lowercase()
        val hasKeyword = keywords.any { lowerMessage.contains(it) }
        val mentionsRecentYear = Regex("\\b20(2[5-9]|[3-9]\\d)\\b").containsMatchIn(message)
        return hasKeyword || mentionsRecentYear
    }

    private fun requiresDetailedAnswer(message: String): Boolean {
        val keywords = listOf(
            "explain", "understand", "how does", "how do", "why does", "why do",
            "guide", "tutorial", "step by step", "step-by-step", "walk me through",
            "difference between", "compare", "pros and cons", "in detail",
            "elaborate", "break down", "breakdown", "deep dive", "everything about"
        )
        val lowerMessage = message.lowercase()
        return keywords.any { lowerMessage.contains(it) }
    }

    private fun estimateMaxOutputTokens(message: String): Int {
        val wordCount = message.trim().split(Regex("\\s+")).size
        return when {
            requiresDetailedAnswer(message) -> 3000
            wordCount > 20 -> 1200
            else -> 600
        }
    }

    private fun buildSystemInstruction(needsDetailedAnswer: Boolean): Content {
        val lengthRule = if (needsDetailedAnswer) {
            "Give a complete, well-structured explanation. Use as much space as you need to be thorough, but don't pad with filler."
        } else {
            "Keep answers brief - 2 to 4 sentences - unless the user explicitly asks for more detail, a step-by-step explanation, or code."
        }

        val formattingRules = """
            Formatting rules:
            - Default to plain prose, with occasional bullet points for lists.
            - Only use a markdown table when comparing 3+ distinct items across multiple attributes, or presenting genuinely tabular data (schedules, specs, pricing tiers). Never use a table to describe a single person, character, or concept.
            - Use headings only for longer, multi-section explanations - not for short answers.
            - When showing code, always wrap it in a fenced code block with the language name right after the opening triple-backtick (for example ```cpp or ```kotlin), so it can be displayed and copied correctly.
        """.trimIndent()

        return Content(
            parts = listOf(Part(text = "You are a helpful assistant. $lengthRule\n\n$formattingRules"))
        )
    }

    private suspend fun tryGeminiModels(request: GeminiRequest): ChatResult {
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
                                GroundingSource(title = web.title ?: web.uri, uri = web.uri)
                            } else null
                        }
                        ?: emptyList()

                    return ChatResult.Success(
                        message = replyText,
                        searchQueries = searchQueries,
                        sources = sources,
                        provider = ModelProvider.GEMINI
                    )
                } else {
                    lastError = ChatResult.Error("No response from the model. Please try again.")
                }
            } catch (e: HttpException) {
                when (e.code()) {
                    401, 403 -> return ChatResult.Error("Gemini API key invalid or unauthorized.")
                    else -> lastError = ChatResult.Error("Server error (${e.code()}) on $model. Please try again.")
                }
            } catch (_: IOException) {
                return ChatResult.Error("Network error. Check your internet connection.")
            } catch (e: Exception) {
                lastError = ChatResult.Error("Something went wrong on $model: ${e.message}")
            }
        }

        return lastError ?: ChatResult.Error("All Gemini models are currently unavailable. Please try again.")
    }

    private suspend fun tryGroqFallback(
        conversationHistory: List<ChatMessage>,
        maxTokens: Int,
        needsDetailed: Boolean
    ): ChatResult.Success? {
        val systemPrompt = buildSystemInstruction(needsDetailed).parts.first().text

        val messages = listOf(GroqMessage(role = "system", content = systemPrompt)) +
                conversationHistory.map { message ->
                    GroqMessage(
                        role = if (message.isFromUser) "user" else "assistant",
                        content = message.text
                    )
                }

        val request = GroqRequest(
            model = groqModel,
            messages = messages,
            maxTokens = maxTokens
        )

        return try {
            val response = RetrofitClient.groqApiService.generateContent(
                authHeader = "Bearer ${BuildConfig.GROQ_API_KEY}",
                request = request
            )

            val replyText = response.choices?.firstOrNull()?.message?.content

            if (replyText != null) {
                ChatResult.Success(
                    message = replyText,
                    provider = ModelProvider.GROQ,
                    geminiResetTime = nextGeminiResetLocalTime()
                )
            } else {
                null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun nextGeminiResetLocalTime(): String {
        val pacificZone = ZoneId.of("America/Los_Angeles")
        val nowPacific = ZonedDateTime.now(pacificZone)
        val nextMidnightPacific = nowPacific.toLocalDate().plusDays(1).atStartOfDay(pacificZone)
        val localTime = nextMidnightPacific.withZoneSameInstant(ZoneId.systemDefault())
        val formatter = DateTimeFormatter.ofPattern("h:mm a")
        return localTime.format(formatter)
    }
}