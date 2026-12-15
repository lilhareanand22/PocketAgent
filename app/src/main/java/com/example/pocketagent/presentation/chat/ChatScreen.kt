package com.example.pocketagent.presentation.chat

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pocketagent.R
import com.example.pocketagent.presentation.components.PlaceholderContent
import com.example.pocketagent.presentation.theme.PocketAgentTheme

const val CHAT_INPUT_TAG = "chat_input"

/** Stateful entry point used by the NavHost: gets the ViewModel from Hilt and collects its state. */
@Composable
fun ChatScreen(
    modifier: Modifier = Modifier,
    viewModel: ChatViewModel = hiltViewModel(),
) {
    // collectAsStateWithLifecycle stops collecting while the app is in the background.
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    ChatScreen(uiState = uiState, onInputChange = viewModel::onInputChange, modifier = modifier)
}

/** Stateless UI: draws [uiState] and reports user actions upward (design D5). */
@Composable
fun ChatScreen(
    uiState: ChatUiState,
    onInputChange: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    PlaceholderContent(
        title = stringResource(uiState.titleRes),
        description = stringResource(uiState.descriptionRes),
        phase = uiState.phase,
        modifier = modifier,
    ) {
        OutlinedTextField(
            value = uiState.input,
            onValueChange = onInputChange,
            label = { Text(stringResource(R.string.chat_input_label)) },
            modifier = Modifier.fillMaxWidth().testTag(CHAT_INPUT_TAG),
        )
    }
}

@Preview(showBackground = true)
@Composable
private fun ChatScreenPreview() {
    PocketAgentTheme { ChatScreen(uiState = ChatUiState(input = "Hello"), onInputChange = {}) }
}
