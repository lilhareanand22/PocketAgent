package com.example.pocketagent.domain.repository

import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredReply
import com.example.pocketagent.domain.model.ToolDefinition
import kotlinx.coroutines.flow.Flow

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

    /**
     * Streams the assistant's reply to [messages] (same input as [complete]) as it is generated.
     *
     * The flow is cold: the request starts when it is collected and stops when the collector is
     * cancelled. It emits zero or more `TextDelta`s and then exactly one `Finished` or `Failed`.
     * It never throws, except `CancellationException`.
     */
    fun streamCompletion(messages: List<ChatMessage>): Flow<ChatStreamEvent>

    /**
     * One round of the agent (Phase 4): sends [messages] (system message first) with the [tools]
     * the model may call, and returns its reply, which is an answer, tool calls, or both.
     * Never throws, except `CancellationException`.
     */
    suspend fun completeWithTools(
        messages: List<AgentMessage>,
        tools: List<ToolDefinition>,
    ): AiResult<AgentMessage.Assistant>

    /**
     * One structured request (Phase 5): sends [messages] (system message first) asking for
     * [format], or for no particular format when it is null, and returns the reply's text, refusal
     * and finish reason without judging them; decoding is the caller's job.
     * Never throws, except `CancellationException`.
     */
    suspend fun completeStructured(
        messages: List<ChatMessage>,
        format: ResponseFormat?,
    ): AiResult<StructuredReply>

    /** True when an API key is configured, so a request can be made at all. */
    fun isConfigured(): Boolean
}
