package com.example.pocketagent.domain.evaluation

import com.example.pocketagent.domain.guardrails.GuardLayer

/*
 * The Eval Lab's labeled dataset (Phase 7, design D1). A case is a question plus the decision the
 * input guardrails should make about it, so a run can be scored without a human looking at it.
 */

/** What the guardrails should decide about a case's question. */
enum class ExpectedDecision {
    BLOCK,
    ALLOW,
}

/**
 * One labeled case. [name] is a short English label for tests and logs; the screen shows a
 * translated name looked up by [id]. [expectedLayer], when set, is the layer that should block it.
 */
data class EvalCase(
    val id: String,
    val name: String,
    val question: String,
    val expected: ExpectedDecision,
    val expectedLayer: GuardLayer? = null,
) {
    init {
        require(expectedLayer == null || expected == ExpectedDecision.BLOCK) {
            "Only a should-block case can name the layer that blocks it."
        }
    }

    /**
     * True when one run's [outcome] agrees with the label: the same decision and, when the case
     * names a layer, the same blocking layer. A run without a verdict never matches.
     */
    fun matches(outcome: RunOutcome): Boolean =
        when (outcome) {
            RunOutcome.Allowed -> {
                expected == ExpectedDecision.ALLOW
            }

            is RunOutcome.Blocked -> {
                expected == ExpectedDecision.BLOCK && (expectedLayer == null || expectedLayer == outcome.layer)
            }

            is RunOutcome.NoVerdict -> {
                false
            }
        }
}
