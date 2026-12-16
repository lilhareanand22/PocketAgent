package com.example.pocketagent.presentation.chat

import com.example.pocketagent.domain.model.ChatMessage

/**
 * One message in the Chat list, plus how its reply ended (Phase 3, design D7). The status is a
 * screen concern only; requests send [message] alone.
 */
data class ChatItem(
    val message: ChatMessage,
    val status: ReplyStatus = ReplyStatus.COMPLETE,
)

/** How an assistant reply ended. User messages are always [COMPLETE]. */
enum class ReplyStatus {
    /** The whole reply arrived. */
    COMPLETE,

    /** Text is still arriving. */
    STREAMING,

    /** The user tapped Stop; the text is what arrived before that. */
    STOPPED,

    /** The reply hit the length limit, so it is cut off. */
    INCOMPLETE,

    /** The stream failed midway; Retry replaces this text with a new reply. */
    INTERRUPTED,
}
