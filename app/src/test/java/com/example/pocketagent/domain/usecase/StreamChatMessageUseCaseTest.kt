package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatPrompts
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.repository.AIRepository
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamChatMessageUseCaseTest {
    private val repository = mockk<AIRepository>()
    private val streamChatMessage = StreamChatMessageUseCase(repository)

    private val events = listOf(ChatStreamEvent.TextDelta("Hi"), ChatStreamEvent.Finished(FinishReason.STOP))
    private val sent = slot<List<ChatMessage>>()

    init {
        every { repository.streamCompletion(capture(sent)) } returns flowOf(*events.toTypedArray())
    }

    private fun user(text: String) = ChatMessage(ChatRole.USER, text)

    private fun assistant(text: String) = ChatMessage(ChatRole.ASSISTANT, text)

    private val system = ChatMessage(ChatRole.SYSTEM, ChatPrompts.SYSTEM)

    @Test
    fun `streams the repository events for the system message plus the history`() =
        runTest {
            val history = listOf(user("What is an LLM?"), assistant("A model."), user("Example?"))

            val result = streamChatMessage(history).toList()

            assertEquals(events, result)
            assertEquals(listOf(system) + history, sent.captured)
        }

    @Test
    fun `a stopped partial reply is sent as an earlier assistant message`() =
        runTest {
            val history = listOf(user("Write a story"), assistant("Once upon a"), user("Continue"))

            streamChatMessage(history).toList()

            assertEquals(listOf(system) + history, sent.captured)
        }

    @Test
    fun `an empty history fails without calling the repository`() = assertRejected(emptyList())

    @Test
    fun `a blank prompt fails without calling the repository`() = assertRejected(listOf(user("  ")))

    @Test
    fun `a history ending with a reply fails without calling the repository`() {
        assertRejected(listOf(user("Hi"), assistant("Hello")))
    }

    private fun assertRejected(history: List<ChatMessage>) =
        runTest {
            val result = streamChatMessage(history).toList()

            val failed = result.single() as ChatStreamEvent.Failed
            assertTrue(failed.error is AiError.InvalidResponse)
            verify(exactly = 0) { repository.streamCompletion(any()) }
        }
}
