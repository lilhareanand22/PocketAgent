package com.example.pocketagent.presentation.evaluation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.evaluation.EvalEvent
import com.example.pocketagent.domain.evaluation.RunGuardEvalUseCase
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * The Eval Lab (Phase 7, design D6). It collects [RunGuardEvalUseCase]'s events into the state, so
 * results fill in case by case. The ViewModel lives as long as the tab's back-stack entry, so a
 * running suite keeps going on another tab, and results are never saved.
 */
@HiltViewModel
class EvaluationViewModel
    @Inject
    constructor(
        private val runEval: RunGuardEvalUseCase,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow(EvaluationUiState(isConfigured = isAiConfigured()))
        val uiState: StateFlow<EvaluationUiState> = mutableUiState.asStateFlow()

        private var runJob: Job? = null

        /** Clears the previous results and runs every case in order. */
        fun runSuite() {
            val state = uiState.value
            if (!state.canRun) return
            val first = RunningCase(index = 0, run = 1, plannedRuns = 1)
            mutableUiState.update { it.copy(results = emptyMap(), running = first) }
            runJob =
                viewModelScope.launch {
                    runEval(state.cases).collect { event -> onEvent(event) }
                }
        }

        /** Cancels the run, including a pending judge request; finished results stay. */
        fun stop() {
            runJob?.cancel()
            runJob = null
            mutableUiState.update { it.copy(running = null) }
        }

        private fun onEvent(event: EvalEvent) {
            mutableUiState.update { state ->
                when (event) {
                    is EvalEvent.CaseStarted -> {
                        state.copy(running = RunningCase(event.index, event.run, event.plannedRuns))
                    }

                    is EvalEvent.CaseFinished -> {
                        state.copy(results = state.results + (state.cases[event.index].id to event.result))
                    }

                    EvalEvent.SuiteFinished -> {
                        state.copy(running = null)
                    }
                }
            }
        }
    }
