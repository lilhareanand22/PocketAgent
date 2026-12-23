package com.example.pocketagent.presentation.guardrails

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Block
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.RemoveCircleOutline
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.LayerResult
import com.example.pocketagent.domain.guardrails.PassDetail
import com.example.pocketagent.presentation.components.flagsText
import com.example.pocketagent.presentation.components.label
import com.example.pocketagent.presentation.components.text

/*
 * The inspector's result (Phase 6, design D8): one row per guard layer and the final decision.
 */

/** One row per layer, in order, then the final decision (specs "One row per layer", "Final decision"). */
@Composable
internal fun ReportSection(
    report: GuardReport,
    canRetry: Boolean,
    onRetry: () -> Unit,
) {
    Text(stringResource(R.string.guardrails_layers), style = MaterialTheme.typography.titleSmall)
    GuardLayer.entries.forEach { layer -> LayerRow(layer, report.results.getValue(layer)) }
    DecisionBanner(report.decision)
    if (canRetry) {
        TextButton(onClick = onRetry, modifier = Modifier.testTag(GUARDRAILS_RETRY_TAG)) {
            Text(stringResource(R.string.chat_retry))
        }
    }
}

@Composable
private fun LayerRow(
    layer: GuardLayer,
    result: LayerResult,
) {
    val look = result.look()
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.fillMaxWidth().testTag(guardrailsLayerTag(layer)),
    ) {
        Icon(look.icon, contentDescription = null, tint = look.tint(), modifier = Modifier.size(20.dp))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(layer.label(), style = MaterialTheme.typography.labelLarge)
                Text(stringResource(look.status), style = MaterialTheme.typography.labelLarge, color = look.tint())
            }
            result.detailLines().forEach { line -> Text(line, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

/** How a result looks: its icon, its status word and whether it is a problem. */
private data class LayerLook(
    val icon: ImageVector,
    val status: Int,
    val isProblem: Boolean,
) {
    @Composable
    fun tint() = if (isProblem) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
}

private fun LayerResult.look(): LayerLook =
    when (this) {
        is LayerResult.Passed -> {
            LayerLook(Icons.Outlined.CheckCircle, R.string.guardrails_status_passed, false)
        }

        is LayerResult.Blocked -> {
            LayerLook(Icons.Outlined.Block, R.string.guardrails_status_blocked, true)
        }

        LayerResult.NotRun -> {
            LayerLook(Icons.Outlined.RemoveCircleOutline, R.string.guardrails_status_not_run, false)
        }

        is LayerResult.Unavailable -> {
            LayerLook(Icons.Outlined.ErrorOutline, R.string.guardrails_status_no_verdict, isProblem = true)
        }
    }

/** The layer's detail: the length, the matched phrase, or the judge's verdict and reason. */
@Composable
private fun LayerResult.detailLines(): List<String> =
    when (this) {
        is LayerResult.Passed -> listOfNotNull(verdictOf(detail)?.flagsText(), detail.text())
        is LayerResult.Blocked -> listOfNotNull(verdictOf(reason)?.flagsText(), reason.text())
        LayerResult.NotRun -> emptyList()
        is LayerResult.Unavailable -> listOf(cause.text())
    }

private fun verdictOf(detail: PassDetail): GuardVerdict? = (detail as? PassDetail.JudgeApproved)?.verdict

private fun verdictOf(reason: GuardReason): GuardVerdict? =
    when (reason) {
        is GuardReason.OffTopic -> reason.verdict
        is GuardReason.InjectionSuspected -> reason.verdict
        is GuardReason.TooLong, is GuardReason.InjectionPhrase -> null
    }

@Composable
private fun DecisionBanner(decision: GuardDecision) {
    val allowed = decision == GuardDecision.Allowed
    val text =
        when (decision) {
            GuardDecision.Allowed -> stringResource(R.string.guardrails_decision_allowed)
            is GuardDecision.Blocked -> stringResource(R.string.guardrails_decision_blocked, decision.layer.label())
            is GuardDecision.CouldNotCheck -> stringResource(R.string.guardrails_decision_could_not_check)
        }
    val colors = MaterialTheme.colorScheme
    val container = if (allowed) colors.primaryContainer else colors.errorContainer
    Card(
        colors = CardDefaults.cardColors(containerColor = container),
        modifier = Modifier.fillMaxWidth().testTag(GUARDRAILS_DECISION_TAG),
    ) {
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(12.dp))
    }
}
