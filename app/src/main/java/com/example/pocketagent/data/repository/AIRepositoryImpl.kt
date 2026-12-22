package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.data.remote.openai.ChatCompletionChunk
import com.example.pocketagent.data.remote.openai.ChatCompletionRequest
import com.example.pocketagent.data.remote.openai.ChatCompletionResponse
import com.example.pocketagent.data.remote.openai.JsonSchemaFormatDto
import com.example.pocketagent.data.remote.openai.MessageDto
import com.example.pocketagent.data.remote.openai.OpenAiApi
import com.example.pocketagent.data.remote.openai.OpenAiErrorMapper
import com.example.pocketagent.data.remote.openai.OpenAiStreamingClient
import com.example.pocketagent.data.remote.openai.ResponseFormatDto
import com.example.pocketagent.data.remote.openai.StreamOptionsDto
import com.example.pocketagent.data.remote.openai.ToolDto
import com.example.pocketagent.data.remote.openai.UsageDto
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredReply
import com.example.pocketagent.domain.model.TokenUsage
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.repository.AIRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import javax.inject.Inject

/**
 * [AIRepository] backed by OpenAI's Chat Completions API (design D6).
 *
 * Its job is translation in both directions: domain messages to DTOs on the way out, and the
 * reply, or anything thrown, back to an [AiResult] on the way in. Nothing above this class
 * sees HTTP, JSON or an exception.
 *
 * No `withContext(Dispatchers.IO)`: [OpenAiApi] is a Retrofit `suspend` function, which already
 * runs the call on OkHttp's threads and only suspends the caller while it waits. The same holds
 * for streaming: [OpenAiStreamingClient] reads on OkHttp's threads and hands chunks to the flow.
 */
class AIRepositoryImpl
    @Inject
    constructor(
        private val api: OpenAiApi,
        private val appConfig: AppConfig,
        private val errorMapper: OpenAiErrorMapper,
        private val streamingClient: OpenAiStreamingClient,
    ) : AIRepository {
        override fun isConfigured(): Boolean = appConfig.hasOpenAiApiKey

        // Catching Exception is deliberate: every failure must become a typed AiError (design D6).
        // CancellationException is caught first and rethrown, so it is never turned into an error.
        @Suppress("TooGenericExceptionCaught")
        override suspend fun complete(messages: List<ChatMessage>): AiResult<ChatMessage> {
            // Without a key OpenAI would answer 401; stopping here spends no request at all.
            if (!appConfig.hasOpenAiApiKey) return AiResult.Failure(AiError.MissingApiKey)

            return try {
                api.createChatCompletion(request(messages.map { it.toDto() })).toResult()
            } catch (e: CancellationException) {
                // The caller's coroutine was cancelled (for example by Clear): let it stop.
                throw e
            } catch (e: Exception) {
                AiResult.Failure(errorMapper.map(e))
            }
        }

        /**
         * Streamed reply (Phase 3, design D5). Chunks become [ChatStreamEvent.TextDelta]s as they
         * arrive; the end of the stream becomes one [ChatStreamEvent.Finished], and any failure,
         * before or during the stream, one [ChatStreamEvent.Failed]. The flow is cold, and
         * cancelling its collector cancels the HTTP call inside [OpenAiStreamingClient].
         */
        override fun streamCompletion(messages: List<ChatMessage>): Flow<ChatStreamEvent> {
            // Same short-circuit as complete(): no key, no request.
            if (!appConfig.hasOpenAiApiKey) return flowOf(ChatStreamEvent.Failed(AiError.MissingApiKey))

            return flow {
                val progress = StreamProgress()
                streamingClient.stream(request(messages.map { it.toDto() }, stream = true)).collect { chunk ->
                    progress.read(chunk)?.let { emit(ChatStreamEvent.TextDelta(it)) }
                }
                emit(progress.endEvent())
            }.catch { cause ->
                // catch {} only sees upstream failures; cancellation of the collector is not
                // caught (the flow is already cancelled), so Stop and Clear still stop it.
                emit(ChatStreamEvent.Failed(errorMapper.map(cause)))
            }
        }

        /**
         * One agent round (Phase 4, design D3): the conversation so far plus the tool definitions.
         * The reply is either an answer or a request to run tools; the agent loop decides what next.
         *
         * Catches every exception on purpose, as complete() does: each failure becomes a typed AiError.
         */
        @Suppress("TooGenericExceptionCaught")
        override suspend fun completeWithTools(
            messages: List<AgentMessage>,
            tools: List<ToolDefinition>,
        ): AiResult<AgentMessage.Assistant> {
            if (!appConfig.hasOpenAiApiKey) return AiResult.Failure(AiError.MissingApiKey)

            return try {
                val request =
                    request(messages.map { it.toDto() }, tools = tools.map { it.toDto() })
                        .copy(reasoningEffort = TOOL_REASONING_EFFORT)
                api.createChatCompletion(request).toAgentResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AiResult.Failure(errorMapper.map(e))
            }
        }

        /**
         * One structured request (Phase 5, design D5). The reply is returned as it came; what it
         * means (decoded, mismatch, refusal, cut off) is decided by the triage use case.
         *
         * Catches every exception on purpose, as complete() does: each failure becomes a typed AiError.
         */
        @Suppress("TooGenericExceptionCaught")
        override suspend fun completeStructured(
            messages: List<ChatMessage>,
            format: ResponseFormat?,
        ): AiResult<StructuredReply> {
            if (!appConfig.hasOpenAiApiKey) return AiResult.Failure(AiError.MissingApiKey)

            return try {
                val request = request(messages.map { it.toDto() }).copy(responseFormat = format?.toDto())
                api.createChatCompletion(request).toStructuredResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AiResult.Failure(errorMapper.map(e))
            }
        }

        private fun request(
            messages: List<MessageDto>,
            stream: Boolean = false,
            tools: List<ToolDto>? = null,
        ): ChatCompletionRequest =
            ChatCompletionRequest(
                model = appConfig.openAiModel,
                messages = messages,
                maxCompletionTokens = MAX_COMPLETION_TOKENS,
                stream = if (stream) true else null,
                streamOptions = if (stream) StreamOptionsDto(includeUsage = true) else null,
                tools = tools,
            )

        /** The text of `choices[0]` as the assistant's reply, or [AiError.InvalidResponse] if there is none. */
        private fun ChatCompletionResponse.toResult(): AiResult<ChatMessage> {
            val choice = choices.firstOrNull()
            val text = choice?.message?.content
            // HTTP 200 but nothing to show. finish_reason "length" means the token limit was
            // used up, often by a reasoning model's hidden reasoning, before any visible text.
            return if (text.isNullOrBlank()) {
                val reason = choice?.finishReason ?: "no choices"
                AiResult.Failure(AiError.InvalidResponse(detail = "The reply had no text ($reason)."))
            } else {
                AiResult.Success(ChatMessage(role = ChatRole.ASSISTANT, content = text))
            }
        }

        /**
         * `choices[0]` as a [StructuredReply]. Only a reply with nothing in it is rejected: no
         * choices, or neither text nor refusal unless the token limit explains the empty text.
         */
        private fun ChatCompletionResponse.toStructuredResult(): AiResult<StructuredReply> {
            val choice = choices.firstOrNull() ?: return AiResult.Failure(noText("no choices"))
            val reason = choice.finishReason.toFinishReason()
            val content = choice.message.content
            val refusal = choice.message.refusal
            return if (content.isNullOrBlank() && refusal.isNullOrBlank() && reason != FinishReason.LENGTH) {
                AiResult.Failure(noText(choice.finishReason ?: "no finish reason"))
            } else {
                AiResult.Success(StructuredReply(content = content, refusal = refusal, finishReason = reason))
            }
        }

        private fun noText(reason: String) = AiError.InvalidResponse(detail = "The reply had no text ($reason).")

        /** What one stream has delivered so far: whether any text came, the finish reason, usage. */
        private class StreamProgress {
            private var hasText = false
            private var finishReason: String? = null
            private var usage: UsageDto? = null

            /** Records [chunk] and returns its new text, if it has any. */
            fun read(chunk: ChatCompletionChunk): String? {
                chunk.usage?.let { usage = it }
                // The usage chunk has no choices, hence the ?. below.
                val choice = chunk.choices.firstOrNull()
                choice?.finishReason?.let { finishReason = it }
                val text = choice?.delta?.content
                if (text.isNullOrEmpty()) return null
                hasText = true
                return text
            }

            /** The event that ends the stream; a stream with no text is unusable, as in one-shot mode. */
            fun endEvent(): ChatStreamEvent =
                if (hasText) {
                    ChatStreamEvent.Finished(reason = finishReason.toFinishReason(), usage = usage?.toDomain())
                } else {
                    val reason = finishReason ?: "no choices"
                    ChatStreamEvent.Failed(AiError.InvalidResponse(detail = "The reply had no text ($reason)."))
                }
        }

        companion object {
            /**
             * Upper bound for one reply, counting a reasoning model's hidden reasoning tokens as
             * well as the visible answer, so it is set well above a typical chat answer.
             */
            const val MAX_COMPLETION_TOKENS = 4096

            /**
             * Sent with tool requests only. The API answers 400 ("Function tools with
             * reasoning_effort are not supported ... set reasoning_effort to 'none'") otherwise.
             */
            const val TOOL_REASONING_EFFORT = "none"
        }
    }

private fun ChatMessage.toDto(): MessageDto = MessageDto(role = role.wireName(), content = content)

/** The wire `response_format`; `type` is always written (it has no default, design D1). */
private fun ResponseFormat.toDto(): ResponseFormatDto =
    when (this) {
        ResponseFormat.JsonObject -> {
            ResponseFormatDto(type = "json_object")
        }

        is ResponseFormat.JsonSchema -> {
            ResponseFormatDto(type = "json_schema", jsonSchema = JsonSchemaFormatDto(name, strict, schema))
        }
    }

private fun ChatRole.wireName(): String =
    when (this) {
        ChatRole.SYSTEM -> "system"
        ChatRole.USER -> "user"
        ChatRole.ASSISTANT -> "assistant"
    }

private fun String?.toFinishReason(): FinishReason =
    when (this) {
        "stop" -> FinishReason.STOP
        "length" -> FinishReason.LENGTH
        else -> FinishReason.OTHER
    }

private fun UsageDto.toDomain(): TokenUsage =
    TokenUsage(promptTokens = promptTokens, completionTokens = completionTokens, totalTokens = totalTokens)
