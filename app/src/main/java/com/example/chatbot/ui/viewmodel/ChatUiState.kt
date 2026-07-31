package com.example.chatbot.ui.viewmodel

import com.example.chatbot.domain.ChatMessage

data class ChatUiState(
    val messages: List<ChatMessage> = emptyList(),
    val isLoading: Boolean = false,
    val errorMessage: String? = null
)