package com.example.pocketagent.presentation.evaluation

import com.example.pocketagent.domain.evaluation.CaseResult
import com.example.pocketagent.domain.evaluation.EvalCase
import com.example.pocketagent.domain.evaluation.EvalSuite
import com.example.pocketagent.domain.evaluation.EvalSummary

/** The case being run: its position in the suite, the run number and how many runs are planned so far. */
data class RunningCase(
    val index: Int,
    val run: Int,
    val plannedRuns: Int,
)

/**
 * Everything the Eval Lab draws (Phase 7, design D6). "Not run" and "Running" are worked out here
 * from [results] and [running]; the domain only ever reports finished results.
 */
data class EvaluationUiState(
    val cases: List<EvalCase> = EvalSuite.cases,
    /** Finished results by case id; cleared when a new run starts. */
    val results: Map<String, CaseResult> = emptyMap(),
    /** The case being run, or null when the suite is not running. */
    val running: RunningCase? = null,
    /** False when no API key is configured: shows the missing-key banner and disables Run suite. */
    val isConfigured: Boolean = true,
) {
    val isRunning: Boolean get() = running != null

    val canRun: Boolean get() = isConfigured && !isRunning

    /** Shown once any case has a result; counts only the cases that have one. */
    val summary: EvalSummary? get() = if (results.isEmpty()) null else EvalSummary.of(cases, results)
}
