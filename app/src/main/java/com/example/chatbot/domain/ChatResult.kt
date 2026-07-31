package com.example.chatbot.domain

sealed class ChatResult {
    data class Success(val message: String) : ChatResult()
    data class Error(val message: String) : ChatResult()
}