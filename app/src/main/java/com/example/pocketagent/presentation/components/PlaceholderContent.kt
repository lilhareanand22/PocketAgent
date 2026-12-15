package com.example.pocketagent.presentation.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AssistChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.example.pocketagent.R
import com.example.pocketagent.presentation.theme.PocketAgentTheme

/**
 * Shared "not built yet" screen (spec: app-navigation, "Placeholder content"): a title,
 * one line on what the demo will teach, and the phase that will build it.
 * [extraContent] lets a screen add its own widgets below (Chat adds a text field).
 */
@Composable
fun PlaceholderContent(
    title: String,
    description: String,
    phase: Int,
    modifier: Modifier = Modifier,
    extraContent: @Composable ColumnScope.() -> Unit = {},
) {
    Column(
        modifier = modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(text = title, style = MaterialTheme.typography.headlineMedium)
        Text(
            text = description,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        AssistChip(
            onClick = {},
            enabled = false,
            label = { Text(stringResource(R.string.placeholder_coming_in_phase, phase)) },
        )
        extraContent()
    }
}

@Preview(showBackground = true)
@Composable
private fun PlaceholderContentPreview() {
    PocketAgentTheme {
        PlaceholderContent(
            title = "AI Agent",
            description = "Let the model call registered Kotlin tools.",
            phase = 4,
        )
    }
}
