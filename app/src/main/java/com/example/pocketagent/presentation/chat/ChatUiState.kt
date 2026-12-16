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
    val messages: List<ChatItem> = emptyList(),
    /** The text being typed. Kept here so it survives switching tabs. */
    val input: String = "",
    /** True while a reply is pending: shows "Thinking..." and blocks another send. */
    val isSending: Boolean = false,
    /** The last failure, shown in the error card until dismissed, retried or cleared. */
    val error: AiError? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
    /** The "Stream replies" toggle (Phase 3): on by default, kept for the session. */
    val isStreamingEnabled: Boolean = true,
) {
    /** Send is enabled only for non-blank input and when no reply is pending. */
    val canSend: Boolean get() = input.isNotBlank() && !isSending

    /** Stop replaces Send while a streamed reply is pending. */
    val canStop: Boolean get() = isSending && isStreamingEnabled

    /** True once the first text of a streamed reply has arrived (hides "Thinking..."). */
    val isStreamingReply: Boolean get() = messages.lastOrNull()?.status == ReplyStatus.STREAMING

    /** What a request sends: every visible message, without the reply statuses. */
    val history: List<ChatMessage> get() = messages.map { it.message }
}
