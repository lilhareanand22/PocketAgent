package com.example.pocketagent.presentation.chat

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage

/**
 * Everything the Chat screen draws (design D7). One immutable value: the screen redraws from
 * it, and the ViewModel replaces it with `copy(...)`, so the UI can never show a mix of old
 * and new state.
 */
data class ChatUiState(
    /** The visible conversation, oldest first. The system message is never stored here. */
    val messages: List<ChatMessage> = emptyList(),
    /** The text being typed. Kept here so it survives switching tabs. */
    val input: String = "",
    /** True while a reply is pending: shows "Thinking..." and blocks another send. */
    val isSending: Boolean = false,
    /** The last failure, shown in the error card until dismissed, retried or cleared. */
    val error: AiError? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
) {
    /** Send is enabled only for non-blank input and when no reply is pending. */
    val canSend: Boolean get() = input.isNotBlank() && !isSending
}
