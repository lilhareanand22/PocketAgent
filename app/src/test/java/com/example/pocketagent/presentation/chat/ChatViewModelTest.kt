package com.example.pocketagent.presentation.chat

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.SendChatMessageUseCase
import com.example.pocketagent.domain.usecase.StreamChatMessageUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * One-shot ViewModel behaviour from specs/ai-chat and specs/ai-error-handling (toggle off). The use cases are mocks;
 * [MainDispatcherRule] queues `viewModelScope` work, so each test chooses when a reply arrives.
 */
class ChatViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val sendChatMessage = mockk<SendChatMessageUseCase>()
    private val isAiConfigured = mockk<IsAiConfiguredUseCase>()
    private val streamChatMessage = mockk<StreamChatMessageUseCase>()

    private val question = ChatMessage(ChatRole.USER, "What is an LLM?")
    private val reply = ChatMessage(ChatRole.ASSISTANT, "A large language model.")

    init {
        every { isAiConfigured() } returns true
        coEvery { sendChatMessage(any()) } returns AiResult.Success(reply)
    }

    // These are the Phase 2 one-shot tests, so the "Stream replies" toggle is switched off.
    // ChatViewModelStreamingTest covers the streaming default.
    private fun viewModel(): ChatViewModel {
        val viewModel = ChatViewModel(sendChatMessage, streamChatMessage, isAiConfigured)
        viewModel.setStreamingEnabled(false)
        return viewModel
    }

    private fun ChatViewModel.send(text: String) {
        onInputChange(text)
        sendMessage()
    }

    private val ChatViewModel.state get() = uiState.value

    @Test
    fun `starts empty and configured`() {
        val state = viewModel().state

        assertEquals(emptyList<ChatMessage>(), state.history)
        assertEquals("", state.input)
        assertFalse(state.isSending)
        assertNull(state.error)
        assertTrue(state.isConfigured)
    }

    @Test
    fun `a missing key is reflected in the state`() {
        every { isAiConfigured() } returns false

        assertFalse(viewModel().state.isConfigured)
    }

    @Test
    fun `input change updates the state`() {
        val viewModel = viewModel()

        viewModel.onInputChange("Show me all products")

        assertEquals("Show me all products", viewModel.state.input)
    }

    @Test
    fun `a successful exchange shows the question and then the reply`() =
        runTest {
            val viewModel = viewModel()

            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            assertEquals(listOf(question, reply), viewModel.state.history)
            assertFalse(viewModel.state.isSending)
            coVerify(exactly = 1) { sendChatMessage(listOf(question)) }
        }

    @Test
    fun `input is cleared and sending starts before the reply arrives`() =
        runTest {
            val viewModel = viewModel()

            viewModel.send("What is an LLM?")

            // The request coroutine is queued but has not run yet.
            assertEquals("", viewModel.state.input)
            assertEquals(listOf(question), viewModel.state.history)
            assertTrue(viewModel.state.isSending)
            assertFalse("Send is disabled while a reply is pending", viewModel.state.canSend)
        }

    @Test
    fun `a follow-up sends the whole history`() =
        runTest {
            val viewModel = viewModel()
            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            viewModel.send("Give an example.")
            advanceUntilIdle()

            coVerify { sendChatMessage(listOf(question, reply, ChatMessage(ChatRole.USER, "Give an example."))) }
        }

    @Test
    fun `a failure sets the error and keeps the user message`() =
        runTest {
            coEvery { sendChatMessage(any()) } returns AiResult.Failure(AiError.Timeout)
            val viewModel = viewModel()

            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            assertEquals(AiError.Timeout, viewModel.state.error)
            assertEquals(listOf(question), viewModel.state.history)
            assertFalse(viewModel.state.isSending)
        }

    @Test
    fun `retry resends the same history without duplicating the user message`() =
        runTest {
            coEvery { sendChatMessage(any()) } returnsMany
                listOf(AiResult.Failure(AiError.Timeout), AiResult.Success(reply))
            val viewModel = viewModel()
            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            viewModel.retry()
            advanceUntilIdle()

            assertEquals(listOf(question, reply), viewModel.state.history)
            assertNull(viewModel.state.error)
            coVerify(exactly = 2) { sendChatMessage(listOf(question)) }
        }

    @Test
    fun `clear during a pending request drops the late reply`() =
        runTest {
            coEvery { sendChatMessage(any()) } coAnswers {
                delay(10_000)
                AiResult.Success(reply)
            }
            val viewModel = viewModel()
            viewModel.send("What is an LLM?")
            runCurrent() // The request starts and suspends in delay().

            viewModel.clearConversation()
            advanceUntilIdle() // Past the point where the reply would have arrived.

            assertEquals(emptyList<ChatMessage>(), viewModel.state.history)
            assertFalse(viewModel.state.isSending)
            assertNull(viewModel.state.error)
        }

    @Test
    fun `clear after an exchange starts a fresh history`() =
        runTest {
            val viewModel = viewModel()
            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            viewModel.clearConversation()
            viewModel.send("Hello")
            advanceUntilIdle()

            coVerify { sendChatMessage(listOf(ChatMessage(ChatRole.USER, "Hello"))) }
        }

    @Test
    fun `blank input does not call the use case`() =
        runTest {
            val viewModel = viewModel()

            viewModel.send("   ")
            advanceUntilIdle()

            assertFalse(viewModel.state.canSend)
            assertEquals(emptyList<ChatMessage>(), viewModel.state.history)
            coVerify(exactly = 0) { sendChatMessage(any()) }
        }

    @Test
    fun `dismiss removes the error and keeps the conversation`() =
        runTest {
            coEvery { sendChatMessage(any()) } returns AiResult.Failure(AiError.RateLimited)
            val viewModel = viewModel()
            viewModel.send("What is an LLM?")
            advanceUntilIdle()

            viewModel.dismissError()

            assertNull(viewModel.state.error)
            assertEquals(listOf(question), viewModel.state.history)
        }
}
