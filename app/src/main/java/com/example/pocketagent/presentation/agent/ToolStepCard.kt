package com.example.pocketagent.presentation.agent

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement

/** Test tag of the step card for the tool call with [callId]. */
fun agentStepTag(callId: String): String = "agent_step_$callId"

private val PrettyJson = Json { prettyPrint = true }

/**
 * One tool call of a run (spec agent-tool-calling, "Step cards show what the agent did").
 * Collapsed: the tool name and a one-line summary. Tapped: also the arguments the model sent
 * and, for a failed call, the error. The expanded state is view state only, so it lives here
 * (rememberSaveable keyed by the call id), not in the ViewModel.
 */
@Composable
fun ToolStepCard(
    step: ToolStep,
    modifier: Modifier = Modifier,
) {
    var expanded by rememberSaveable(step.call.id) { mutableStateOf(false) }
    val failure = step.outcome as? ToolOutcome.Failure
    val colors = MaterialTheme.colorScheme
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = if (failure != null) colors.errorContainer else colors.secondaryContainer,
            ),
        modifier = modifier.fillMaxWidth().clickable { expanded = !expanded }.testTag(agentStepTag(step.call.id)),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            StepHeader(
                name = step.call.name,
                failed = failure != null,
                denied = failure?.kind == ToolErrorKind.DENIED_BY_USER,
                expanded = expanded,
            )
            Text(text = step.outcome.summaryText(), style = MaterialTheme.typography.bodySmall)
            if (expanded) {
                Label(R.string.agent_step_arguments)
                Text(
                    text = prettyArguments(step.call.arguments),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                )
                if (failure != null) {
                    Label(R.string.agent_step_error)
                    Text(text = failure.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

@Composable
private fun StepHeader(
    name: String,
    failed: Boolean,
    denied: Boolean,
    expanded: Boolean,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(
            imageVector = if (failed) Icons.Outlined.ErrorOutline else Icons.Outlined.Build,
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Text(text = name, style = MaterialTheme.typography.labelLarge, fontFamily = FontFamily.Monospace)
        if (failed) {
            Text(
                // A denial is the user's choice, not an error, so it gets its own label.
                text = stringResource(if (denied) R.string.agent_step_denied else R.string.agent_step_failed),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.error,
            )
        }
        Row(modifier = Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription =
                    stringResource(if (expanded) R.string.agent_step_collapse else R.string.agent_step_expand),
            )
        }
    }
}

@Composable
private fun Label(text: Int) {
    Text(text = stringResource(text), style = MaterialTheme.typography.labelMedium)
}

/** A success shows the tool's summary; a failure shows its error as the summary. */
private fun ToolOutcome.summaryText(): String =
    when (this) {
        is ToolOutcome.Success -> summary
        is ToolOutcome.Failure -> message
    }

/** The model's arguments, pretty-printed; shown as written when they are not valid JSON. */
private fun prettyArguments(arguments: String): String =
    try {
        PrettyJson.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(arguments))
    } catch (_: SerializationException) {
        arguments
    }
