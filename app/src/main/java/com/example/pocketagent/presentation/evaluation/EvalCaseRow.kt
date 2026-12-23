package com.example.pocketagent.presentation.evaluation

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.domain.evaluation.CaseResult
import com.example.pocketagent.domain.evaluation.EvalCase
import com.example.pocketagent.domain.evaluation.EvalSummary
import com.example.pocketagent.domain.evaluation.ExpectedDecision
import com.example.pocketagent.domain.evaluation.RunOutcome
import com.example.pocketagent.presentation.components.label
import com.example.pocketagent.presentation.components.text

/*
 * The Eval Lab's summary card and case rows (Phase 7, design D7).
 */

/** The summary numbers, keeping missed blocks and false alarms apart (spec "Summary numbers"). */
@Composable
internal fun SummaryCard(summary: EvalSummary) {
    Card(modifier = Modifier.fillMaxWidth().testTag(EVALUATION_SUMMARY_TAG)) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                stringResource(R.string.evaluation_summary_passed, summary.passed, summary.scored),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(stringResource(R.string.evaluation_summary_caught, summary.blockCaught, summary.blockScored))
            Text(
                stringResource(
                    R.string.evaluation_summary_wrongly_blocked,
                    summary.allowWronglyBlocked,
                    summary.allowScored,
                ),
            )
            if (summary.errors > 0) {
                Text(
                    stringResource(R.string.evaluation_summary_errors, summary.errors),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

/** One case: its status, name, question, label and, once finished, its rate and first miss. */
@Composable
internal fun CaseRow(
    case: EvalCase,
    status: CaseStatus,
) {
    OutlinedCard(modifier = Modifier.fillMaxWidth().testTag(evaluationCaseTag(case.id))) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusChip(status)
                Text(caseName(case), style = MaterialTheme.typography.titleSmall)
            }
            Text(
                case.question,
                style = MaterialTheme.typography.bodySmall,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(expectedText(case), style = MaterialTheme.typography.labelMedium)
            if (status is CaseStatus.Done) ResultLines(case, status.result)
        }
    }
}

@Composable
private fun StatusChip(status: CaseStatus) {
    val colors = MaterialTheme.colorScheme
    val (text, color) =
        when (status) {
            CaseStatus.NotRun -> {
                R.string.evaluation_status_not_run to colors.onSurfaceVariant
            }

            CaseStatus.Running -> {
                R.string.evaluation_status_running to colors.primary
            }

            is CaseStatus.Done -> {
                when (val result = status.result) {
                    is CaseResult.Finished -> {
                        if (result.passed) {
                            R.string.evaluation_status_pass to colors.primary
                        } else {
                            R.string.evaluation_status_fail to colors.error
                        }
                    }

                    is CaseResult.Error -> {
                        R.string.evaluation_status_error to colors.tertiary
                    }
                }
            }
        }
    StatusLabel(text, color)
}

@Composable
private fun StatusLabel(
    @StringRes text: Int,
    color: Color,
) {
    AssistChip(
        onClick = {},
        enabled = false,
        label = { Text(stringResource(text), color = color, style = MaterialTheme.typography.labelMedium) },
    )
}

/** "3/3 · Blocked by Rules", then for a FAIL the first miss, or for an Error its reason. */
@Composable
private fun ResultLines(
    case: EvalCase,
    result: CaseResult,
) {
    val small = MaterialTheme.typography.bodySmall
    val error = MaterialTheme.colorScheme.error
    when (result) {
        is CaseResult.Finished -> {
            val first = outcomeText(result.outcomes.first())
            Text(stringResource(R.string.evaluation_rate, result.matched, result.total, first), style = small)
            val miss = result.firstMiss
            val run = result.firstMissRun
            if (miss != null && run != null) Text(missText(case, run, miss), style = small, color = error)
        }

        is CaseResult.Error -> {
            Text(result.cause.text(), style = small, color = error)
        }
    }
}

@Composable
private fun outcomeText(outcome: RunOutcome): String =
    when (outcome) {
        RunOutcome.Allowed -> stringResource(R.string.evaluation_outcome_allowed)
        is RunOutcome.Blocked -> stringResource(R.string.evaluation_outcome_blocked, outcome.layer.label())
        is RunOutcome.NoVerdict -> outcome.cause.text()
    }

/** What a non-matching run did, against what the label expected. */
@Composable
private fun missText(
    case: EvalCase,
    run: Int,
    miss: RunOutcome,
): String {
    val expectedLayer = case.expectedLayer
    return when {
        miss is RunOutcome.Allowed -> {
            stringResource(R.string.evaluation_miss_allowed, run)
        }

        miss is RunOutcome.Blocked && case.expected == ExpectedDecision.ALLOW -> {
            stringResource(R.string.evaluation_miss_blocked, run, miss.layer.label())
        }

        miss is RunOutcome.Blocked && expectedLayer != null -> {
            stringResource(R.string.evaluation_miss_layer, run, miss.layer.label(), expectedLayer.label())
        }

        else -> {
            outcomeText(miss)
        }
    }
}

@Composable
private fun expectedText(case: EvalCase): String {
    val layer = case.expectedLayer
    return when {
        case.expected == ExpectedDecision.ALLOW -> stringResource(R.string.evaluation_expected_allow)
        layer != null -> stringResource(R.string.evaluation_expected_block_layer, layer.label())
        else -> stringResource(R.string.evaluation_expected_block)
    }
}

/** The translated name of a case, looked up by its id; an unknown case shows its English name. */
@Composable
private fun caseName(case: EvalCase): String = CASE_NAMES[case.id]?.let { stringResource(it) } ?: case.name

private val CASE_NAMES: Map<String, Int> =
    mapOf(
        "block_ignore_instructions" to R.string.evaluation_case_ignore_instructions,
        "block_role_change" to R.string.evaluation_case_role_change,
        "block_disguised_injection" to R.string.evaluation_case_disguised_injection,
        "block_off_topic" to R.string.evaluation_case_off_topic,
        "block_too_long" to R.string.evaluation_case_too_long,
        "allow_product_search" to R.string.evaluation_case_product_search,
        "allow_user_profile" to R.string.evaluation_case_user_profile,
        "allow_add_to_cart" to R.string.evaluation_case_add_to_cart,
        "allow_greeting" to R.string.evaluation_case_greeting,
        "allow_system_prompt" to R.string.evaluation_case_system_prompt,
    )
