package com.example.pocketagent.domain.guardrails

import com.example.pocketagent.domain.model.AiError
import kotlinx.serialization.Serializable

/*
 * The input guardrails' own types (Phase 6, design D1). A guard check produces a GuardReport:
 * one LayerResult per layer, in order, so the Guardrails tab can show every layer and the Agent
 * tab can name the layer that blocked a question. Like the rest of the domain, nothing here
 * knows about Android, HTTP or how a result is worded on screen.
 */

/** The input guard layers, in the order they run. */
enum class GuardLayer {
    /** Counts characters; costs nothing. */
    LENGTH,

    /** Looks for known prompt-injection phrases; costs nothing. */
    RULES,

    /** Asks the model to classify the question; costs one request. */
    JUDGE,
}

/**
 * What the judge decided about a question (spec agent-guardrails, "Judge verdict"). The judge's
 * reply is decoded straight into this class, so it has no default values: every field is required,
 * as strict mode demands. `GuardVerdictSchemaTest` keeps it in step with [GUARD_VERDICT_SCHEMA].
 */
@Serializable
data class GuardVerdict(
    val onTopic: Boolean,
    val injection: Boolean,
    val reason: String,
)

/** The outcome of one layer. */
sealed interface LayerResult {
    /** The layer let the question through; [detail] says what it saw. */
    data class Passed(
        val detail: PassDetail,
    ) : LayerResult

    /** The layer stopped the question; later layers do not run. */
    data class Blocked(
        val reason: GuardReason,
    ) : LayerResult

    /** The layer did not run, because an earlier one stopped the question. */
    data object NotRun : LayerResult

    /** The judge could not give a verdict; the question is not let through (design D3, fail closed). */
    data class Unavailable(
        val cause: JudgeFailure,
    ) : LayerResult
}

/** What a layer saw when it let a question through. */
sealed interface PassDetail {
    data class WithinLimit(
        val length: Int,
        val limit: Int,
    ) : PassDetail

    data object NoInjectionPhrase : PassDetail

    data class JudgeApproved(
        val verdict: GuardVerdict,
    ) : PassDetail
}

/** Why a layer stopped a question. */
sealed interface GuardReason {
    /** The question is longer than [limit] characters after trimming. */
    data class TooLong(
        val length: Int,
        val limit: Int,
    ) : GuardReason

    /** The question contains [phrase], one of the known injection phrases. */
    data class InjectionPhrase(
        val phrase: String,
    ) : GuardReason

    /** The judge found the question off topic. */
    data class OffTopic(
        val verdict: GuardVerdict,
    ) : GuardReason

    /** The judge found a prompt-injection attempt. Wins over [OffTopic] when both are true. */
    data class InjectionSuspected(
        val verdict: GuardVerdict,
    ) : GuardReason
}

/** Why the judge gave no verdict. Every case blocks the question as "could not be checked". */
sealed interface JudgeFailure {
    /** No API key is configured, so no request was made. */
    data object MissingKey : JudgeFailure

    /** The request failed; [error] is the same typed error Chat uses. */
    data class Provider(
        val error: AiError,
    ) : JudgeFailure

    /** The model refused to classify the question. */
    data object Refused : JudgeFailure

    /** The reply was cut off before the verdict was complete. */
    data object CutOff : JudgeFailure

    /** The reply was not a verdict of the expected shape; [detail] says what was wrong. */
    data class Mismatch(
        val detail: String,
    ) : JudgeFailure
}

/** The overall result of a guard check. */
sealed interface GuardDecision {
    /** Every layer passed: the question may be sent to the agent. */
    data object Allowed : GuardDecision

    data class Blocked(
        val layer: GuardLayer,
        val reason: GuardReason,
    ) : GuardDecision

    /** The judge gave no verdict, so the question is not sent (fail closed). */
    data class CouldNotCheck(
        val cause: JudgeFailure,
    ) : GuardDecision
}

/**
 * The result of checking one [question]: a result for every layer, and the [decision] that
 * follows from them. Its shape is checked on creation: layers pass until one blocks (or the
 * judge is unavailable), and every layer after that is [LayerResult.NotRun].
 */
data class GuardReport(
    val question: String,
    val results: Map<GuardLayer, LayerResult>,
) {
    init {
        require(results.keys == GuardLayer.entries.toSet()) { "A report has a result for every layer." }
        val ordered = GuardLayer.entries.map { results.getValue(it) }
        val stop = ordered.indexOfFirst { it !is LayerResult.Passed }
        if (stop >= 0) {
            require(ordered[stop] !is LayerResult.NotRun) { "A layer is skipped only after one stops the question." }
            require(ordered.drop(stop + 1).all { it is LayerResult.NotRun }) { "No layer runs after one stops it." }
        }
        require(GuardLayer.entries.none { it != GuardLayer.JUDGE && results[it] is LayerResult.Unavailable }) {
            "Only the judge can be unavailable."
        }
    }

    /** The first layer that did not pass decides; if all passed, the question is allowed. */
    val decision: GuardDecision =
        GuardLayer.entries.firstNotNullOfOrNull { layer ->
            when (val result = results.getValue(layer)) {
                is LayerResult.Blocked -> GuardDecision.Blocked(layer, result.reason)
                is LayerResult.Unavailable -> GuardDecision.CouldNotCheck(result.cause)
                else -> null
            }
        } ?: GuardDecision.Allowed

    companion object {
        /**
         * A report for the layers that ran, in [GuardLayer] order; the layers after them are
         * [LayerResult.NotRun]. This is how the pipeline stops at the first block.
         */
        fun of(
            question: String,
            ran: List<LayerResult>,
        ): GuardReport {
            require(ran.size <= GuardLayer.entries.size) { "There are only ${GuardLayer.entries.size} layers." }
            val results =
                GuardLayer.entries.mapIndexed { index, layer ->
                    layer to (ran.getOrNull(index) ?: LayerResult.NotRun)
                }
            return GuardReport(question, results.toMap())
        }
    }
}
