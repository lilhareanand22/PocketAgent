package com.example.pocketagent.presentation.agent

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.presentation.components.PlaceholderContent
import com.example.pocketagent.presentation.theme.PocketAgentTheme

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun AgentScreen(
    modifier: Modifier = Modifier,
    viewModel: AgentViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    AgentScreen(uiState = uiState, modifier = modifier)
}

/** Stateless UI: draws [uiState] only, so previews and tests need no ViewModel (design D5). */
@Composable
fun AgentScreen(
    uiState: AgentUiState,
    modifier: Modifier = Modifier,
) {
    PlaceholderContent(
        title = stringResource(uiState.titleRes),
        description = stringResource(uiState.descriptionRes),
        phase = uiState.phase,
        modifier = modifier,
    )
}

@Preview(showBackground = true)
@Composable
private fun AgentScreenPreview() {
    PocketAgentTheme { AgentScreen(uiState = AgentUiState()) }
}
