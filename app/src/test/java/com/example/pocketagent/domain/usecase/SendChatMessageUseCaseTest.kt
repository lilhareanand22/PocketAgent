package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatPrompts
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.repository.AIRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SendChatMessageUseCaseTest {
    private val repository = mockk<AIRepository>()
    private val sendChatMessage = SendChatMessageUseCase(repository)

    private val reply = ChatMessage(ChatRole.ASSISTANT, "An LLM is a large language model.")
    private val sent = slot<List<ChatMessage>>()

    init {
        coEvery { repository.complete(capture(sent)) } returns AiResult.Success(reply)
    }

    private fun user(text: String) = ChatMessage(ChatRole.USER, text)

    private fun assistant(text: String) = ChatMessage(ChatRole.ASSISTANT, text)

    private fun assertRejected(history: List<ChatMessage>) =
        runTest {
            val result = sendChatMessage(history)

            assertTrue(result is AiResult.Failure && result.error is AiError.InvalidResponse)
            coVerify(exactly = 0) { repository.complete(any()) }
        }

    @Test
    fun `sends the system message first, then the prompt, and returns the reply`() =
        runTest {
            val result = sendChatMessage(listOf(user("What is an LLM?")))

            assertEquals(AiResult.Success(reply), result)
            assertEquals(
                listOf(ChatMessage(ChatRole.SYSTEM, ChatPrompts.SYSTEM), user("What is an LLM?")),
                sent.captured,
            )
        }

    @Test
    fun `a follow-up sends the system message and the whole history in order`() =
        runTest {
            val history =
                listOf(
                    user("What is an LLM?"),
                    assistant("A large language model."),
                    user("Give an example."),
                )

            sendChatMessage(history)

            assertEquals(listOf(ChatMessage(ChatRole.SYSTEM, ChatPrompts.SYSTEM)) + history, sent.captured)
        }

    @Test
    fun `a failure from the repository is returned unchanged`() =
        runTest {
            coEvery { repository.complete(any()) } returns AiResult.Failure(AiError.Timeout)

            assertEquals(AiResult.Failure(AiError.Timeout), sendChatMessage(listOf(user("Hi"))))
        }

    @Test
    fun `an empty history is rejected without calling the repository`() = assertRejected(emptyList())

    @Test
    fun `a blank last user message is rejected without calling the repository`() = assertRejected(listOf(user("   ")))

    @Test
    fun `a history that ends with an assistant message is rejected without calling the repository`() =
        assertRejected(listOf(user("Hi"), assistant("Hello!")))

    @Test
    fun `is configured reflects the repository`() {
        every { repository.isConfigured() } returns true
        assertTrue(IsAiConfiguredUseCase(repository)())

        every { repository.isConfigured() } returns false
        assertFalse(IsAiConfiguredUseCase(repository)())
    }
}
