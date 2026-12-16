package com.example.pocketagent.domain.repository

import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage

/**
 * The domain's view of an AI provider (design D2). The data layer implements it with OpenAI;
 * use cases and ViewModels only see this interface, so they never touch HTTP or JSON.
 */
interface AIRepository {
    /**
     * Sends the whole conversation, [messages] oldest first (including the system message),
     * and returns the assistant's reply.
     *
     * Never throws, except `CancellationException`, which must propagate so that cancelling
     * the caller's coroutine really stops the request.
     */
    suspend fun complete(messages: List<ChatMessage>): AiResult<ChatMessage>

    /** True when an API key is configured, so a request can be made at all. */
    fun isConfigured(): Boolean
}
