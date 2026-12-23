package com.example.pocketagent.presentation.agent

import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.presentation.components.canRetryCheck

/**
 * One question and what the agent did with it: the [guard] check, the tool [steps] in the order
 * they ran, then the [answer]. [answer] is null while the run is in progress or after it failed.
 */
data class AgentTurn(
    val question: String,
    val steps: List<ToolStep> = emptyList(),
    val answer: String? = null,
    /** The input guards' result (Phase 6); null until the check has finished. */
    val guard: GuardReport? = null,
) {
    /** The guards stopped this question: it shows a "Blocked by guardrails" card. */
    val blocked: GuardDecision.Blocked? get() = guard?.decision as? GuardDecision.Blocked

    /** Only a question the guards allowed may be sent again as history. */
    val wasAllowed: Boolean get() = guard?.decision == GuardDecision.Allowed
}

/** What a run in progress is doing right now (spec agent-tool-calling, "Progress while the agent runs"). */
sealed interface AgentProgress {
    /** The input guards are checking the question (Phase 6). */
    data object Checking : AgentProgress

    /** A request to the model is pending. */
    data object Thinking : AgentProgress

    /** The tool [name] is running. */
    data class RunningTool(
        val name: String,
    ) : AgentProgress
}

/**
 * Everything the Agent screen draws (Phase 4, design D8). One immutable value, replaced with
 * `copy(...)` by the ViewModel, as on the Chat screen.
 */
data class AgentUiState(
    /** The session's questions, oldest first. */
    val turns: List<AgentTurn> = emptyList(),
    /** The text being typed. */
    val input: String = "",
    /** Non-null while a run is in progress and not waiting for the user. */
    val progress: AgentProgress? = null,
    /** The sensitive tool call waiting for Approve or Deny (Phase 6, design D7). */
    val pendingConfirmation: ToolCall? = null,
    /** Why the last run ended without an answer, shown until dismissed, retried or cleared. */
    val failure: AgentFailure? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
) {
    /** A run is in progress, also while it waits for a confirmation. */
    val isRunning: Boolean get() = progress != null || pendingConfirmation != null

    /** Send is enabled only for non-blank input and when no run is in progress or waiting. */
    val canSend: Boolean get() = input.isNotBlank() && !isRunning

    /** Retry is offered after a failure that retrying can fix, for an unanswered last question. */
    val canRetry: Boolean
        get() = failure?.isRetryable == true && !isRunning && turns.lastOrNull()?.let { it.answer == null } == true

    /**
     * What a run sends: the questions and final answers of earlier turns the guards allowed, then
     * the last question. Tool calls and results of earlier runs are left out on purpose (spec
     * "Follow-up questions keep the answers"). A blocked or unchecked question is never sent
     * again, so a later question cannot carry it past the guards (spec "Blocked question in the
     * conversation").
     */
    val history: List<AgentMessage>
        get() {
            val earlier =
                turns.dropLast(1).filter { it.wasAllowed }.flatMap { turn ->
                    val answer = turn.answer?.let { AgentMessage.Assistant(text = it) }
                    listOfNotNull(AgentMessage.User(turn.question), answer)
                }
            return earlier + listOfNotNull(turns.lastOrNull()?.let { AgentMessage.User(it.question) })
        }
}

/**
 * A missing or rejected key needs a fix in `local.properties`, so retrying cannot help. Neither
 * can retrying a blocked question: the same text is blocked again.
 */
val AgentFailure.isRetryable: Boolean
    get() =
        when (this) {
            is AgentFailure.StepLimitReached -> true
            is AgentFailure.Provider -> error != AiError.MissingApiKey && error != AiError.InvalidApiKey
            is AgentFailure.Blocked -> false
            is AgentFailure.GuardUnavailable -> report.decision.canRetryCheck
        }
