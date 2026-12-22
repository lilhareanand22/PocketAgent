package com.example.pocketagent.data.remote.openai

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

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
    /**
     * The functions the model may ask to call (Phase 4). Left out (null) by Chat, so its request
     * bodies are unchanged.
     */
    val tools: List<ToolDto>? = null,
    /**
     * How much hidden reasoning a reasoning model does. Only agent requests set it, to `none`:
     * reasoning models reject function tools on Chat Completions unless reasoning is off
     * (Phase 4, design D1). Chat leaves it out, so the model's default applies there.
     */
    @SerialName("reasoning_effort")
    val reasoningEffort: String? = null,
    /**
     * The shape the reply must have (Phase 5): `json_object` or a strict `json_schema`. Left out
     * (null) by Chat, Agent and Prompt-only triage, so their request bodies are unchanged.
     */
    @SerialName("response_format")
    val responseFormat: ResponseFormatDto? = null,
)

/*
 * Structured output, Phase 5 design D1. As with ToolDto, `type` has no default value: the shared
 * Json does not set encodeDefaults, so a default "json_object" would be left out of the body.
 */

/** `response_format`: [type] is `json_object` or `json_schema`; [jsonSchema] only for the latter. */
@Serializable
data class ResponseFormatDto(
    val type: String,
    @SerialName("json_schema")
    val jsonSchema: JsonSchemaFormatDto? = null,
)

/** The schema the reply must follow. With [strict] true the API guarantees it does. */
@Serializable
data class JsonSchemaFormatDto(
    val name: String,
    val strict: Boolean,
    val schema: JsonObject,
)

/** `include_usage = true` adds a last chunk with token usage and no choices. */
@Serializable
data class StreamOptionsDto(
    @SerialName("include_usage")
    val includeUsage: Boolean,
)

/** One message. [role] is `system`, `user`, `assistant` or (Phase 4) `tool`. */
@Serializable
data class MessageDto(
    val role: String,
    /** Nullable because an assistant message that calls tools usually has no text. */
    val content: String? = null,
    /** The tools an assistant message asks to run (Phase 4). */
    @SerialName("tool_calls")
    val toolCalls: List<ToolCallDto>? = null,
    /** On a `tool` message: the id of the call this message answers. */
    @SerialName("tool_call_id")
    val toolCallId: String? = null,
    /**
     * Set instead of [content] when the model declines a structured request (Phase 5). Only
     * replies carry it; requests leave it out.
     */
    val refusal: String? = null,
)

/*
 * Tool (function) calling, Phase 4 design D1.
 *
 * Every `type` below is a required parameter with no default value on purpose: the shared Json
 * does not set encodeDefaults, so `val type: String = "function"` would be left out of the body,
 * and OpenAI rejects a tool without its type.
 */

/** One entry of the request's `tools` list. [type] is always `function`. */
@Serializable
data class ToolDto(
    val type: String,
    val function: FunctionDefinitionDto,
)

/** A function the model may call: its name, when to use it, and a JSON Schema of its arguments. */
@Serializable
data class FunctionDefinitionDto(
    val name: String,
    val description: String,
    val parameters: JsonObject,
    /** `true` makes the model's arguments follow [parameters] exactly (structured outputs). */
    val strict: Boolean? = null,
)

/** One tool call in an assistant message. [type] is always `function`. */
@Serializable
data class ToolCallDto(
    val id: String,
    val type: String,
    val function: FunctionCallDto,
)

/** Which function to run, with its arguments as JSON *text* (it may be invalid JSON). */
@Serializable
data class FunctionCallDto(
    val name: String,
    val arguments: String,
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
