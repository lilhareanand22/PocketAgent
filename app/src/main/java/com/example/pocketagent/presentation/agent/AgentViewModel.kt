package com.example.pocketagent.presentation.agent

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.agent.ToolApprover
import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.RunAgentUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CompletableDeferred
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
 *
 * Phase 6 (design D7): it is also the run's [ToolApprover]. A sensitive call parks the run on a
 * [CompletableDeferred] until [approve] or [deny]; the deferred lives here, so a pending
 * confirmation survives tab switches, and Clear cancels it with the run.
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

        /** Completed by [approve] or [deny] while a sensitive call waits. */
        private var confirmation: CompletableDeferred<Boolean>? = null

        private val approver =
            ToolApprover { call ->
                val decision = CompletableDeferred<Boolean>()
                confirmation = decision
                mutableUiState.update { it.copy(pendingConfirmation = call, progress = null) }
                try {
                    decision.await()
                } finally {
                    // Also on Clear: the wait is cancelled and the card goes away.
                    confirmation = null
                    mutableUiState.update { it.copy(pendingConfirmation = null) }
                }
            }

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

        /** Runs the unanswered last question again from its guard check, without its old steps. */
        fun retry() {
            if (!uiState.value.canRetry) return
            mutableUiState.update { state ->
                val fresh = state.turns.updateLast { it.copy(steps = emptyList(), guard = null) }
                state.copy(turns = fresh, failure = null)
            }
            run()
        }

        /** Lets the waiting sensitive call run. */
        fun approve() {
            confirmation?.complete(true)
        }

        /** Refuses the waiting sensitive call; the model is told the user denied it. */
        fun deny() {
            confirmation?.complete(false)
        }

        fun dismissError() {
            mutableUiState.update { it.copy(failure = null) }
        }

        /** Empties the conversation and cancels a run in progress, so none of its results land. */
        fun clear() {
            runJob?.cancel()
            runJob = null
            confirmation = null
            mutableUiState.update {
                it.copy(turns = emptyList(), progress = null, pendingConfirmation = null, failure = null)
            }
        }

        private fun run() {
            val history: List<AgentMessage> = uiState.value.history
            mutableUiState.update { it.copy(progress = AgentProgress.Checking) }
            runJob =
                viewModelScope.launch {
                    // Clear cancels this coroutine: the pending check, request, wait or tool stops
                    // with CancellationException, and no later event is collected.
                    runAgent(history, approver).collect { event -> mutableUiState.update { it.on(event) } }
                }
        }
    }

/** The state after [event]; the guard result, steps and the answer always belong to the last turn. */
private fun AgentUiState.on(event: AgentEvent): AgentUiState =
    when (event) {
        AgentEvent.Checking -> copy(progress = AgentProgress.Checking)

        is AgentEvent.GuardChecked -> copy(turns = turns.updateLast { it.copy(guard = event.report) })

        // The approver shows the card; these two only mark the wait in the event stream.
        is AgentEvent.AwaitingConfirmation, is AgentEvent.ConfirmationResolved -> this

        AgentEvent.Thinking -> copy(progress = AgentProgress.Thinking)

        is AgentEvent.ToolStarted -> copy(progress = AgentProgress.RunningTool(event.call.name))

        is AgentEvent.ToolFinished -> copy(turns = turns.updateLast { it.copy(steps = it.steps + event.step) })

        is AgentEvent.Answered -> copy(turns = turns.updateLast { it.copy(answer = event.text) }, progress = null)

        // A blocked question shows its card in the turn, not as an error at the bottom.
        is AgentEvent.Failed -> copy(failure = event.failure.takeUnless { it is AgentFailure.Blocked }, progress = null)
    }

private fun List<AgentTurn>.updateLast(change: (AgentTurn) -> AgentTurn): List<AgentTurn> =
    if (isEmpty()) this else dropLast(1) + change(last())
