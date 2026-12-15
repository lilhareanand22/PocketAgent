package com.example.pocketagent.presentation.chat

import androidx.lifecycle.ViewModel
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import javax.inject.Inject

/**
 * Plain MVVM (design D1): the screen reads [uiState] and calls ordinary functions such as
 * [onInputChange]. Phase 2 injects the AI use cases here; this ViewModel never talks to
 * Retrofit directly.
 */
@HiltViewModel
class ChatViewModel
    @Inject
    constructor() : ViewModel() {
        private val mutableUiState = MutableStateFlow(ChatUiState())
        val uiState: StateFlow<ChatUiState> = mutableUiState.asStateFlow()

        fun onInputChange(text: String) {
            // update {} replaces the state atomically, which is safe even if two coroutines race.
            mutableUiState.update { it.copy(input = text) }
        }
    }
