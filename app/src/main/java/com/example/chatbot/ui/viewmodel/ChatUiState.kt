package com.example.chatbot.ui.viewmodel

import com.example.chatbot.domain.ChatMessage
import com.example.chatbot.domain.ModelProvider

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isLoading: Boolean = false,
    val bannerMessage: BannerMessage? = null,
    val activeProvider: ModelProvider = ModelProvider.GEMINI,
    val geminiResetTime: String? = null,

    val typingMessageId: String? = null,
    val typingDisplayedText: String = ""
)

data class BannerMessage(
    val text: String,
    val type: BannerType
)

enum class BannerType {
    ERROR,
    INFO
}