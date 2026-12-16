package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.repository.AIRepository
import javax.inject.Inject

/**
 * Asks the model to answer the latest user message of a conversation in one piece (design D3).
 *
 * The Chat Completions API is stateless: it remembers nothing between calls. So every call
 * sends the fixed system message first, then the whole session history in order, and the
 * model reads it all again to answer a follow-up. See [conversationFor].
 */
class SendChatMessageUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
    ) {
        /**
         * @param history the visible conversation, oldest first, without the system message.
         *   Its last message must be the user's new, non-blank prompt.
         */
        suspend operator fun invoke(history: List<ChatMessage>): AiResult<ChatMessage> {
            // A guard against a caller bug: no request (and no API credit) is spent on it.
            val messages = conversationFor(history) ?: return AiResult.Failure(NO_USER_PROMPT)
            return repository.complete(messages)
        }
    }
