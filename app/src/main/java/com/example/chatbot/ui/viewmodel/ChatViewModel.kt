package com.example.chatbot.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.chatbot.data.repository.ChatRepository
import com.example.chatbot.domain.ChatMessage
import com.example.chatbot.domain.ChatResult
import com.example.chatbot.domain.ModelProvider
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

class ChatViewModel(
    private val repository: ChatRepository = ChatRepository()
) : ViewModel() {

    private val _uiState = MutableStateFlow(ChatUiState())
    val uiState: StateFlow<ChatUiState> = _uiState.asStateFlow()

    private var typewriterJob: Job? = null
    private val wordDelayMillis = 30L
    private val tableRevealPauseMillis = 150L

    fun sendMessage(userInput: String) {
        if (userInput.isBlank()) return

        val userMessage = ChatMessage(text = userInput, isFromUser = true)
        val updatedMessages = _uiState.value.messages + userMessage

        _uiState.value = _uiState.value.copy(
            messages = updatedMessages,
            isLoading = true,
            bannerMessage = null
        )

        viewModelScope.launch {
            when (val result = repository.sendMessage(updatedMessages)) {
                is ChatResult.Success -> {
                    val botMessage = ChatMessage(
                        text = result.message,
                        isFromUser = false,
                        searchQueries = result.searchQueries,
                        sources = result.sources
                    )

                    val banner = if (result.wasFallback) {
                        when (result.provider) {
                            ModelProvider.GROQ -> BannerMessage(
                                text = buildString {
                                    append("Gemini's daily quota is used up. Switched to backup model.")
                                    result.geminiResetTime?.let { append(" Gemini resets $it.") }
                                },
                                type = BannerType.INFO
                            )

                            ModelProvider.GEMINI -> BannerMessage(
                                text = "Backup model was unavailable. Used Gemini instead.",
                                type = BannerType.INFO
                            )
                        }
                    } else {
                        null
                    }

                    _uiState.value = _uiState.value.copy(
                        messages = _uiState.value.messages + botMessage,
                        isLoading = false,
                        activeProvider = result.provider,
                        geminiResetTime = if (result.provider == ModelProvider.GROQ) result.geminiResetTime else null,
                        bannerMessage = banner
                    )

                    startTypewriterEffect(botMessage.id, botMessage.text)
                }

                is ChatResult.Error -> {
                    _uiState.value = _uiState.value.copy(
                        isLoading = false,
                        bannerMessage = BannerMessage(result.message, BannerType.ERROR)
                    )
                }
            }
        }
    }

    private sealed class TypewriterSegment {
        data class Word(val text: String) : TypewriterSegment()
        data class Table(val text: String) : TypewriterSegment()
    }

    private fun buildTypewriterSegments(fullText: String): List<TypewriterSegment> {
        val lines = fullText.split("\n")
        val segments = mutableListOf<TypewriterSegment>()
        val separatorRegex = Regex("""^\s*\|?\s*:?-{2,}:?\s*(\|\s*:?-{2,}:?\s*)*\|?\s*$""")

        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val nextLine = lines.getOrNull(i + 1)

            val looksLikeTableStart = line.contains("|") &&
                    nextLine != null &&
                    nextLine.contains("|") &&
                    separatorRegex.matches(nextLine.trim())

            if (looksLikeTableStart) {
                val tableLines = mutableListOf(line, nextLine)
                var j = i + 2
                while (j < lines.size && lines[j].contains("|")) {
                    tableLines.add(lines[j])
                    j++
                }
                segments.add(TypewriterSegment.Table(tableLines.joinToString("\n")))
                i = j
            } else {
                val isLastLine = i == lines.size - 1
                val wordTokens = line.split(" ")
                wordTokens.forEachIndexed { index, word ->
                    val suffix = if (index == wordTokens.lastIndex) {
                        if (isLastLine) "" else "\n"
                    } else " "
                    segments.add(TypewriterSegment.Word(word + suffix))
                }
                i++
            }
        }

        return segments
    }

    private fun startTypewriterEffect(messageId: String, fullText: String) {
        typewriterJob?.cancel()
        typewriterJob = viewModelScope.launch {
            val segments = buildTypewriterSegments(fullText)
            val wordCount = segments.count { it is TypewriterSegment.Word }
            val batchSize = wordsPerBatch(wordCount)

            _uiState.value = _uiState.value.copy(
                typingMessageId = messageId,
                typingDisplayedText = ""
            )

            val builder = StringBuilder()
            var pendingWords = 0

            for (segment in segments) {
                when (segment) {
                    is TypewriterSegment.Table -> {
                        builder.append(segment.text).append("\n")
                        _uiState.value =
                            _uiState.value.copy(typingDisplayedText = builder.toString())
                        delay(tableRevealPauseMillis.milliseconds)
                        pendingWords = 0
                    }

                    is TypewriterSegment.Word -> {
                        builder.append(segment.text)
                        pendingWords++
                        if (pendingWords >= batchSize) {
                            _uiState.value =
                                _uiState.value.copy(typingDisplayedText = builder.toString())
                            delay(wordDelayMillis.milliseconds)
                            pendingWords = 0
                        }
                    }
                }
            }

            if (pendingWords > 0) {
                _uiState.value = _uiState.value.copy(typingDisplayedText = builder.toString())
            }

            _uiState.value = _uiState.value.copy(
                typingMessageId = null,
                typingDisplayedText = ""
            )
        }
    }

    private fun wordsPerBatch(totalWords: Int): Int = when {
        totalWords > 300 -> 4
        totalWords > 150 -> 2
        else -> 1
    }

    fun dismissBanner() {
        _uiState.value = _uiState.value.copy(bannerMessage = null)
    }

    override fun onCleared() {
        super.onCleared()
        typewriterJob?.cancel()
    }
}