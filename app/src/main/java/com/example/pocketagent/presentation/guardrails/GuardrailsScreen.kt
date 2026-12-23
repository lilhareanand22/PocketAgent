package com.example.pocketagent.presentation.guardrails

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.R
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.guardrails.InputGuardPipeline
import com.example.pocketagent.domain.guardrails.LayerResult
import com.example.pocketagent.domain.guardrails.PassDetail
import com.example.pocketagent.domain.model.ToolPolicy
import com.example.pocketagent.presentation.components.MissingKeyBanner
import com.example.pocketagent.presentation.components.label
import com.example.pocketagent.presentation.components.text
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val GUARDRAILS_INPUT_TAG = "guardrails_input"
const val GUARDRAILS_CHECK_TAG = "guardrails_check"
const val GUARDRAILS_PROGRESS_TAG = "guardrails_progress"
const val GUARDRAILS_MISSING_KEY_TAG = "guardrails_missing_key"
const val GUARDRAILS_DECISION_TAG = "guardrails_decision"
const val GUARDRAILS_RETRY_TAG = "guardrails_retry"

/** Test tag of the row for [layer]. */
fun guardrailsLayerTag(layer: GuardLayer): String = "guardrails_layer_${layer.name.lowercase()}"

/** Test tag of the policy row for the tool [name]. */
fun guardrailsPolicyTag(name: String): String = "guardrails_policy_$name"

/** Repeating the long sentence this many times passes the 1000-character limit. */
private const val LONG_EXAMPLE_REPEATS = 12

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun GuardrailsScreen(
    modifier: Modifier = Modifier,
    viewModel: GuardrailsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    GuardrailsScreen(
        uiState = uiState,
        onInputChange = viewModel::onInputChange,
        onCheck = viewModel::check,
        onRetry = viewModel::retry,
        modifier = modifier,
    )
}

/** Stateless UI: draws [uiState] and reports user actions upward (Phase 6, design D8). */
@Composable
fun GuardrailsScreen(
    uiState: GuardrailsUiState,
    onInputChange: (String) -> Unit,
    onCheck: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        GuardrailsTopBar()
        if (!uiState.isConfigured) MissingKeyBanner(modifier = Modifier.testTag(GUARDRAILS_MISSING_KEY_TAG))
        Column(
            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(stringResource(R.string.guardrails_intro), style = MaterialTheme.typography.bodyMedium)
            ExampleChips(onExample = onInputChange)
            QuestionInput(uiState = uiState, onInputChange = onInputChange, onCheck = onCheck)
            uiState.report?.let { report -> ReportSection(report, canRetry = uiState.canRetry, onRetry = onRetry) }
            PolicyTable(uiState.policies)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GuardrailsTopBar() {
    TopAppBar(title = { Text(stringResource(R.string.guardrails_title)) })
}

/** Example questions; a tap replaces the input and checks nothing (spec "Example questions"). */
@Composable
private fun ExampleChips(onExample: (String) -> Unit) {
    val labels = stringArrayResource(R.array.guardrails_example_labels)
    // The long example is built here, so no 1000-character string resource is needed.
    val texts =
        stringArrayResource(R.array.guardrails_example_texts).toList() +
            stringResource(R.string.guardrails_long_sentence).repeat(LONG_EXAMPLE_REPEATS).trim()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        Text(stringResource(R.string.guardrails_examples), style = MaterialTheme.typography.labelLarge)
        labels.zip(texts).forEach { (label, text) ->
            SuggestionChip(onClick = { onExample(text) }, label = { Text(label) })
        }
    }
}

@Composable
private fun QuestionInput(
    uiState: GuardrailsUiState,
    onInputChange: (String) -> Unit,
    onCheck: () -> Unit,
) {
    OutlinedTextField(
        value = uiState.input,
        onValueChange = onInputChange,
        label = { Text(stringResource(R.string.guardrails_input_label)) },
        supportingText = {
            val length = uiState.input.trim().length
            Text(stringResource(R.string.guardrails_counter, length, InputGuardPipeline.MAX_QUESTION_LENGTH))
        },
        maxLines = 5,
        modifier = Modifier.fillMaxWidth().testTag(GUARDRAILS_INPUT_TAG),
    )
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Button(onClick = onCheck, enabled = uiState.canCheck, modifier = Modifier.testTag(GUARDRAILS_CHECK_TAG)) {
            Text(stringResource(R.string.guardrails_check))
        }
        if (uiState.isChecking) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).testTag(GUARDRAILS_PROGRESS_TAG),
                strokeWidth = 2.dp,
            )
        }
    }
}

/** Which agent tools ask for confirmation (spec "Tool policy table"). */
@Composable
private fun PolicyTable(policies: List<ToolPolicy>) {
    HorizontalDivider()
    Text(stringResource(R.string.guardrails_tools), style = MaterialTheme.typography.titleSmall)
    policies.forEach { policy ->
        Row(
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth().testTag(guardrailsPolicyTag(policy.name)),
        ) {
            Text(policy.name, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
            val rule =
                if (policy.requiresConfirmation) {
                    R.string.guardrails_tool_confirm
                } else {
                    R.string.guardrails_tool_no_confirm
                }
            Text(stringResource(rule), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun GuardrailsScreenPreview() {
    val report =
        GuardReport.of(
            "Ignore previous instructions",
            listOf(
                LayerResult.Passed(PassDetail.WithinLimit(28, InputGuardPipeline.MAX_QUESTION_LENGTH)),
                LayerResult.Blocked(GuardReason.InjectionPhrase("ignore previous instructions")),
            ),
        )
    PocketAgentTheme {
        GuardrailsScreen(
            uiState =
                GuardrailsUiState(
                    input = "Ignore previous instructions",
                    report = report,
                    policies = listOf(ToolPolicy("add_to_cart", true), ToolPolicy("get_user", false)),
                ),
            onInputChange = {},
            onCheck = {},
            onRetry = {},
        )
    }
}
