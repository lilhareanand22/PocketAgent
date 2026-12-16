package com.example.pocketagent.presentation.chat

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.SendChatMessageUseCase
import com.example.pocketagent.domain.usecase.StreamChatMessageUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceTimeBy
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
 * Streaming behaviour from specs/ai-chat-streaming. The stream use case returns fake flows with
 * `delay()`s between events; with [MainDispatcherRule] the test moves virtual time to choose
 * exactly which events have arrived when it looks at the state.
 */
class ChatViewModelStreamingTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val sendChatMessage = mockk<SendChatMessageUseCase>()
    private val streamChatMessage = mockk<StreamChatMessageUseCase>()
    private val isAiConfigured = mockk<IsAiConfiguredUseCase>()

    private val question = ChatMessage(ChatRole.USER, "Tell me a story")

    init {
        every { isAiConfigured() } returns true
    }

    private fun viewModel() = ChatViewModel(sendChatMessage, streamChatMessage, isAiConfigured)

    private val ChatViewModel.state get() = uiState.value

    private val ChatViewModel.last get() = state.messages.last()

    private fun ChatViewModel.send(text: String) {
        onInputChange(text)
        sendMessage()
    }

    /** "Once" at 100 ms, " upon" at 200 ms, then [end] at 300 ms. */
    private fun story(end: ChatStreamEvent = ChatStreamEvent.Finished(FinishReason.STOP)): Flow<ChatStreamEvent> =
        flow {
            delay(100)
            emit(ChatStreamEvent.TextDelta("Once"))
            delay(100)
            emit(ChatStreamEvent.TextDelta(" upon"))
            delay(100)
            emit(end)
        }

    @Test
    fun `streaming is on by default`() {
        assertTrue(viewModel().state.isStreamingEnabled)
    }

    @Test
    fun `the reply grows in one item and completes`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")

            runCurrent()
            assertTrue("thinking: no reply item before the first text", viewModel.state.history == listOf(question))
            assertFalse(viewModel.state.isStreamingReply)

            advanceTimeBy(150)
            assertEquals(ChatItem(ChatMessage(ChatRole.ASSISTANT, "Once"), ReplyStatus.STREAMING), viewModel.last)
            assertTrue(viewModel.state.isStreamingReply)
            assertTrue(viewModel.state.canStop)

            advanceTimeBy(100)
            assertEquals("Once upon", viewModel.last.message.content)
            assertEquals(2, viewModel.state.messages.size)

            advanceUntilIdle()
            assertEquals(ReplyStatus.COMPLETE, viewModel.last.status)
            assertFalse(viewModel.state.isSending)
            verify(exactly = 1) { streamChatMessage(listOf(question)) }
            coVerify(exactly = 0) { sendChatMessage(any()) }
        }

    @Test
    fun `a length finish marks the reply incomplete`() =
        runTest {
            every { streamChatMessage(any()) } returns story(ChatStreamEvent.Finished(FinishReason.LENGTH))
            val viewModel = viewModel()

            viewModel.send("Tell me a story")
            advanceUntilIdle()

            assertEquals(ChatItem(ChatMessage(ChatRole.ASSISTANT, "Once upon"), ReplyStatus.INCOMPLETE), viewModel.last)
            assertNull(viewModel.state.error)
        }

    @Test
    fun `stop after some text keeps it as stopped`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            advanceTimeBy(150)

            viewModel.stopReply()
            advanceUntilIdle() // " upon" would have arrived by now if the stream were still running.

            assertEquals(ChatItem(ChatMessage(ChatRole.ASSISTANT, "Once"), ReplyStatus.STOPPED), viewModel.last)
            assertFalse(viewModel.state.isSending)
            assertNull(viewModel.state.error)
        }

    @Test
    fun `stop before any text adds nothing and shows no error`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            runCurrent()

            viewModel.stopReply()
            advanceUntilIdle()

            assertEquals(listOf(question), viewModel.state.history)
            assertFalse(viewModel.state.isSending)
            assertNull(viewModel.state.error)
        }

    @Test
    fun `a follow-up sends the stopped text as history`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            advanceTimeBy(150)
            viewModel.stopReply()

            viewModel.send("Continue")
            advanceUntilIdle()

            verify {
                streamChatMessage(
                    listOf(question, ChatMessage(ChatRole.ASSISTANT, "Once"), ChatMessage(ChatRole.USER, "Continue")),
                )
            }
        }

    @Test
    fun `an interruption keeps the partial text with the error`() =
        runTest {
            every { streamChatMessage(any()) } returns story(ChatStreamEvent.Failed(AiError.NoNetwork))
            val viewModel = viewModel()

            viewModel.send("Tell me a story")
            advanceUntilIdle()

            val partial = ChatItem(ChatMessage(ChatRole.ASSISTANT, "Once upon"), ReplyStatus.INTERRUPTED)
            assertEquals(partial, viewModel.last)
            assertEquals(AiError.NoNetwork, viewModel.state.error)
            assertFalse(viewModel.state.isSending)
        }

    @Test
    fun `retry removes the partial text and the user message appears once`() =
        runTest {
            every { streamChatMessage(any()) } returnsMany
                listOf(story(ChatStreamEvent.Failed(AiError.NoNetwork)), story())
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            advanceUntilIdle()

            viewModel.retry()
            runCurrent()
            assertEquals("partial text gone while the new reply starts", listOf(question), viewModel.state.history)
            advanceUntilIdle()

            assertEquals(
                listOf(ChatItem(question), ChatItem(ChatMessage(ChatRole.ASSISTANT, "Once upon"))),
                viewModel.state.messages,
            )
            assertNull(viewModel.state.error)
            verify(exactly = 2) { streamChatMessage(listOf(question)) }
        }

    @Test
    fun `a failure before any text adds no reply`() =
        runTest {
            every { streamChatMessage(any()) } returns flowOf(ChatStreamEvent.Failed(AiError.InvalidApiKey))
            val viewModel = viewModel()

            viewModel.send("Tell me a story")
            advanceUntilIdle()

            assertEquals(listOf(question), viewModel.state.history)
            assertEquals(AiError.InvalidApiKey, viewModel.state.error)
        }

    @Test
    fun `clear while streaming drops later text`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            advanceTimeBy(150)

            viewModel.clearConversation()
            advanceUntilIdle()

            assertEquals(emptyList<ChatItem>(), viewModel.state.messages)
            assertFalse(viewModel.state.isSending)
        }

    @Test
    fun `the toggle cannot change while a reply is pending`() =
        runTest {
            every { streamChatMessage(any()) } returns story()
            val viewModel = viewModel()
            viewModel.send("Tell me a story")
            runCurrent()

            viewModel.setStreamingEnabled(false)

            assertTrue(viewModel.state.isStreamingEnabled)
            advanceUntilIdle()
            viewModel.setStreamingEnabled(false)
            assertFalse(viewModel.state.isStreamingEnabled)
        }

    @Test
    fun `with the toggle off the one-shot use case is used`() =
        runTest {
            coEvery { sendChatMessage(any()) } returns AiResult.Success(ChatMessage(ChatRole.ASSISTANT, "The end."))
            val viewModel = viewModel()
            viewModel.setStreamingEnabled(false)

            viewModel.send("Tell me a story")
            assertFalse("Stop is only for streamed replies", viewModel.state.canStop)
            advanceUntilIdle()

            assertEquals(ChatItem(ChatMessage(ChatRole.ASSISTANT, "The end.")), viewModel.last)
            verify(exactly = 0) { streamChatMessage(any()) }
        }
}
