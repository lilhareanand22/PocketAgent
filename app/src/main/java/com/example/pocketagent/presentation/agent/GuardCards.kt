package com.example.pocketagent.presentation.agent

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.presentation.components.label
import com.example.pocketagent.presentation.components.text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

const val AGENT_BLOCKED_TAG = "agent_blocked"
const val AGENT_CONFIRMATION_TAG = "agent_confirmation"
const val AGENT_APPROVE_TAG = "agent_approve"
const val AGENT_DENY_TAG = "agent_deny"

/** A question the guards stopped: which layer, and why (spec agent-guardrails, "Blocked question"). */
@Composable
fun GuardBlockedCard(
    blocked: GuardDecision.Blocked,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth().testTag(AGENT_BLOCKED_TAG),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Block, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.agent_blocked_title, blocked.layer.label()),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            Text(text = blocked.reason.text(), style = MaterialTheme.typography.bodyMedium)
            Text(text = stringResource(R.string.agent_blocked_note), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/**
 * The run waits on this card until the user decides (spec agent-tool-confirmation,
 * "Confirmation card"): the tool, its arguments as label and value rows, Deny and Approve.
 */
@Composable
fun ConfirmationCard(
    call: ToolCall,
    onApprove: () -> Unit,
    onDeny: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        modifier = modifier.fillMaxWidth().testTag(AGENT_CONFIRMATION_TAG),
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Outlined.Shield, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(
                    text = stringResource(R.string.agent_confirm_title, call.name),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
            argumentRows(call.arguments).forEach { (name, value) ->
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(name, style = MaterialTheme.typography.bodyMedium, fontFamily = FontFamily.Monospace)
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            Text(stringResource(R.string.agent_confirm_body), style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onDeny, modifier = Modifier.testTag(AGENT_DENY_TAG)) {
                    Text(stringResource(R.string.agent_confirm_deny))
                }
                Button(onClick = onApprove, modifier = Modifier.testTag(AGENT_APPROVE_TAG)) {
                    Text(stringResource(R.string.agent_confirm_approve))
                }
            }
        }
    }
}

/** `{"userId":5}` becomes `userId` to `5`. Arguments are valid JSON here: invalid ones never reach the card. */
private fun argumentRows(arguments: String): List<Pair<String, String>> {
    val parsed = runCatching { Json.parseToJsonElement(arguments) as? JsonObject }.getOrNull()
    return parsed?.map { (name, value) -> name to ((value as? JsonPrimitive)?.content ?: value.toString()) }
        ?: listOf("arguments" to arguments)
}
