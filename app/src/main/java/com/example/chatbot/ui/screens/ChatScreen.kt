package com.example.chatbot.ui.screens

import android.content.ClipData
import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.chatbot.domain.ChatMessage
import com.example.chatbot.domain.ModelProvider
import com.example.chatbot.ui.viewmodel.BannerMessage
import com.example.chatbot.ui.viewmodel.BannerType
import com.example.chatbot.ui.viewmodel.ChatViewModel
import dev.jeziellago.compose.markdowntext.MarkdownText
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel = viewModel()) {
    val uiState by viewModel.uiState.collectAsState()
    var inputText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()
    val coroutineScope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val density = LocalDensity.current
    var stickToBottom by remember { mutableStateOf(true) }

    val isDragged by listState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isDragged) {
        if (isDragged) {
            stickToBottom = false
        }
    }

    var isFarFromBottom by remember { mutableStateOf(false) }

    LaunchedEffect(listState) {
        snapshotFlow { listState.layoutInfo }
            .collect { layoutInfo ->
                val lastIndex = layoutInfo.totalItemsCount - 1
                if (lastIndex < 0) {
                    isFarFromBottom = false
                    return@collect
                }
                val lastVisible = layoutInfo.visibleItemsInfo.lastOrNull { it.index == lastIndex }
                val thresholdPx = layoutInfo.viewportSize.height / 3

                isFarFromBottom = if (lastVisible == null) {

                    true
                } else {
                    val distanceBelowViewport =
                        (lastVisible.offset + lastVisible.size) - layoutInfo.viewportEndOffset
                    distanceBelowViewport > thresholdPx
                }
            }
    }

    LaunchedEffect(uiState.messages.size) {
        val lastMessage = uiState.messages.lastOrNull()
        if (lastMessage != null) {
            stickToBottom = true
            if (lastMessage.isFromUser) {
                val peekOffsetPx = with(density) { 50.dp.toPx() }.toInt()
                listState.animateScrollToItem(
                    index = uiState.messages.size - 1,
                    scrollOffset = -peekOffsetPx
                )
            }
        }
    }

    LaunchedEffect(uiState.typingDisplayedText) {
        if (uiState.typingMessageId != null && stickToBottom && !listState.isScrollInProgress) {
            val layoutInfo = listState.layoutInfo
            val lastIndex = layoutInfo.totalItemsCount - 1
            if (lastIndex >= 0) {
                val lastItem = layoutInfo.visibleItemsInfo.lastOrNull { it.index == lastIndex }
                if (lastItem != null) {
                    val overflow = (lastItem.offset + lastItem.size) - layoutInfo.viewportEndOffset
                    if (overflow > 0) {
                        listState.scrollBy(overflow.toFloat())
                    }
                } else {
                    listState.scrollToItem(lastIndex)
                }
            }
        }
    }

    fun jumpToBottom() {
        stickToBottom = true
        coroutineScope.launch {
            val lastIndex = uiState.messages.size - 1
            if (lastIndex < 0) return@launch

            listState.scrollToItem(lastIndex)

            var attempts = 0
            while (attempts < 5) {
                val layoutInfo = listState.layoutInfo
                val lastItem = layoutInfo.visibleItemsInfo.lastOrNull { it.index == lastIndex }
                val overflow = if (lastItem != null) {
                    (lastItem.offset + lastItem.size) - layoutInfo.viewportEndOffset
                } else 0
                if (overflow <= 0) break
                listState.scrollBy(overflow.toFloat())
                attempts++
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Chatbot") },
                actions = {
                    ModelStatusChip(
                        activeProvider = uiState.activeProvider,
                        geminiResetTime = uiState.geminiResetTime
                    )
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            StatusBanner(
                banner = uiState.bannerMessage,
                onDismiss = { viewModel.dismissBanner() }
            )

            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(uiState.messages, key = { it.id }) { message ->
                        val isTyping = message.id == uiState.typingMessageId
                        val displayText by remember {
                            derivedStateOf {
                                if (message.id == uiState.typingMessageId) uiState.typingDisplayedText else message.text
                            }
                        }
                        MessageBubble(
                            message = message,
                            isTyping = isTyping,
                            displayText = displayText,
                            modifier = if (message.isFromUser) Modifier.padding(top = 20.dp) else Modifier
                        )
                    }

                    if (uiState.isLoading) {
                        item {
                            Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterStart) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            }
                        }
                    }
                }

                androidx.compose.animation.AnimatedVisibility(
                    visible = isFarFromBottom,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp),
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    SmallFloatingActionButton(
                        onClick = { jumpToBottom() },
                        shape = CircleShape,
                        containerColor = Color(0xFF9E9E9E),
                        contentColor = Color.Black
                    ) {
                        Icon(
                            Icons.Filled.KeyboardArrowDown,
                            contentDescription = "Jump to latest",
                            tint = Color.Black
                        )
                    }
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("Type a message...") }
                )
                IconButton(
                    onClick = {
                        if (inputText.isNotBlank()) {
                            viewModel.sendMessage(inputText)
                            inputText = ""
                            keyboardController?.hide()
                            focusManager.clearFocus()
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
                }
            }
        }
    }
}

@Composable
fun StatusBanner(banner: BannerMessage?, onDismiss: () -> Unit) {
    AnimatedVisibility(
        visible = banner != null,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut()
    ) {
        if (banner != null) {
            val isError = banner.type == BannerType.ERROR
            val containerColor = if (isError)
                MaterialTheme.colorScheme.errorContainer
            else
                MaterialTheme.colorScheme.secondaryContainer
            val contentColor = if (isError)
                MaterialTheme.colorScheme.onErrorContainer
            else
                MaterialTheme.colorScheme.onSecondaryContainer

            Surface(color = containerColor, shadowElevation = 2.dp) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = if (isError) Icons.Filled.Warning else Icons.Filled.Info,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = banner.text,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                        color = contentColor,
                        style = MaterialTheme.typography.bodySmall
                    )
                    IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Dismiss",
                            tint = contentColor,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }
    }

    LaunchedEffect(banner) {
        if (banner != null) {
            delay(12000.milliseconds)
            onDismiss()
        }
    }
}

@Composable
fun ModelStatusChip(activeProvider: ModelProvider, geminiResetTime: String?) {
    val label = when (activeProvider) {
        ModelProvider.GEMINI -> "Gemini"
        ModelProvider.GROQ -> if (geminiResetTime != null) "Groq · Gemini resets $geminiResetTime" else "Groq (backup)"
    }
    val dotColor = if (activeProvider == ModelProvider.GEMINI) Color(0xFF4CAF50) else Color(0xFFFFA726)

    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.padding(end = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = label,
                modifier = Modifier.padding(start = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private data class ContentBlock(
    val isCode: Boolean,
    val language: String?,
    val text: String
)

private fun parseContentBlocks(markdown: String): List<ContentBlock> {
    val fenceRegex = Regex("```([a-zA-Z0-9+#._-]*)\\n?([\\s\\S]*?)```")
    val blocks = mutableListOf<ContentBlock>()
    var lastEnd = 0

    for (match in fenceRegex.findAll(markdown)) {
        if (match.range.first > lastEnd) {
            val before = markdown.substring(lastEnd, match.range.first)
            if (before.isNotBlank()) blocks.add(ContentBlock(isCode = false, language = null, text = before))
        }
        val language = match.groupValues[1].trim().ifBlank { null }
        val code = match.groupValues[2].trimEnd('\n')
        blocks.add(ContentBlock(isCode = true, language = language, text = code))
        lastEnd = match.range.last + 1
    }

    if (lastEnd < markdown.length) {
        val after = markdown.substring(lastEnd)
        if (after.isNotBlank()) blocks.add(ContentBlock(isCode = false, language = null, text = after))
    }

    if (blocks.isEmpty()) {
        blocks.add(ContentBlock(isCode = false, language = null, text = markdown))
    }

    return blocks
}

@Composable
private fun CodeBlockCard(language: String?, code: String) {
    val context = LocalContext.current

    Card(
        shape = RoundedCornerShape(8.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E1E1E)),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = language?.uppercase() ?: "CODE",
                    color = Color(0xFFAAAAAA),
                    fontSize = 12.sp,
                    style = MaterialTheme.typography.labelSmall
                )
                IconButton(
                    onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText("code", code))
                    },
                    modifier = Modifier.size(28.dp)
                ) {
                    Icon(
                        Icons.Filled.ContentCopy,
                        contentDescription = "Copy code",
                        tint = Color(0xFFAAAAAA),
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Text(
                    text = code,
                    color = Color(0xFFE0E0E0),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 13.sp,
                    lineHeight = 18.sp
                )
            }
        }
    }
}

@Composable
fun MessageBubble(
    message: ChatMessage,
    isTyping: Boolean,
    displayText: String,
    modifier: Modifier = Modifier
) {
    if (message.isFromUser) {
        Box(modifier = modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Card(
                shape = RoundedCornerShape(12.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text(
                    text = message.text,
                    color = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }
    } else {
        Column(modifier = modifier.fillMaxWidth()) {
            if (isTyping) {
                Text(
                    text = displayText,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontSize = 16.sp,
                    lineHeight = 24.sp,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val blocks = remember(displayText) { parseContentBlocks(displayText) }
                Column(modifier = Modifier.fillMaxWidth()) {
                    blocks.forEach { block ->
                        if (block.isCode) {
                            CodeBlockCard(language = block.language, code = block.text)
                        } else {
                            MarkdownText(
                                markdown = block.text,
                                style = TextStyle(
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp
                                ),

                                syntaxHighlightColor = Color(0xFF2A2A2A),
                                syntaxHighlightTextColor = Color(0xFFE0E0E0),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            if (!isTyping) {
                if (message.searchQueries.isNotEmpty()) {
                    Row(
                        modifier = Modifier.padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = "Searched the web",
                            modifier = Modifier.size(14.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "Searched: " + message.searchQueries.joinToString(", "),
                            fontSize = 12.sp,
                            fontStyle = FontStyle.Italic,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(start = 4.dp)
                        )
                    }
                }

                if (message.sources.isNotEmpty()) {
                    Column(modifier = Modifier.padding(top = 2.dp, start = 18.dp)) {
                        message.sources.take(3).forEach { source ->
                            Text(
                                text = "• ${source.title}",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(vertical = 1.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}