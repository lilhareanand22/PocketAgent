package com.example.pocketagent.presentation.chat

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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.R
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val CHAT_INPUT_TAG = "chat_input"
const val CHAT_MESSAGES_TAG = "chat_messages"
const val CHAT_THINKING_TAG = "chat_thinking"
const val CHAT_ERROR_TAG = "chat_error"
const val CHAT_MISSING_KEY_TAG = "chat_missing_key"

/** Outer padding of the banner and error cards. */
private val CardPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    // collectAsStateWithLifecycle stops collecting while the app is in the background.
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ChatScreen(
        uiState = uiState,
        onInputChange = viewModel::onInputChange,
        onSend = viewModel::sendMessage,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onClear = viewModel::clearConversation,
        modifier = modifier,
    )
}

/** Stateless UI: draws [uiState] and reports user actions upward (design D8). */
@Composable
fun ChatScreen(
    uiState: ChatUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        ChatTopBar(canClear = uiState.messages.isNotEmpty(), onClear = onClear)
        if (!uiState.isConfigured) MissingKeyBanner()
        MessageList(
            messages = uiState.messages,
            isSending = uiState.isSending,
            modifier = Modifier.weight(1f),
        )
        uiState.error?.let { ErrorCard(error = it, onRetry = onRetry, onDismiss = onDismissError) }
        InputRow(
            input = uiState.input,
            canSend = uiState.canSend,
            onInputChange = onInputChange,
            onSend = onSend,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ChatTopBar(
    canClear: Boolean,
    onClear: () -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(R.string.chat_title)) },
        actions = {
            IconButton(onClick = onClear, enabled = canClear) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.chat_clear))
            }
        },
    )
}

@Composable
private fun MissingKeyBanner() {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.fillMaxWidth().padding(CardPadding).testTag(CHAT_MISSING_KEY_TAG),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.chat_missing_key_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.chat_missing_key_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun MessageList(
    messages: List<ChatMessage>,
    isSending: Boolean,
    modifier: Modifier = Modifier,
) {
    val listState = rememberLazyListState()
    val itemCount = messages.size + if (isSending) 1 else 0
    // Keep the newest item (a reply or the "Thinking..." row) in view whenever one is added.
    LaunchedEffect(itemCount) {
        if (itemCount > 0) listState.animateScrollToItem(itemCount - 1)
    }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().testTag(CHAT_MESSAGES_TAG),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(messages) { message -> MessageBubble(message) }
        if (isSending) item { ThinkingRow() }
    }
}

@Composable
private fun MessageBubble(message: ChatMessage) {
    val isUser = message.role == ChatRole.USER
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            color = if (isUser) colors.primaryContainer else colors.surfaceVariant,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(text = message.content, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun ThinkingRow() {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag(CHAT_THINKING_TAG),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(stringResource(R.string.chat_thinking), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorCard(
    error: AiError,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val message =
        if (error is AiError.Server) {
            stringResource(error.messageRes(), error.code)
        } else {
            stringResource(error.messageRes())
        }
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth().padding(CardPadding).testTag(CHAT_ERROR_TAG),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            // The provider's own short message, for example "The model ... does not exist".
            val detail = (error as? AiError.InvalidResponse)?.detail
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.chat_dismiss)) }
                if (error.canRetry) TextButton(onClick = onRetry) { Text(stringResource(R.string.chat_retry)) }
            }
        }
    }
}

@Composable
private fun InputRow(
    input: String,
    canSend: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Lifts the row above the keyboard. The NavHost consumed the bottom bar's insets, so
        // only the part of the keyboard that covers more than the bar is added (design D8).
        modifier = Modifier.fillMaxWidth().imePadding().padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            label = { Text(stringResource(R.string.chat_input_label)) },
            maxLines = 4,
            modifier = Modifier.weight(1f).testTag(CHAT_INPUT_TAG),
        )
        IconButton(onClick = onSend, enabled = canSend) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun ChatScreenPreview() {
    PocketAgentTheme {
        ChatScreen(
            uiState =
                ChatUiState(
                    messages =
                        listOf(
                            ChatMessage(ChatRole.USER, "What is an LLM?"),
                            ChatMessage(ChatRole.ASSISTANT, "A large language model: it predicts text."),
                        ),
                    isSending = true,
                    error = AiError.Timeout,
                ),
            onInputChange = {},
            onSend = {},
            onRetry = {},
            onDismissError = {},
            onClear = {},
        )
    }
}
