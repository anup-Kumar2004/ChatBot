package com.example.chatbot.data.model

import com.google.gson.annotations.SerializedName

data class GroqRequest(
    val model: String,
    val messages: List<GroqMessage>,
    @SerializedName("max_tokens")
    val maxTokens: Int? = null
)

data class GroqMessage(
    val role: String,
    val content: String
)

data class GroqResponse(
    val choices: List<GroqChoice>? = null
)

data class GroqChoice(
    val message: GroqMessage? = null,
    @SerializedName("finish_reason")
    val finishReason: String? = null
)