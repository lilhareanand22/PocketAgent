package com.example.pocketagent.presentation.structuredoutput

import androidx.annotation.StringRes
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.R
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketCategory
import com.example.pocketagent.domain.model.TicketPriority
import com.example.pocketagent.domain.model.TicketSentiment
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.presentation.components.AiErrorCard
import com.example.pocketagent.presentation.components.MissingKeyBanner
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val STRUCTURED_TICKET_TAG = "structured_ticket"
const val STRUCTURED_TRIAGE_TAG = "structured_triage"
const val STRUCTURED_PROGRESS_TAG = "structured_progress"
const val STRUCTURED_ERROR_TAG = "structured_error"
const val STRUCTURED_MISSING_KEY_TAG = "structured_missing_key"
const val STRUCTURED_OUTCOME_TAG = "structured_outcome"

/** Test tag of the segmented button for [mode]. */
fun structuredModeTag(mode: OutputMode): String = "structured_mode_${mode.name.lowercase()}"

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun StructuredOutputScreen(
    modifier: Modifier = Modifier,
    viewModel: StructuredOutputViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    StructuredOutputScreen(
        uiState = uiState,
        onTicketChange = viewModel::onTicketChange,
        onModeSelected = viewModel::onModeSelected,
        onTriage = viewModel::triage,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        modifier = modifier,
    )
}

/** Stateless UI: draws [uiState] and reports user actions upward (Phase 5, design D7). */
@Composable
fun StructuredOutputScreen(
    uiState: StructuredOutputUiState,
    onTicketChange: (String) -> Unit,
    onModeSelected: (OutputMode) -> Unit,
    onTriage: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier.fillMaxSize()) {
        StructuredTopBar()
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .imePadding(),
        ) {
            if (!uiState.isConfigured) MissingKeyBanner(modifier = Modifier.testTag(STRUCTURED_MISSING_KEY_TAG))
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(stringResource(R.string.structured_description), style = MaterialTheme.typography.bodyMedium)
                ModeSelector(selected = uiState.mode, onModeSelected = onModeSelected)
                SampleChips(onSample = onTicketChange)
                TicketInput(uiState = uiState, onTicketChange = onTicketChange, onTriage = onTriage)
            }
            val failure = uiState.failure
            val outcome = uiState.outcome
            when {
                failure != null -> {
                    AiErrorCard(failure, onRetry, onDismissError, Modifier.testTag(STRUCTURED_ERROR_TAG))
                }

                outcome != null -> {
                    OutcomeCard(
                        outcome = outcome,
                        canRetry = uiState.canRetry,
                        onRetry = onRetry,
                        modifier = Modifier.padding(16.dp).testTag(STRUCTURED_OUTCOME_TAG),
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StructuredTopBar() {
    TopAppBar(title = { Text(stringResource(R.string.structured_title)) })
}

/** The three modes, as a single-choice segmented row (spec "Output mode selection"). */
@Composable
private fun ModeSelector(
    selected: OutputMode,
    onModeSelected: (OutputMode) -> Unit,
) {
    val modes = OutputMode.entries
    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
        modes.forEachIndexed { index, mode ->
            SegmentedButton(
                selected = mode == selected,
                onClick = { onModeSelected(mode) },
                shape = SegmentedButtonDefaults.itemShape(index = index, count = modes.size),
                modifier = Modifier.testTag(structuredModeTag(mode)),
            ) {
                Text(stringResource(mode.shortLabelRes))
            }
        }
    }
}

/** Sample tickets; a tap replaces the ticket and sends nothing (spec "Sample tickets"). */
@Composable
private fun SampleChips(onSample: (String) -> Unit) {
    val labels = stringArrayResource(R.array.structured_sample_labels)
    val tickets = stringArrayResource(R.array.structured_sample_tickets)
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
    ) {
        Text(stringResource(R.string.structured_samples), style = MaterialTheme.typography.labelLarge)
        labels.zip(tickets).forEach { (label, ticket) ->
            SuggestionChip(onClick = { onSample(ticket) }, label = { Text(label) })
        }
    }
}

@Composable
private fun TicketInput(
    uiState: StructuredOutputUiState,
    onTicketChange: (String) -> Unit,
    onTriage: () -> Unit,
) {
    OutlinedTextField(
        value = uiState.ticket,
        onValueChange = onTicketChange,
        label = { Text(stringResource(R.string.structured_ticket_label)) },
        minLines = 3,
        maxLines = 6,
        modifier = Modifier.fillMaxWidth().testTag(STRUCTURED_TICKET_TAG),
    )
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (uiState.isRunning) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp).testTag(STRUCTURED_PROGRESS_TAG),
                strokeWidth = 2.dp,
            )
        }
        Button(
            onClick = onTriage,
            enabled = uiState.canTriage,
            modifier = Modifier.testTag(STRUCTURED_TRIAGE_TAG),
        ) {
            Text(stringResource(R.string.structured_triage))
        }
    }
}

/** Short label on the mode button. */
@get:StringRes
private val OutputMode.shortLabelRes: Int
    get() =
        when (this) {
            OutputMode.PROMPT_ONLY -> R.string.structured_mode_prompt_only
            OutputMode.JSON_MODE -> R.string.structured_mode_json
            OutputMode.STRICT_SCHEMA -> R.string.structured_mode_strict
        }

@Preview(showBackground = true)
@Composable
private fun StructuredOutputScreenPreview() {
    val triage =
        TicketTriage(
            category = TicketCategory.PRODUCT_DEFECT,
            priority = TicketPriority.HIGH,
            sentiment = TicketSentiment.NEGATIVE,
            summary = "Order arrived with a cracked screen; customer wants a refund.",
            customerName = "Priya Sharma",
            orderId = "4512",
            actionItems = listOf("Issue a refund to the card"),
        )
    PocketAgentTheme {
        StructuredOutputScreen(
            uiState =
                StructuredOutputUiState(
                    ticket = "Hi, this is Priya Sharma. Order #4512 arrived with a cracked screen.",
                    outcome = TriageOutcome.Parsed(OutputMode.STRICT_SCHEMA, triage, "{}"),
                ),
            onTicketChange = {},
            onModeSelected = {},
            onTriage = {},
            onRetry = {},
            onDismissError = {},
        )
    }
}
