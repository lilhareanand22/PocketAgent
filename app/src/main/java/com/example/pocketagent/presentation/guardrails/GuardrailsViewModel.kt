package com.example.pocketagent.presentation.guardrails

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.agent.ToolRegistry
import com.example.pocketagent.domain.guardrails.InputGuardPipeline
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The Guardrails inspector (Phase 6, design D8). It runs the same [InputGuardPipeline] the Agent
 * runs, but only to show each layer's result: nothing is sent to the agent. Like the other tabs,
 * its state lives as long as the tab's back-stack entry and is never saved.
 */
@HiltViewModel
class GuardrailsViewModel
    @Inject
    constructor(
        private val pipeline: InputGuardPipeline,
        registry: ToolRegistry,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState =
            MutableStateFlow(GuardrailsUiState(isConfigured = isAiConfigured(), policies = registry.policies))
        val uiState: StateFlow<GuardrailsUiState> = mutableUiState.asStateFlow()

        /** Also used by the example chips: an example replaces the input and checks nothing. */
        fun onInputChange(text: String) {
            mutableUiState.update { it.copy(input = text) }
        }

        /** Checks the trimmed input; the text stays in the input. */
        fun check() {
            val state = uiState.value
            if (!state.canCheck) return
            run(state.input.trim())
        }

        /** Checks the last question again after the judge gave no verdict. */
        fun retry() {
            val state = uiState.value
            val question = state.lastChecked
            if (!state.canRetry || question == null) return
            run(question)
        }

        private fun run(question: String) {
            mutableUiState.update { it.copy(isChecking = true, lastChecked = question) }
            viewModelScope.launch {
                val report = pipeline.check(question)
                mutableUiState.update { it.copy(isChecking = false, report = report) }
            }
        }
    }
