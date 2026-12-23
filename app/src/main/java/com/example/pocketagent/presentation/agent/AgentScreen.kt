package com.example.pocketagent.presentation.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.presentation.chat.scrollToBottomOf
import com.example.pocketagent.presentation.components.AiErrorCard
import com.example.pocketagent.presentation.components.ErrorCard
import com.example.pocketagent.presentation.components.MissingKeyBanner
import com.example.pocketagent.presentation.components.text
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val AGENT_INPUT_TAG = "agent_input"
const val AGENT_TURNS_TAG = "agent_turns"
const val AGENT_PROGRESS_TAG = "agent_progress"
const val AGENT_ERROR_TAG = "agent_error"
const val AGENT_MISSING_KEY_TAG = "agent_missing_key"
const val AGENT_EMPTY_TAG = "agent_empty"

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun AgentScreen(
    modifier: Modifier = Modifier,
    viewModel: AgentViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AgentScreen(
        uiState = uiState,
        onInputChange = viewModel::onInputChange,
        onSend = viewModel::send,
        onRetry = viewModel::retry,
        onDismissError = viewModel::dismissError,
        onClear = viewModel::clear,
        onApprove = viewModel::approve,
        onDeny = viewModel::deny,
        modifier = modifier,
    )
}

/** Stateless UI: draws [uiState] and reports user actions upward (Phase 4, design D8). */
@Composable
fun AgentScreen(
    uiState: AgentUiState,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    onRetry: () -> Unit,
    onDismissError: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
    onApprove: () -> Unit = {},
    onDeny: () -> Unit = {},
) {
    Column(modifier = modifier.fillMaxSize()) {
        AgentTopBar(canClear = uiState.turns.isNotEmpty() || uiState.isRunning, onClear = onClear)
        if (!uiState.isConfigured) MissingKeyBanner(modifier = Modifier.testTag(AGENT_MISSING_KEY_TAG))
        TurnList(uiState = uiState, onApprove = onApprove, onDeny = onDeny, modifier = Modifier.weight(1f))
        uiState.failure?.let { FailureCard(it, uiState.canRetry, onRetry, onDismissError) }
        AgentInputRow(
            input = uiState.input,
            canSend = uiState.canSend,
            onInputChange = onInputChange,
            onSend = onSend,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AgentTopBar(
    canClear: Boolean,
    onClear: () -> Unit,
) {
    TopAppBar(
        title = { Text(stringResource(R.string.agent_title)) },
        actions = {
            IconButton(onClick = onClear, enabled = canClear) {
                Icon(Icons.Outlined.DeleteSweep, contentDescription = stringResource(R.string.chat_clear))
            }
        },
    )
}

@Composable
private fun TurnList(
    uiState: AgentUiState,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (uiState.turns.isEmpty()) {
        EmptyHint(modifier)
        return
    }
    val listState = rememberLazyListState()
    val itemCount = uiState.turns.sumOf { it.itemCount } + if (uiState.isRunning) 1 else 0
    // The newest item, so a step card, the answer, the progress row or the confirmation card is in view.
    // Keep the newest item (a step card, the answer or the progress row) in view as it arrives.
    LaunchedEffect(itemCount) { listState.scrollToBottomOf(itemCount - 1) }
    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxWidth().testTag(AGENT_TURNS_TAG),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        uiState.turns.forEachIndexed { index, turn -> turnItems(index, turn) }
        uiState.pendingConfirmation?.let { call ->
            item(key = "confirm-${call.id}") { ConfirmationCard(call, onApprove = onApprove, onDeny = onDeny) }
        }
        uiState.progress?.let { progress -> item(key = "progress") { ProgressRow(progress) } }
    }
}

/** Rows one turn takes in the list: its question, a blocked card or its steps, and its answer. */
private val AgentTurn.itemCount: Int get() = 1 + steps.size + listOfNotNull(answer, blocked).size

/** One turn: the question, then a blocked card, or its step cards in order and the answer. */
private fun LazyListScope.turnItems(
    index: Int,
    turn: AgentTurn,
) {
    item(key = "q$index") { Bubble(text = turn.question, isUser = true) }
    turn.blocked?.let { blocked -> item(key = "b$index") { GuardBlockedCard(blocked) } }
    items(turn.steps, key = { "s$index-${it.call.id}" }) { step -> ToolStepCard(step) }
    turn.answer?.let { answer -> item(key = "a$index") { Bubble(text = answer, isUser = false) } }
}

@Composable
private fun EmptyHint(modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(24.dp).testTag(AGENT_EMPTY_TAG),
        verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(stringResource(R.string.agent_description), style = MaterialTheme.typography.bodyLarge)
        Text(stringResource(R.string.agent_examples), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Bubble(
    text: String,
    isUser: Boolean,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            color = if (isUser) colors.primaryContainer else colors.surfaceVariant,
            shape = MaterialTheme.shapes.large,
            modifier = Modifier.widthIn(max = 320.dp),
        ) {
            Text(text = text, modifier = Modifier.padding(12.dp))
        }
    }
}

@Composable
private fun ProgressRow(progress: AgentProgress) {
    val text =
        when (progress) {
            AgentProgress.Checking -> stringResource(R.string.agent_checking)
            AgentProgress.Thinking -> stringResource(R.string.agent_thinking)
            is AgentProgress.RunningTool -> stringResource(R.string.agent_running_tool, progress.name)
        }
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.testTag(AGENT_PROGRESS_TAG),
    ) {
        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
        Text(text, style = MaterialTheme.typography.bodyMedium)
    }
}

/**
 * A provider failure uses Chat's error messages; the step limit has its own. A question the
 * judge could not check says so, with the judge's error. A blocked question has its card in the
 * turn instead, so it never reaches here.
 */
@Composable
private fun FailureCard(
    failure: AgentFailure,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    val modifier = Modifier.testTag(AGENT_ERROR_TAG)
    when (failure) {
        is AgentFailure.Provider -> {
            AiErrorCard(failure.error, onRetry, onDismiss, modifier)
        }

        is AgentFailure.GuardUnavailable -> {
            ErrorCard(
                message = stringResource(R.string.agent_guard_unavailable),
                detail = (failure.report.decision as? GuardDecision.CouldNotCheck)?.cause?.text(),
                canRetry = canRetry,
                onRetry = onRetry,
                onDismiss = onDismiss,
                modifier = modifier,
            )
        }

        is AgentFailure.Blocked -> {
            Unit
        }

        is AgentFailure.StepLimitReached -> {
            ErrorCard(
                message = stringResource(R.string.agent_step_limit, failure.maxRequests),
                detail = null,
                canRetry = canRetry,
                onRetry = onRetry,
                onDismiss = onDismiss,
                modifier = modifier,
            )
        }
    }
}

@Composable
private fun AgentInputRow(
    input: String,
    canSend: Boolean,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        // Lifts the row above the keyboard, as on the Chat screen.
        modifier = Modifier.fillMaxWidth().imePadding().padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
    ) {
        OutlinedTextField(
            value = input,
            onValueChange = onInputChange,
            label = { Text(stringResource(R.string.agent_input_label)) },
            maxLines = 4,
            modifier = Modifier.weight(1f).testTag(AGENT_INPUT_TAG),
        )
        IconButton(onClick = onSend, enabled = canSend) {
            Icon(Icons.AutoMirrored.Filled.Send, contentDescription = stringResource(R.string.chat_send))
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun AgentScreenPreview() {
    val call = ToolCall("call_1", "get_user", """{"id":5}""")
    val missing = ToolCall("call_2", "get_user", """{"id":999}""")
    PocketAgentTheme {
        AgentScreen(
            uiState =
                AgentUiState(
                    turns =
                        listOf(
                            AgentTurn(
                                question = "Who are users 5 and 999?",
                                steps =
                                    listOf(
                                        ToolStep(call, ToolOutcome.Success("{}", "User Emma Miller")),
                                        ToolStep(
                                            missing,
                                            ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "User 999 was not found."),
                                        ),
                                    ),
                                answer = "User 5 is Emma Miller. There is no user 999.",
                            ),
                        ),
                ),
            onInputChange = {},
            onSend = {},
            onRetry = {},
            onDismissError = {},
            onClear = {},
        )
    }
}
