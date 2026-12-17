package com.example.pocketagent.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.domain.model.AiError

/*
 * Cards shared by the Chat and Agent screens (Phase 4, design D8): the missing-key banner and
 * the error card. Each screen passes its own test tag through [Modifier].
 */

/** Outer padding of the banner and error cards. */
private val CardPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)

/** Explains that no OpenAI key is configured and where to add it (spec ai-chat, "Missing API key state"). */
@Composable
fun MissingKeyBanner(modifier: Modifier = Modifier) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = modifier.fillMaxWidth().padding(CardPadding),
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.chat_missing_key_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(R.string.chat_missing_key_body), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

/** The plain-language card for [error], with Retry when retrying can help (spec ai-error-handling). */
@Composable
fun AiErrorCard(
    error: AiError,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val message =
        if (error is AiError.Server) {
            stringResource(error.messageRes(), error.code)
        } else {
            stringResource(error.messageRes())
        }
    ErrorCard(
        message = message,
        // The provider's own short message, for example "The model ... does not exist".
        detail = (error as? AiError.InvalidResponse)?.detail,
        canRetry = error.canRetry,
        onRetry = onRetry,
        onDismiss = onDismiss,
        modifier = modifier,
    )
}

/** An error [message] with an optional [detail] line, Dismiss, and Retry when [canRetry]. */
@Composable
fun ErrorCard(
    message: String,
    detail: String?,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = modifier.fillMaxWidth().padding(CardPadding),
    ) {
        Column(modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 8.dp)) {
            Text(message, style = MaterialTheme.typography.bodyMedium)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall)
            Row(modifier = Modifier.align(Alignment.End)) {
                TextButton(onClick = onDismiss) { Text(stringResource(R.string.chat_dismiss)) }
                if (canRetry) TextButton(onClick = onRetry) { Text(stringResource(R.string.chat_retry)) }
            }
        }
    }
}
