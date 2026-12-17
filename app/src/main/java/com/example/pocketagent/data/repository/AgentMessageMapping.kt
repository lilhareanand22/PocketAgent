package com.example.pocketagent.data.repository

import com.example.pocketagent.data.remote.openai.ChatCompletionResponse
import com.example.pocketagent.data.remote.openai.FunctionCallDto
import com.example.pocketagent.data.remote.openai.FunctionDefinitionDto
import com.example.pocketagent.data.remote.openai.MessageDto
import com.example.pocketagent.data.remote.openai.ToolCallDto
import com.example.pocketagent.data.remote.openai.ToolDto
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolDefinition

/*
 * Translation between the agent's domain types and OpenAI's tool-calling wire format
 * (Phase 4, design D1 and D3). Kept apart from AIRepositoryImpl so each file stays small.
 */

private const val FUNCTION_TYPE = "function"

/** An agent message as OpenAI expects it; a tool result becomes role `tool` with its call id. */
internal fun AgentMessage.toDto(): MessageDto =
    when (this) {
        is AgentMessage.System -> {
            MessageDto(role = "system", content = text)
        }

        is AgentMessage.User -> {
            MessageDto(role = "user", content = text)
        }

        is AgentMessage.Assistant -> {
            MessageDto(
                role = "assistant",
                content = text,
                // The model's tool calls must be sent back exactly, or the tool results that
                // follow refer to call ids OpenAI has never seen and the request is rejected.
                toolCalls = toolCalls.takeIf { it.isNotEmpty() }?.map { it.toDto() },
            )
        }

        is AgentMessage.ToolResult -> {
            MessageDto(role = "tool", content = content, toolCallId = callId)
        }
    }

/** A tool definition as a `tools` entry. Strict mode makes the model follow the schema exactly. */
internal fun ToolDefinition.toDto(): ToolDto =
    ToolDto(
        type = FUNCTION_TYPE,
        function =
            FunctionDefinitionDto(name = name, description = description, parameters = parameters, strict = true),
    )

private fun ToolCall.toDto(): ToolCallDto =
    ToolCallDto(id = id, type = FUNCTION_TYPE, function = FunctionCallDto(name = name, arguments = arguments))

private fun ToolCallDto.toDomain(): ToolCall = ToolCall(id = id, name = function.name, arguments = function.arguments)

/**
 * `choices[0]` as an agent reply: text, tool calls, or both. A reply with neither cannot be used,
 * so it is [AiError.InvalidResponse], as in Chat.
 */
internal fun ChatCompletionResponse.toAgentResult(): AiResult<AgentMessage.Assistant> {
    val choice = choices.firstOrNull()
    val text = choice?.message?.content?.takeIf { it.isNotBlank() }
    val callDtos = choice?.message?.toolCalls.orEmpty()
    val calls = callDtos.map { it.toDomain() }
    return if (text == null && calls.isEmpty()) {
        val reason = choice?.finishReason ?: "no choices"
        AiResult.Failure(AiError.InvalidResponse(detail = "The reply had no text and no tool calls ($reason)."))
    } else {
        AiResult.Success(AgentMessage.Assistant(text = text, toolCalls = calls))
    }
}
