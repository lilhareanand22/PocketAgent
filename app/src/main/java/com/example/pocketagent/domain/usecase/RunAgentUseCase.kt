package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.agent.ToolApprover
import com.example.pocketagent.domain.agent.ToolRegistry
import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.guardrails.InputGuardPipeline
import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AgentPrompts
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ToolCall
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
 *
 * Phase 6 adds two guardrails the model cannot talk its way past (design D6): the question must
 * pass the input guards before any agent request, and a tool that changes data runs only after
 * the user approves the call. Neither the judge request nor the wait counts toward the limit.
 */
class RunAgentUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
        private val registry: ToolRegistry,
        private val guards: InputGuardPipeline,
    ) {
        /**
         * @param history earlier questions and answers, oldest first, ending with the new question.
         * @param approver asked before every call to a tool that requires confirmation.
         * @return a cold flow of [AgentEvent]s that ends with exactly one `Answered` or `Failed`.
         *   Cancelling its collector cancels the pending check, model request, wait or tool call.
         */
        operator fun invoke(
            history: List<AgentMessage>,
            approver: ToolApprover,
        ): Flow<AgentEvent> {
            val last = history.lastOrNull()
            if (last !is AgentMessage.User || last.text.isBlank()) {
                return flowOf(AgentEvent.Failed(AgentFailure.Provider(NO_QUESTION)))
            }
            return flow {
                emit(AgentEvent.Checking)
                // Only the new question is checked: earlier ones were checked when they were sent.
                val report = guards.check(last.text)
                emit(AgentEvent.GuardChecked(report))
                when (report.decision) {
                    GuardDecision.Allowed -> run(listOf(AgentMessage.System(AgentPrompts.SYSTEM)) + history, approver)
                    is GuardDecision.Blocked -> emit(AgentEvent.Failed(AgentFailure.Blocked(report)))
                    is GuardDecision.CouldNotCheck -> emit(AgentEvent.Failed(AgentFailure.GuardUnavailable(report)))
                }
            }
        }

        private suspend fun FlowCollector<AgentEvent>.run(
            conversation: List<AgentMessage>,
            approver: ToolApprover,
        ) {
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
                    val outcome = runCall(call, approver)
                    messages += AgentMessage.ToolResult(callId = call.id, content = outcome.toModelContent())
                }
            }
            emit(AgentEvent.Failed(AgentFailure.StepLimitReached(MAX_MODEL_REQUESTS)))
        }

        /**
         * Runs one call. Invalid arguments are returned at once; the user is never asked about a
         * call that would fail anyway. A sensitive call waits for [approver]; a denial is sent to
         * the model as `denied_by_user`, so it can answer without the action.
         */
        private suspend fun FlowCollector<AgentEvent>.runCall(
            call: ToolCall,
            approver: ToolApprover,
        ): ToolOutcome {
            val rejected = registry.precheck(call)
            val approved =
                if (rejected == null && registry.requiresConfirmation(call.name)) {
                    emit(AgentEvent.AwaitingConfirmation(call))
                    approver.approve(call).also { emit(AgentEvent.ConfirmationResolved(call, it)) }
                } else {
                    true
                }
            emit(AgentEvent.ToolStarted(call))
            val outcome =
                when {
                    rejected != null -> rejected
                    approved -> registry.run(call)
                    else -> DENIED
                }
            emit(AgentEvent.ToolFinished(ToolStep(call, outcome)))
            return outcome
        }

        companion object {
            /** Most model requests one question may use (spec agent-tool-calling, "Step limit"). */
            const val MAX_MODEL_REQUESTS = 5

            private val DENIED = ToolOutcome.Failure(ToolErrorKind.DENIED_BY_USER, "The user denied this action.")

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
        ToolErrorKind.DENIED_BY_USER -> "denied_by_user"
    }
