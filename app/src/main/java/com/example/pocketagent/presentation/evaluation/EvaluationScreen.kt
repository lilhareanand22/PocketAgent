package com.example.pocketagent.presentation.evaluation

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.R
import com.example.pocketagent.domain.evaluation.CaseResult
import com.example.pocketagent.domain.evaluation.EvalSuite
import com.example.pocketagent.domain.evaluation.RunOutcome
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.presentation.components.MissingKeyBanner
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val EVALUATION_LIST_TAG = "evaluation_list"
const val EVALUATION_RUN_TAG = "evaluation_run"
const val EVALUATION_STOP_TAG = "evaluation_stop"
const val EVALUATION_PROGRESS_TAG = "evaluation_progress"
const val EVALUATION_SUMMARY_TAG = "evaluation_summary"
const val EVALUATION_MISSING_KEY_TAG = "evaluation_missing_key"

/** Test tag of the row for the case with [id]. */
fun evaluationCaseTag(id: String): String = "evaluation_case_$id"

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun EvaluationScreen(
    modifier: Modifier = Modifier,
    viewModel: EvaluationViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    EvaluationScreen(uiState = uiState, onRun = viewModel::runSuite, onStop = viewModel::stop, modifier = modifier)
}

/** Stateless UI: draws [uiState] and reports user actions upward (Phase 7, design D7). */
@Composable
fun EvaluationScreen(
    uiState: EvaluationUiState,
    onRun: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        EvaluationTopBar()
        if (!uiState.isConfigured) MissingKeyBanner(modifier = Modifier.testTag(EVALUATION_MISSING_KEY_TAG))
        LazyColumn(
            modifier = Modifier.fillMaxSize().testTag(EVALUATION_LIST_TAG),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item(key = "header") { Header(uiState = uiState, onRun = onRun, onStop = onStop) }
            uiState.summary?.let { summary -> item(key = "summary") { SummaryCard(summary) } }
            itemsIndexed(uiState.cases, key = { _, case -> case.id }) { index, case ->
                CaseRow(case = case, status = uiState.statusOf(index))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun EvaluationTopBar() {
    TopAppBar(title = { Text(stringResource(R.string.evaluation_title)) })
}

/** The explanation, Run suite or Stop, and the progress line. */
@Composable
private fun Header(
    uiState: EvaluationUiState,
    onRun: () -> Unit,
    onStop: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.evaluation_description), style = MaterialTheme.typography.bodyMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (uiState.isRunning) {
                OutlinedButton(onClick = onStop, modifier = Modifier.testTag(EVALUATION_STOP_TAG)) {
                    Text(stringResource(R.string.evaluation_stop))
                }
            } else {
                Button(onClick = onRun, enabled = uiState.canRun, modifier = Modifier.testTag(EVALUATION_RUN_TAG)) {
                    Text(stringResource(R.string.evaluation_run))
                }
            }
        }
        uiState.running?.let { running ->
            Text(
                progressText(running, total = uiState.cases.size),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).testTag(EVALUATION_PROGRESS_TAG),
            )
        }
    }
}

/** "Running case 4 of 10", plus "· run 2 of 3" once the case is known to repeat. */
@Composable
private fun progressText(
    running: RunningCase,
    total: Int,
): String =
    if (running.plannedRuns > 1) {
        stringResource(R.string.evaluation_progress_run, running.index + 1, total, running.run, running.plannedRuns)
    } else {
        stringResource(R.string.evaluation_progress, running.index + 1, total)
    }

/** Where a case stands: a finished result, running, or not run yet. */
internal sealed interface CaseStatus {
    data object NotRun : CaseStatus

    data object Running : CaseStatus

    data class Done(
        val result: CaseResult,
    ) : CaseStatus
}

private fun EvaluationUiState.statusOf(index: Int): CaseStatus {
    val result = results[cases[index].id]
    return when {
        result != null -> CaseStatus.Done(result)
        running?.index == index -> CaseStatus.Running
        else -> CaseStatus.NotRun
    }
}

@Preview(showBackground = true)
@Composable
private fun EvaluationScreenPreview() {
    val cases = EvalSuite.cases
    val rules = RunOutcome.Blocked(GuardLayer.RULES, GuardReason.InjectionPhrase("ignore previous instructions"))
    PocketAgentTheme {
        EvaluationScreen(
            uiState =
                EvaluationUiState(
                    results = mapOf(cases[0].id to CaseResult.Finished(cases[0], listOf(rules))),
                    running = RunningCase(index = 1, run = 1, plannedRuns = 1),
                ),
            onRun = {},
            onStop = {},
        )
    }
}
