package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatPrompts
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.repository.AIRepository
import javax.inject.Inject

/**
 * Asks the model to answer the latest user message of a conversation (design D3).
 *
 * The Chat Completions API is stateless: it remembers nothing between calls. So every call
 * sends the fixed system message first, then the whole session [history] in order, and the
 * model reads it all again to answer a follow-up.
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
            val last = history.lastOrNull()
            if (last == null || last.role != ChatRole.USER || last.content.isBlank()) {
                // A guard against a caller bug: no request (and no API credit) is spent on it.
                return AiResult.Failure(AiError.InvalidResponse(detail = NO_USER_PROMPT))
            }
            val system = ChatMessage(role = ChatRole.SYSTEM, content = ChatPrompts.SYSTEM)
            return repository.complete(listOf(system) + history)
        }

        private companion object {
            const val NO_USER_PROMPT = "The conversation does not end with a user message."
        }
    }
