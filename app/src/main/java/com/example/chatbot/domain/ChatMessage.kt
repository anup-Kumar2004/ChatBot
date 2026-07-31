package com.example.chatbot.domain

data class ChatMessage(
    val id: String = java.util.UUID.randomUUID().toString(),
    val text: String,
    val isFromUser: Boolean,
    val searchQueries: List<String> = emptyList(),
    val sources: List<GroundingSource> = emptyList()
)

data class GroundingSource(
    val title: String,
    val uri: String
)