package com.example.pocketagent.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.SendChatMessageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Owns the session's conversation (design D7). It lives as long as the Chat back-stack entry,
 * so history survives tab switches and rotation but not process death, and nothing is saved.
 *
 * It only talks to domain use cases; HTTP, JSON and the system prompt are below it.
 */
@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        private val sendChatMessage: SendChatMessageUseCase,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow(ChatUiState(isConfigured = isAiConfigured()))
        val uiState: StateFlow<ChatUiState> = mutableUiState.asStateFlow()

        /** The pending request, kept so Clear can cancel it. */
        private var requestJob: Job? = null

        fun onInputChange(text: String) {
            // update {} replaces the state atomically, which is safe even if two coroutines race.
            mutableUiState.update { it.copy(input = text) }
        }

        /** Adds the typed prompt to the conversation, empties the input and asks for a reply. */
        fun sendMessage() {
            val state = uiState.value
            if (!state.canSend) return
            val messages = state.messages + ChatMessage(ChatRole.USER, state.input.trim())
            mutableUiState.update { it.copy(messages = messages, input = "", error = null) }
            request(messages)
        }

        /**
         * Sends the same conversation again after a failure. The unanswered user message is
         * already the last one, so nothing is appended and it appears only once.
         */
        fun retry() {
            val state = uiState.value
            if (state.isSending || state.messages.lastOrNull()?.role != ChatRole.USER) return
            mutableUiState.update { it.copy(error = null) }
            request(state.messages)
        }

        /** Empties the conversation and cancels a pending request, so its late reply is never shown. */
        fun clearConversation() {
            requestJob?.cancel()
            requestJob = null
            mutableUiState.update { it.copy(messages = emptyList(), error = null, isSending = false) }
        }

        fun dismissError() {
            mutableUiState.update { it.copy(error = null) }
        }

        private fun request(messages: List<ChatMessage>) {
            mutableUiState.update { it.copy(isSending = true) }
            requestJob =
                viewModelScope.launch {
                    // If Clear cancels this coroutine, the use case throws CancellationException
                    // and neither branch below runs: the late reply is dropped.
                    when (val result = sendChatMessage(messages)) {
                        is AiResult.Success -> {
                            mutableUiState.update { it.copy(messages = it.messages + result.value, isSending = false) }
                        }

                        is AiResult.Failure -> {
                            mutableUiState.update { it.copy(error = result.error, isSending = false) }
                        }
                    }
                }
        }
    }
