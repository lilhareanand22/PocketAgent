package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.repository.AIRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/**
 * Streams the model's answer to the latest user message (Phase 3, design D6). It sends the same
 * messages as [SendChatMessageUseCase] (see [conversationFor]); only the delivery differs.
 */
class StreamChatMessageUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
    ) {
        /**
         * @param history the visible conversation, oldest first, without the system message.
         * @return a cold flow: nothing is requested until it is collected.
         */
        operator fun invoke(history: List<ChatMessage>): Flow<ChatStreamEvent> {
            val messages = conversationFor(history) ?: return flowOf(ChatStreamEvent.Failed(NO_USER_PROMPT))
            return repository.streamCompletion(messages)
        }
    }
