package com.example.pocketagent.presentation.agent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.RunAgentUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Owns the session's agent conversation (Phase 4, design D8). Like Chat's ViewModel it lives as
 * long as the tab's back-stack entry, so turns survive tab switches and rotation, and nothing is
 * saved. It folds the loop's [AgentEvent]s into the last turn as they arrive.
 */
@HiltViewModel
class AgentViewModel
    @Inject
    constructor(
        private val runAgent: RunAgentUseCase,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow(AgentUiState(isConfigured = isAiConfigured()))
        val uiState: StateFlow<AgentUiState> = mutableUiState.asStateFlow()

        /** The run in progress, kept so Clear can cancel it. */
        private var runJob: Job? = null

        fun onInputChange(text: String) {
            mutableUiState.update { it.copy(input = text) }
        }

        /** Adds the typed question as a new turn, empties the input and starts a run. */
        fun send() {
            val state = uiState.value
            if (!state.canSend) return
            val turns = state.turns + AgentTurn(question = state.input.trim())
            mutableUiState.update { it.copy(turns = turns, input = "", failure = null) }
            run()
        }

        /** Runs the unanswered last question again from its first request, without its old steps. */
        fun retry() {
            if (!uiState.value.canRetry) return
            mutableUiState.update { state ->
                state.copy(turns = state.turns.updateLast { it.copy(steps = emptyList()) }, failure = null)
            }
            run()
        }

        fun dismissError() {
            mutableUiState.update { it.copy(failure = null) }
        }

        /** Empties the conversation and cancels a run in progress, so none of its results land. */
        fun clear() {
            runJob?.cancel()
            runJob = null
            mutableUiState.update { it.copy(turns = emptyList(), progress = null, failure = null) }
        }

        private fun run() {
            val history: List<AgentMessage> = uiState.value.history
            mutableUiState.update { it.copy(progress = AgentProgress.Thinking) }
            runJob =
                viewModelScope.launch {
                    // Clear cancels this coroutine: the pending request or tool stops with
                    // CancellationException, and no later event is collected.
                    runAgent(history).collect { event -> mutableUiState.update { it.on(event) } }
                }
        }
    }

/** The state after [event]; steps and the answer always belong to the last turn. */
private fun AgentUiState.on(event: AgentEvent): AgentUiState =
    when (event) {
        AgentEvent.Thinking -> copy(progress = AgentProgress.Thinking)
        is AgentEvent.ToolStarted -> copy(progress = AgentProgress.RunningTool(event.call.name))
        is AgentEvent.ToolFinished -> copy(turns = turns.updateLast { it.copy(steps = it.steps + event.step) })
        is AgentEvent.Answered -> copy(turns = turns.updateLast { it.copy(answer = event.text) }, progress = null)
        is AgentEvent.Failed -> copy(failure = event.failure, progress = null)
    }

private fun List<AgentTurn>.updateLast(change: (AgentTurn) -> AgentTurn): List<AgentTurn> =
    if (isEmpty()) this else dropLast(1) + change(last())
