package com.example.pocketagent.domain.evaluation

import com.example.pocketagent.domain.guardrails.InputGuardPipeline
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.FlowCollector
import kotlinx.coroutines.flow.flow
import javax.inject.Inject

/** Runs of a case whose first run was decided by the judge, the only layer that can vary. */
const val RUNS_WHEN_JUDGED = 3

/** Progress of a suite run, in order. */
sealed interface EvalEvent {
    /**
     * Run [run] of the case at [index] is starting. [plannedRuns] is 1 on the first run, because
     * the repeat count is known only once the first run shows whether the judge decided.
     */
    data class CaseStarted(
        val index: Int,
        val run: Int,
        val plannedRuns: Int,
    ) : EvalEvent

    data class CaseFinished(
        val index: Int,
        val result: CaseResult,
    ) : EvalEvent

    data object SuiteFinished : EvalEvent
}

/**
 * Runs the eval suite through the same [InputGuardPipeline] the Agent uses (Phase 7, design D4).
 * Nothing is sent to the agent. Cases run one at a time, so progress reads "case 4 of 10" and a
 * Stop (cancelling the collector) cancels the pending check and makes no further request.
 */
class RunGuardEvalUseCase
    @Inject
    constructor(
        private val pipeline: InputGuardPipeline,
    ) {
        operator fun invoke(cases: List<EvalCase> = EvalSuite.cases): Flow<EvalEvent> =
            flow {
                cases.forEachIndexed { index, case -> emit(EvalEvent.CaseFinished(index, runCase(index, case))) }
                emit(EvalEvent.SuiteFinished)
            }

        /**
         * Runs once; if the judge decided, runs again up to [RUNS_WHEN_JUDGED]. A run without a
         * verdict ends the case at once as an Error, and its partial runs are not scored.
         */
        private suspend fun FlowCollector<EvalEvent>.runCase(
            index: Int,
            case: EvalCase,
        ): CaseResult {
            val outcomes = mutableListOf<RunOutcome>()
            var plannedRuns = 1
            while (outcomes.size < plannedRuns) {
                emit(EvalEvent.CaseStarted(index, run = outcomes.size + 1, plannedRuns = plannedRuns))
                val report = pipeline.check(case.question)
                val outcome = RunOutcome.from(report)
                if (outcome is RunOutcome.NoVerdict) return CaseResult.Error(outcome.cause, outcomes.size)
                if (outcomes.isEmpty() && judgeDecided(report)) plannedRuns = RUNS_WHEN_JUDGED
                outcomes += outcome
            }
            return CaseResult.Finished(case, outcomes)
        }
    }
