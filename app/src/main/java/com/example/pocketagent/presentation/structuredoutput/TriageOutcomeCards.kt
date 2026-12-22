package com.example.pocketagent.presentation.structuredoutput

import androidx.annotation.StringRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketCategory
import com.example.pocketagent.domain.model.TicketPriority
import com.example.pocketagent.domain.model.TicketSentiment
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome

const val STRUCTURED_RAW_TOGGLE_TAG = "structured_raw_toggle"
const val STRUCTURED_RAW_TEXT_TAG = "structured_raw_text"
const val STRUCTURED_RETRY_TAG = "structured_retry"

/*
 * The cards for each TriageOutcome (Phase 5, design D7). Every card names the mode the reply came
 * from, so changing the mode afterwards does not make the card lie about it.
 */

/** The card for [outcome]; Retry appears only on a cut-off reply, when [canRetry]. */
@Composable
fun OutcomeCard(
    outcome: TriageOutcome,
    canRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    when (outcome) {
        is TriageOutcome.Parsed -> TriageResultCard(outcome, modifier)
        is TriageOutcome.SchemaMismatch -> SchemaMismatchCard(outcome, modifier)
        is TriageOutcome.CutOff -> CutOffCard(outcome, canRetry, onRetry, modifier)
        is TriageOutcome.Refused -> RefusalCard(outcome, modifier)
    }
}

/** A decoded triage: chips, summary, name and order, action items, and the raw JSON. */
@Composable
private fun TriageResultCard(
    outcome: TriageOutcome.Parsed,
    modifier: Modifier = Modifier,
) {
    val triage = outcome.triage
    OutcomeSurface(mode = outcome.mode, modifier = modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LabelChip(triage.category.labelRes)
            LabelChip(triage.priority.labelRes)
            LabelChip(triage.sentiment.labelRes)
        }
        Text(triage.summary, style = MaterialTheme.typography.bodyLarge)
        Field(R.string.structured_customer, triage.customerName)
        Field(R.string.structured_order, triage.orderId)
        ActionItems(triage)
        RawSection(titleRes = R.string.structured_raw_json, text = outcome.prettyJson)
    }
}

/** The reply did not fit: why, and the reply exactly as received (spec "Replies that do not match the schema"). */
@Composable
private fun SchemaMismatchCard(
    outcome: TriageOutcome.SchemaMismatch,
    modifier: Modifier = Modifier,
) {
    OutcomeSurface(mode = outcome.mode, isProblem = true, modifier = modifier) {
        Text(stringResource(R.string.structured_mismatch_title), style = MaterialTheme.typography.titleSmall)
        Text(reasonText(outcome.reason), style = MaterialTheme.typography.bodyMedium)
        (outcome.reason as? MismatchReason.InvalidValue)?.let { reason ->
            Text(reason.detail, style = MaterialTheme.typography.bodySmall)
        }
        RawSection(titleRes = R.string.structured_raw_reply, text = outcome.rawText)
    }
}

@Composable
private fun CutOffCard(
    outcome: TriageOutcome.CutOff,
    canRetry: Boolean,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    OutcomeSurface(mode = outcome.mode, isProblem = true, modifier = modifier) {
        Text(stringResource(R.string.structured_cut_off_title), style = MaterialTheme.typography.titleSmall)
        Text(stringResource(R.string.structured_cut_off_body), style = MaterialTheme.typography.bodyMedium)
        RawSection(titleRes = R.string.structured_raw_reply, text = outcome.partialText)
        if (canRetry) {
            TextButton(onClick = onRetry, modifier = Modifier.align(Alignment.End).testTag(STRUCTURED_RETRY_TAG)) {
                Text(stringResource(R.string.chat_retry))
            }
        }
    }
}

@Composable
private fun RefusalCard(
    outcome: TriageOutcome.Refused,
    modifier: Modifier = Modifier,
) {
    OutcomeSurface(mode = outcome.mode, isProblem = true, modifier = modifier) {
        Text(stringResource(R.string.structured_refused_title), style = MaterialTheme.typography.titleSmall)
        Text(outcome.message, style = MaterialTheme.typography.bodyMedium)
    }
}

/** The card frame: the mode label first, then [content]; problem outcomes use the error colours. */
@Composable
private fun OutcomeSurface(
    mode: OutputMode,
    modifier: Modifier = Modifier,
    isProblem: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Card(
        colors =
            CardDefaults.cardColors(
                containerColor = if (isProblem) colors.errorContainer else colors.surfaceVariant,
            ),
        modifier = modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                stringResource(R.string.structured_from_mode, stringResource(mode.labelRes)),
                style = MaterialTheme.typography.labelMedium,
            )
            content()
        }
    }
}

@Composable
private fun LabelChip(
    @StringRes labelRes: Int,
) {
    AssistChip(onClick = {}, label = { Text(stringResource(labelRes)) })
}

/** "Customer: Priya", or "Not given" when the model returned null. */
@Composable
private fun Field(
    @StringRes nameRes: Int,
    value: String?,
) {
    Text(
        "${stringResource(nameRes)}: ${value ?: stringResource(R.string.structured_not_given)}",
        style = MaterialTheme.typography.bodyMedium,
    )
}

@Composable
private fun ActionItems(triage: TicketTriage) {
    Text(stringResource(R.string.structured_action_items), style = MaterialTheme.typography.titleSmall)
    if (triage.actionItems.isEmpty()) {
        Text(stringResource(R.string.structured_no_action_items), style = MaterialTheme.typography.bodyMedium)
    } else {
        triage.actionItems.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
    }
}

/**
 * The reply text, collapsed by default (spec "Raw JSON view"). The expanded flag is view state,
 * kept with [rememberSaveable], not in the ViewModel.
 */
@Composable
private fun RawSection(
    @StringRes titleRes: Int,
    text: String,
) {
    var expanded by rememberSaveable(text) { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(titleRes), style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
        TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag(STRUCTURED_RAW_TOGGLE_TAG)) {
            Text(stringResource(if (expanded) R.string.structured_hide_raw else R.string.structured_show_raw))
        }
    }
    if (expanded) {
        Text(
            text,
            fontFamily = FontFamily.Monospace,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.testTag(STRUCTURED_RAW_TEXT_TAG),
        )
    }
}

@Composable
private fun reasonText(reason: MismatchReason): String =
    when (reason) {
        MismatchReason.NotJson -> {
            stringResource(R.string.structured_mismatch_not_json)
        }

        is MismatchReason.MissingFields -> {
            stringResource(R.string.structured_mismatch_missing, reason.names.joinToString())
        }

        is MismatchReason.UnknownFields -> {
            stringResource(R.string.structured_mismatch_unknown, reason.names.joinToString())
        }

        is MismatchReason.InvalidValue -> {
            reason.field?.let { stringResource(R.string.structured_mismatch_invalid_field, it) }
                ?: stringResource(R.string.structured_mismatch_invalid)
        }
    }

/** Full mode name, used in the "From ..." label. */
@get:StringRes
private val OutputMode.labelRes: Int
    get() =
        when (this) {
            OutputMode.PROMPT_ONLY -> R.string.structured_mode_label_prompt_only
            OutputMode.JSON_MODE -> R.string.structured_mode_label_json
            OutputMode.STRICT_SCHEMA -> R.string.structured_mode_label_strict
        }

@get:StringRes
private val TicketCategory.labelRes: Int
    get() =
        when (this) {
            TicketCategory.BILLING -> R.string.structured_category_billing
            TicketCategory.SHIPPING -> R.string.structured_category_shipping
            TicketCategory.PRODUCT_DEFECT -> R.string.structured_category_product_defect
            TicketCategory.ACCOUNT -> R.string.structured_category_account
            TicketCategory.OTHER -> R.string.structured_category_other
        }

@get:StringRes
private val TicketPriority.labelRes: Int
    get() =
        when (this) {
            TicketPriority.LOW -> R.string.structured_priority_low
            TicketPriority.MEDIUM -> R.string.structured_priority_medium
            TicketPriority.HIGH -> R.string.structured_priority_high
            TicketPriority.URGENT -> R.string.structured_priority_urgent
        }

@get:StringRes
private val TicketSentiment.labelRes: Int
    get() =
        when (this) {
            TicketSentiment.POSITIVE -> R.string.structured_sentiment_positive
            TicketSentiment.NEUTRAL -> R.string.structured_sentiment_neutral
            TicketSentiment.NEGATIVE -> R.string.structured_sentiment_negative
        }
