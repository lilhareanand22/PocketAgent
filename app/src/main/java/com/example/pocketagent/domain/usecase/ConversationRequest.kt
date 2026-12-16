package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatPrompts
import com.example.pocketagent.domain.model.ChatRole

/*
 * The conversation rules shared by the one-shot and the streaming use case (Phase 3, design D6),
 * so both send exactly the same messages.
 */

/** Rejection used when [conversationFor] returns null: no request (and no credit) is spent. */
internal val NO_USER_PROMPT = AiError.InvalidResponse(detail = "The conversation does not end with a user message.")

/**
 * The messages to send for [history]: the fixed system message first, then the history in
 * order. Returns null when the last message is not a non-blank user prompt (a caller bug).
 *
 * The API is stateless, so every call resends everything; that is how the model answers
 * follow-up questions.
 */
internal fun conversationFor(history: List<ChatMessage>): List<ChatMessage>? {
    val last = history.lastOrNull()
    if (last == null || last.role != ChatRole.USER || last.content.isBlank()) return null
    return listOf(ChatMessage(role = ChatRole.SYSTEM, content = ChatPrompts.SYSTEM)) + history
}
