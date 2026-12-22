package com.example.pocketagent.presentation.structuredoutput

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.TriageTicketUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Owns the Structured tab's ticket, mode and last outcome (Phase 5, design D7). Like the other
 * tabs' ViewModels it lives as long as the tab's back-stack entry, so its state survives tab
 * switches and rotation, and nothing is saved.
 */
@HiltViewModel
class StructuredOutputViewModel
    @Inject
    constructor(
        private val triageTicket: TriageTicketUseCase,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow(StructuredOutputUiState(isConfigured = isAiConfigured()))
        val uiState: StateFlow<StructuredOutputUiState> = mutableUiState.asStateFlow()

        /** Typing, and tapping a sample ticket: both replace the ticket and send nothing. */
        fun onTicketChange(text: String) {
            mutableUiState.update { it.copy(ticket = text) }
        }

        /** Applies to the next Triage only; the shown outcome keeps the mode it came from. */
        fun onModeSelected(mode: OutputMode) {
            mutableUiState.update { it.copy(mode = mode) }
        }

        /** Sends the ticket in the selected mode. The ticket stays in the input. */
        fun triage() {
            val state = uiState.value
            if (!state.canTriage) return
            send(TriageRequest(ticket = state.ticket, mode = state.mode))
        }

        /** Resends the last request as it was, even if the mode has been changed since. */
        fun retry() {
            val state = uiState.value
            val request = state.lastRequest
            if (!state.canRetry || request == null) return
            send(request)
        }

        fun dismissError() {
            mutableUiState.update { it.copy(failure = null) }
        }

        private fun send(request: TriageRequest) {
            mutableUiState.update { it.copy(isRunning = true, failure = null, lastRequest = request) }
            viewModelScope.launch {
                val result = triageTicket(request.ticket, request.mode)
                mutableUiState.update { state ->
                    when (result) {
                        is AiResult.Success -> state.copy(isRunning = false, outcome = result.value)
                        is AiResult.Failure -> state.copy(isRunning = false, failure = result.error)
                    }
                }
            }
        }
    }
