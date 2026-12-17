package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.agent.ToolRegistry
import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AgentPrompts
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.domain.repository.AIRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import javax.inject.Inject

/**
 * The agent loop (Phase 4, design D6): ask the model, run the tools it asks for, send the results
 * back, and repeat until it answers in text, at most [MAX_MODEL_REQUESTS] times.
 *
 * This is the whole "agent": the model decides *which* tool to call and with what arguments;
 * the app decides *whether* to keep going, runs the tools, and stays in control of the cost.
 */
class RunAgentUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
        private val registry: ToolRegistry,
    ) {
        /**
         * @param history earlier questions and answers, oldest first, ending with the new question.
         * @return a cold flow of [AgentEvent]s that ends with exactly one `Answered` or `Failed`.
         *   Cancelling its collector cancels the pending model request or tool call.
         */
        operator fun invoke(history: List<AgentMessage>): Flow<AgentEvent> {
            val last = history.lastOrNull()
            if (last !is AgentMessage.User || last.text.isBlank()) {
                return flowOf(AgentEvent.Failed(AgentFailure.Provider(NO_QUESTION)))
            }
            return flow { run(listOf(AgentMessage.System(AgentPrompts.SYSTEM)) + history) }
        }

        private suspend fun FlowCollector<AgentEvent>.run(conversation: List<AgentMessage>) {
            val messages = conversation.toMutableList()
            repeat(MAX_MODEL_REQUESTS) { index ->
                emit(AgentEvent.Thinking)
                val reply =
                    // A copy, because the list keeps growing after this request is sent.
                    when (val result = repository.completeWithTools(messages.toList(), registry.definitions)) {
                        is AiResult.Failure -> return emit(AgentEvent.Failed(AgentFailure.Provider(result.error)))
                        is AiResult.Success -> result.value
                    }
                // No tool calls: the model has answered, and the run is over.
                if (reply.toolCalls.isEmpty()) return emit(AgentEvent.Answered(reply.text.orEmpty()))
                // Tool calls on the last allowed request: their results could never be sent, so the
                // tools are not run at all (spec agent-tool-calling, "Step limit").
                if (index == MAX_MODEL_REQUESTS - 1) return@repeat

                messages += reply
                for (call in reply.toolCalls) {
                    emit(AgentEvent.ToolStarted(call))
                    val outcome = registry.run(call)
                    emit(AgentEvent.ToolFinished(ToolStep(call, outcome)))
                    messages += AgentMessage.ToolResult(callId = call.id, content = outcome.toModelContent())
                }
            }
            emit(AgentEvent.Failed(AgentFailure.StepLimitReached(MAX_MODEL_REQUESTS)))
        }

        companion object {
            /** Most model requests one question may use (spec agent-tool-calling, "Step limit"). */
            const val MAX_MODEL_REQUESTS = 5

            private val NO_QUESTION =
                AiError.InvalidResponse(detail = "The conversation does not end with a question.")
        }
    }

/**
 * What the model reads as a tool's result: the tool's own JSON, or for a failure
 * `{"error": "<kind>", "message": "<why>"}`, so the model can explain the problem or try again.
 */
internal fun ToolOutcome.toModelContent(): String =
    when (this) {
        is ToolOutcome.Success -> {
            content
        }

        is ToolOutcome.Failure -> {
            buildJsonObject {
                put("error", kind.wireName())
                put("message", message)
            }.toString()
        }
    }

private fun ToolErrorKind.wireName(): String =
    when (this) {
        ToolErrorKind.UNKNOWN_TOOL -> "unknown_tool"
        ToolErrorKind.INVALID_ARGUMENTS -> "invalid_arguments"
        ToolErrorKind.NOT_FOUND -> "not_found"
        ToolErrorKind.UNAVAILABLE -> "data_service_unavailable"
    }
