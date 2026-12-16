package com.example.pocketagent.presentation.chat

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.SendChatMessageUseCase
import com.example.pocketagent.domain.usecase.StreamChatMessageUseCase
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/**
 * Owns the session's conversation (Phase 2 design D7, Phase 3 design D8). It lives as long as
 * the Chat back-stack entry, so history and the streaming toggle survive tab switches and
 * rotation but not process death, and nothing is saved.
 *
 * It only talks to domain use cases; HTTP, JSON, SSE and the system prompt are below it.
 */
@HiltViewModel
class ChatViewModel
    @Inject
    constructor(
        private val sendChatMessage: SendChatMessageUseCase,
        private val streamChatMessage: StreamChatMessageUseCase,
        isAiConfigured: IsAiConfiguredUseCase,
    ) : ViewModel() {
        private val mutableUiState = MutableStateFlow(ChatUiState(isConfigured = isAiConfigured()))
        val uiState: StateFlow<ChatUiState> = mutableUiState.asStateFlow()

        /** The pending request, kept so Stop and Clear can cancel it. */
        private var requestJob: Job? = null

        fun onInputChange(text: String) {
            // update {} replaces the state atomically, which is safe even if two coroutines race.
            mutableUiState.update { it.copy(input = text) }
        }

        /** Switches between streamed and one-shot replies; ignored while a reply is pending. */
        fun setStreamingEnabled(enabled: Boolean) {
            mutableUiState.update { if (it.isSending) it else it.copy(isStreamingEnabled = enabled) }
        }

        /** Adds the typed prompt to the conversation, empties the input and asks for a reply. */
        fun sendMessage() {
            val state = uiState.value
            if (!state.canSend) return
            val messages = state.messages + ChatItem(ChatMessage(ChatRole.USER, state.input.trim()))
            mutableUiState.update { it.copy(messages = messages, input = "", error = null) }
            request(messages.map { it.message })
        }

        /**
         * Asks again after a failure. An interrupted partial reply is removed first, so the last
         * message is the unanswered user prompt again; nothing is appended, so it appears once.
         */
        fun retry() {
            val state = uiState.value
            if (state.isSending) return
            val messages = state.messages.filterNot { it.status == ReplyStatus.INTERRUPTED }
            if (messages.lastOrNull()?.message?.role != ChatRole.USER) return
            mutableUiState.update { it.copy(messages = messages, error = null) }
            request(messages.map { it.message })
        }

        /**
         * Ends a streaming reply and keeps the text received so far, marked as stopped. With no
         * text yet, nothing is added and no error is shown.
         */
        fun stopReply() {
            if (!uiState.value.canStop) return
            requestJob?.cancel()
            requestJob = null
            mutableUiState.update { state ->
                state.copy(messages = state.messages.withLastStreaming(ReplyStatus.STOPPED), isSending = false)
            }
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

        private fun request(history: List<ChatMessage>) {
            val streaming = uiState.value.isStreamingEnabled
            mutableUiState.update { it.copy(isSending = true) }
            requestJob =
                viewModelScope.launch {
                    // If Stop or Clear cancels this coroutine, the use case throws (one-shot) or the
                    // flow stops (streaming) with CancellationException, so no late text lands.
                    if (streaming) streamReply(history) else completeReply(history)
                }
        }

        /** Phase 2: the whole reply at once. */
        private suspend fun completeReply(history: List<ChatMessage>) {
            when (val result = sendChatMessage(history)) {
                is AiResult.Success -> {
                    mutableUiState.update {
                        it.copy(messages = it.messages + ChatItem(result.value), isSending = false)
                    }
                }

                is AiResult.Failure -> {
                    mutableUiState.update { it.copy(error = result.error, isSending = false) }
                }
            }
        }

        /** Phase 3: the reply grows in one STREAMING item as deltas arrive. */
        private suspend fun streamReply(history: List<ChatMessage>) {
            streamChatMessage(history).collect { event ->
                when (event) {
                    is ChatStreamEvent.TextDelta -> {
                        mutableUiState.update { it.copy(messages = it.messages.appendDelta(event.text)) }
                    }

                    is ChatStreamEvent.Finished -> {
                        val status =
                            if (event.reason == FinishReason.LENGTH) ReplyStatus.INCOMPLETE else ReplyStatus.COMPLETE
                        mutableUiState.update {
                            it.copy(messages = it.messages.withLastStreaming(status), isSending = false)
                        }
                    }

                    is ChatStreamEvent.Failed -> {
                        // Text that already arrived stays visible, marked as interrupted.
                        mutableUiState.update {
                            it.copy(
                                messages = it.messages.withLastStreaming(ReplyStatus.INTERRUPTED),
                                error = event.error,
                                isSending = false,
                            )
                        }
                    }
                }
            }
        }
    }

/** Appends [text] to the streaming reply, or starts one with the first delta. */
private fun List<ChatItem>.appendDelta(text: String): List<ChatItem> {
    val last = lastOrNull()
    return if (last?.status == ReplyStatus.STREAMING) {
        dropLast(1) + last.copy(message = last.message.copy(content = last.message.content + text))
    } else {
        this + ChatItem(ChatMessage(ChatRole.ASSISTANT, text), ReplyStatus.STREAMING)
    }
}

/** Gives the streaming reply its final [status]; a list without one is unchanged. */
private fun List<ChatItem>.withLastStreaming(status: ReplyStatus): List<ChatItem> {
    val last = lastOrNull()
    return if (last?.status == ReplyStatus.STREAMING) dropLast(1) + last.copy(status = status) else this
}
