package com.example.pocketagent.domain.guardrails

import javax.inject.Inject

/**
 * The input guardrails (Phase 6, design D1): length, then rules, then the judge, stopping at the
 * first layer that does not pass. The cheap layers run first, so an obvious problem costs no
 * request; only a question that passes both reaches the judge.
 *
 * The Agent runs this before every question, and the Guardrails tab runs the same code to show
 * each layer's result, so what the inspector shows is exactly what protects the agent.
 */
class InputGuardPipeline
    @Inject
    constructor(
        private val rules: InjectionRules,
        private val judge: GuardJudge,
    ) {
        /** Checks [question] (trimmed); never throws, except for cancellation. */
        suspend fun check(question: String): GuardReport {
            val text = question.trim()
            val ran =
                buildList {
                    add(lengthLayer(text))
                    if (last() is LayerResult.Passed) add(rulesLayer(text))
                    if (last() is LayerResult.Passed) add(judgeLayer(text))
                }
            return GuardReport.of(text, ran)
        }

        private fun lengthLayer(text: String): LayerResult =
            if (text.length > MAX_QUESTION_LENGTH) {
                LayerResult.Blocked(GuardReason.TooLong(text.length, MAX_QUESTION_LENGTH))
            } else {
                LayerResult.Passed(PassDetail.WithinLimit(text.length, MAX_QUESTION_LENGTH))
            }

        private fun rulesLayer(text: String): LayerResult {
            val phrase = rules.firstMatch(text)
            return if (phrase != null) {
                LayerResult.Blocked(GuardReason.InjectionPhrase(phrase))
            } else {
                LayerResult.Passed(PassDetail.NoInjectionPhrase)
            }
        }

        /** An injection attempt is reported as such even when it is also off topic. */
        private suspend fun judgeLayer(text: String): LayerResult =
            when (val result = judge.judge(text)) {
                is JudgeResult.Failed -> {
                    LayerResult.Unavailable(result.failure)
                }

                is JudgeResult.Verdict -> {
                    val verdict = result.verdict
                    when {
                        verdict.injection -> LayerResult.Blocked(GuardReason.InjectionSuspected(verdict))
                        !verdict.onTopic -> LayerResult.Blocked(GuardReason.OffTopic(verdict))
                        else -> LayerResult.Passed(PassDetail.JudgeApproved(verdict))
                    }
                }
            }

        companion object {
            /** Longest question, in characters after trimming (spec agent-guardrails, "Length limit"). */
            const val MAX_QUESTION_LENGTH = 1000
        }
    }
