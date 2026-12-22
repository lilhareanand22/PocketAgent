package com.example.pocketagent.domain.model

import com.example.pocketagent.domain.guardrails.GuardReport
import kotlinx.serialization.json.JsonObject

/*
 * The agent's own types (Phase 4, design D2), separate from ChatMessage: an agent conversation
 * has messages Chat never sees (tool calls and tool results), and a sealed type lets the compiler
 * check every case. Like the rest of the domain, nothing here knows about HTTP or OpenAI's JSON.
 */

/** One message of an agent conversation, independent of any provider's wire format. */
sealed interface AgentMessage {
    /** The app's instructions for the agent; always first, never shown. */
    data class System(
        val text: String,
    ) : AgentMessage

    /** A question the user typed. */
    data class User(
        val text: String,
    ) : AgentMessage

    /**
     * What the model replied: an answer ([text]), a request to run tools ([toolCalls]), or both.
     * A reply that asks for tools usually has no text.
     */
    data class Assistant(
        val text: String?,
        val toolCalls: List<ToolCall> = emptyList(),
    ) : AgentMessage

    /** The result of one tool call, sent back to the model. [callId] links it to its [ToolCall]. */
    data class ToolResult(
        val callId: String,
        /** JSON text: the tool's data, or `{"error": ..., "message": ...}`. */
        val content: String,
    ) : AgentMessage
}

/**
 * The model's request to run one tool. [arguments] is the JSON *text* the model wrote. It is kept
 * as text because the model may write invalid JSON; the tool registry parses and checks it.
 */
data class ToolCall(
    val id: String,
    val name: String,
    val arguments: String,
)

/**
 * How a tool is described to the model: its [name], a [description] of when to use it, and a
 * JSON Schema of its [parameters]. The model chooses tools from these three things alone.
 */
data class ToolDefinition(
    val name: String,
    val description: String,
    val parameters: JsonObject,
)

/** Why a tool call produced no data (spec agent-tools, "Tool failures are reported as results"). */
enum class ToolErrorKind {
    /** The model asked for a tool that is not registered. */
    UNKNOWN_TOOL,

    /** The arguments are not a JSON object, or do not match the tool's parameters. */
    INVALID_ARGUMENTS,

    /** The data service has no such item (HTTP 404). */
    NOT_FOUND,

    /** The data service could not be reached or failed. */
    UNAVAILABLE,

    /** The user denied a call to a tool that needs confirmation (Phase 6). */
    DENIED_BY_USER,
}

/** Whether calls to the tool [name] need the user's approval (Phase 6, design D4). */
data class ToolPolicy(
    val name: String,
    val requiresConfirmation: Boolean,
)

/** What running one tool call produced. */
sealed interface ToolOutcome {
    /** [content] is the JSON text sent to the model; [summary] is one short line for the step card. */
    data class Success(
        val content: String,
        val summary: String,
    ) : ToolOutcome

    /** The tool could not produce data; [message] says why in one short sentence. */
    data class Failure(
        val kind: ToolErrorKind,
        val message: String,
    ) : ToolOutcome
}

/** One tool call of a run together with its outcome: what a step card shows. */
data class ToolStep(
    val call: ToolCall,
    val outcome: ToolOutcome,
)

/** Why an agent run ended without an answer. */
sealed interface AgentFailure {
    /** A request to the model failed; [error] is the same typed error Chat uses. */
    data class Provider(
        val error: AiError,
    ) : AgentFailure

    /** The model still asked for tools on the last allowed request. */
    data class StepLimitReached(
        val maxRequests: Int,
    ) : AgentFailure

    /** A guard layer stopped the question, so no agent request was made (Phase 6). */
    data class Blocked(
        val report: GuardReport,
    ) : AgentFailure

    /** The judge gave no verdict, so the question was not sent (fail closed, Phase 6). */
    data class GuardUnavailable(
        val report: GuardReport,
    ) : AgentFailure
}

/**
 * Progress of one agent run, in order. A run starts with [Checking] and [GuardChecked], then
 * emits [Thinking] before every model request, [ToolStarted] and [ToolFinished] around every
 * tool call (with [AwaitingConfirmation] and [ConfirmationResolved] before a sensitive one),
 * and ends with exactly one [Answered] or [Failed].
 */
sealed interface AgentEvent {
    /** The input guards are checking the question (Phase 6). */
    data object Checking : AgentEvent

    /** The guards' result; the run continues only when it is allowed. */
    data class GuardChecked(
        val report: GuardReport,
    ) : AgentEvent

    /** The run waits for the user to approve or deny [call]. */
    data class AwaitingConfirmation(
        val call: ToolCall,
    ) : AgentEvent

    /** The user decided about [call]. */
    data class ConfirmationResolved(
        val call: ToolCall,
        val approved: Boolean,
    ) : AgentEvent

    /** A request to the model is about to be sent. */
    data object Thinking : AgentEvent

    data class ToolStarted(
        val call: ToolCall,
    ) : AgentEvent

    data class ToolFinished(
        val step: ToolStep,
    ) : AgentEvent

    data class Answered(
        val text: String,
    ) : AgentEvent

    data class Failed(
        val failure: AgentFailure,
    ) : AgentEvent
}
