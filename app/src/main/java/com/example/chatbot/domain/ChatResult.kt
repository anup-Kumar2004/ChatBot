package com.example.chatbot.domain

sealed class ChatResult {
    data class Success(
        val message: String,
        val searchQueries: List<String> = emptyList(),
        val sources: List<GroundingSource> = emptyList()
    ) : ChatResult()

    data class Error(val message: String) : ChatResult()
}