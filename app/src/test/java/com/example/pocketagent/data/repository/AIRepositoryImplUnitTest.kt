package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.data.remote.openai.OpenAiApi
import com.example.pocketagent.data.remote.openai.OpenAiErrorMapper
import com.example.pocketagent.data.remote.openai.OpenAiStreamingClient
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** Repository rules that need no HTTP: a mocked [OpenAiApi] shows whether it was called at all. */
class AIRepositoryImplUnitTest {
    private val api = mockk<OpenAiApi>()
    private val streamingClient = mockk<OpenAiStreamingClient>()
    private val history = listOf(ChatMessage(ChatRole.USER, "Hi"))

    private fun repository(key: String) =
        AIRepositoryImpl(
            api = api,
            appConfig = AppConfig(openAiApiKey = key, openAiModel = "gpt-5-mini"),
            errorMapper = OpenAiErrorMapper(createJson()),
            streamingClient = streamingClient,
        )

    @Test
    fun `a blank key returns missing key without calling the api`() =
        runTest {
            val result = repository(key = "   ").complete(history)

            assertEquals(AiResult.Failure(AiError.MissingApiKey), result)
            coVerify(exactly = 0) { api.createChatCompletion(any()) }
        }

    @Test
    fun `an agent round with a blank key returns missing key without calling the api`() =
        runTest {
            val result = repository(key = "").completeWithTools(listOf(AgentMessage.User("Hi")), emptyList())

            assertEquals(AiResult.Failure(AiError.MissingApiKey), result)
            coVerify(exactly = 0) { api.createChatCompletion(any()) }
        }

    @Test
    fun `cancellation is rethrown, not turned into an error`() =
        runTest {
            coEvery { api.createChatCompletion(any()) } throws CancellationException("cleared")

            try {
                repository(key = "sk-test").complete(history)
                fail("CancellationException must propagate")
            } catch (e: CancellationException) {
                assertEquals("cleared", e.message)
            }
        }

    @Test
    fun `streaming with a blank key emits missing key without opening a stream`() =
        runTest {
            val events = repository(key = "").streamCompletion(history).toList()

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.MissingApiKey)), events)
            verify(exactly = 0) { streamingClient.stream(any()) }
        }

    @Test
    fun `is configured follows the key`() {
        assertTrue(repository(key = "sk-test").isConfigured())
        assertFalse(repository(key = "").isConfigured())
    }
}
