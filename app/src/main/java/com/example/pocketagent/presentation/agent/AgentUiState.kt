package com.example.pocketagent.presentation.agent

import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ToolStep

/**
 * One question and what the agent did with it: the tool [steps] in the order they ran, then the
 * [answer]. [answer] is null while the run is in progress or after it failed.
 */
data class AgentTurn(
    val question: String,
    val steps: List<ToolStep> = emptyList(),
    val answer: String? = null,
)

/** What a run in progress is doing right now (spec agent-tool-calling, "Progress while the agent runs"). */
sealed interface AgentProgress {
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
    /** Non-null while a run is in progress. */
    val progress: AgentProgress? = null,
    /** Why the last run ended without an answer, shown until dismissed, retried or cleared. */
    val failure: AgentFailure? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
) {
    val isRunning: Boolean get() = progress != null

    /** Send is enabled only for non-blank input and when no run is in progress. */
    val canSend: Boolean get() = input.isNotBlank() && !isRunning

    /** Retry is offered after a failure that retrying can fix, for an unanswered last question. */
    val canRetry: Boolean
        get() = failure?.isRetryable == true && !isRunning && turns.lastOrNull()?.let { it.answer == null } == true

    /**
     * What a run sends: every question and every final answer, in order. Tool calls and results of
     * earlier runs are left out on purpose (spec "Follow-up questions keep the answers"): they cost
     * tokens, and the answer already says what the tools found.
     */
    val history: List<AgentMessage>
        get() =
            turns.flatMap { turn ->
                listOfNotNull(AgentMessage.User(turn.question), turn.answer?.let { AgentMessage.Assistant(text = it) })
            }
}

/** A missing or rejected key needs a fix in `local.properties`, so retrying cannot help. */
val AgentFailure.isRetryable: Boolean
    get() =
        when (this) {
            is AgentFailure.StepLimitReached -> true
            is AgentFailure.Provider -> error != AiError.MissingApiKey && error != AiError.InvalidApiKey
        }
