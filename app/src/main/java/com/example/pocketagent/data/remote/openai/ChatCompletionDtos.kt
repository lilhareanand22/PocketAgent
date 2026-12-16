package com.example.pocketagent.data.remote.openai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Wire format of OpenAI's Chat Completions API (design D1). Only the fields the app uses are
 * modelled; the shared Json has ignoreUnknownKeys = true, so new fields OpenAI adds are skipped.
 * @SerialName maps the API's snake_case names to Kotlin's camelCase properties.
 */

/**
 * Body of `POST chat/completions`.
 *
 * There is deliberately no `temperature`: reasoning models such as `gpt-5-mini` reject any value
 * other than the default. They also use [maxCompletionTokens] instead of the older `max_tokens`,
 * because the limit covers the hidden reasoning tokens as well as the visible reply.
 */
@Serializable
data class ChatCompletionRequest(
    val model: String,
    /** The whole conversation, oldest first: the API is stateless and remembers nothing. */
    val messages: List<MessageDto>,
    @SerialName("max_completion_tokens")
    val maxCompletionTokens: Int? = null,
    /**
     * `true` asks for a server-sent event stream of [ChatCompletionChunk]s (Phase 3). Left out
     * (null) for one-shot requests: the shared Json has explicitNulls = false.
     */
    val stream: Boolean? = null,
    @SerialName("stream_options")
    val streamOptions: StreamOptionsDto? = null,
)

/** `include_usage = true` adds a last chunk with token usage and no choices. */
@Serializable
data class StreamOptionsDto(
    @SerialName("include_usage")
    val includeUsage: Boolean,
)

/** One message. [role] is `system`, `user` or `assistant`. */
@Serializable
data class MessageDto(
    val role: String,
    /** Nullable because an assistant message can, in later phases, carry tool calls and no text. */
    val content: String? = null,
)

/** A successful reply. */
@Serializable
data class ChatCompletionResponse(
    val id: String,
    val choices: List<ChoiceDto> = emptyList(),
    val usage: UsageDto? = null,
)

/** One candidate reply. The app asks for one, so it reads `choices[0]`. */
@Serializable
data class ChoiceDto(
    val index: Int,
    val message: MessageDto,
    /** Why generation stopped: `stop` (finished), `length` (hit the token limit), ... */
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

/** Token counts the request was billed for. */
@Serializable
data class UsageDto(
    @SerialName("prompt_tokens")
    val promptTokens: Int,
    @SerialName("completion_tokens")
    val completionTokens: Int,
    @SerialName("total_tokens")
    val totalTokens: Int,
)

/** Body OpenAI returns with a non-2xx status: `{"error": {"message", "type", "code"}}`. */
@Serializable
data class OpenAiErrorResponse(
    val error: OpenAiErrorDto,
)

@Serializable
data class OpenAiErrorDto(
    val message: String? = null,
    val type: String? = null,
    /** For example `insufficient_quota`, `invalid_api_key` or `model_not_found`. */
    val code: String? = null,
)

/**
 * One event of a streamed reply: the `data:` JSON of a server-sent event. The first chunk
 * usually carries only the role, text chunks carry `delta.content`, the last text chunk has a
 * `finish_reason`, and with `include_usage` a final chunk has no choices and the [usage].
 */
@Serializable
data class ChatCompletionChunk(
    val id: String? = null,
    val choices: List<ChunkChoiceDto> = emptyList(),
    val usage: UsageDto? = null,
)

@Serializable
data class ChunkChoiceDto(
    val index: Int = 0,
    val delta: DeltaDto = DeltaDto(),
    @SerialName("finish_reason")
    val finishReason: String? = null,
)

/** What this chunk adds to the message: the role once, then pieces of text. */
@Serializable
data class DeltaDto(
    val role: String? = null,
    val content: String? = null,
)
