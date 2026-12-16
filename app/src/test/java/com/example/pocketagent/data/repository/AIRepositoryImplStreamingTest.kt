package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.core.network.NetworkTimeouts
import com.example.pocketagent.core.network.OpenAiAuthInterceptor
import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createOpenAiOkHttpClient
import com.example.pocketagent.core.network.createOpenAiStreamingOkHttpClient
import com.example.pocketagent.data.remote.openai.OpenAiErrorMapper
import com.example.pocketagent.data.remote.openai.OpenAiStreamingClient
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.ChatStreamEvent
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.TokenUsage
import com.example.pocketagent.testutil.SseTestData
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import okhttp3.sse.EventSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * `streamCompletion` end to end: the real streaming client, JSON and error mapping against a
 * MockWebServer that speaks SSE. Each test checks the exact list of domain events.
 */
class AIRepositoryImplStreamingTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()
    private val history =
        listOf(ChatMessage(ChatRole.SYSTEM, "You are PocketAgent."), ChatMessage(ChatRole.USER, "Hi"))

    private fun repository(
        baseUrl: String = server.url("/v1/").toString(),
        timeouts: NetworkTimeouts = NetworkTimeouts(),
    ): AIRepositoryImpl {
        val config = AppConfig(openAiApiKey = "sk-test", openAiModel = "gpt-5-mini", openAiBaseUrl = baseUrl)
        val openAi = createOpenAiOkHttpClient(createBaseOkHttpClient(timeouts), OpenAiAuthInterceptor(config), null)
        val factory = EventSources.createFactory(createOpenAiStreamingOkHttpClient(openAi))
        val streaming = OpenAiStreamingClient(factory, json, config)
        // The one-shot Retrofit API is not used by these tests.
        return AIRepositoryImpl(mockk(), config, OpenAiErrorMapper(json), streaming)
    }

    private suspend fun events(): List<ChatStreamEvent> = repository().streamCompletion(history).toList()

    private fun enqueueError(
        code: Int,
        body: String,
    ) {
        server.enqueue(
            MockResponse
                .Builder()
                .code(code)
                .addHeader("Content-Type", "application/json")
                .body(body)
                .build(),
        )
    }

    private fun errorBody(code: String?): String {
        val codeJson = if (code == null) "null" else "\"$code\""
        return """{"error":{"message":"Provider says no","type":"t","code":$codeJson}}"""
    }

    @Test
    fun `a streamed reply becomes deltas then finished with usage`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.reply("Hel", "lo")))

            assertEquals(
                listOf(
                    ChatStreamEvent.TextDelta("Hel"),
                    ChatStreamEvent.TextDelta("lo"),
                    ChatStreamEvent.Finished(FinishReason.STOP, TokenUsage(9, 3, 12)),
                ),
                events(),
            )
        }

    @Test
    fun `the request asks for a stream of the configured model`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.reply("Hi")))

            events()

            val body = server.takeRequest().body!!.utf8()
            assertTrue(body.contains(""""model":"gpt-5-mini""""))
            assertTrue(body.contains(""""stream":true"""))
            assertTrue(body.contains(""""max_completion_tokens":${AIRepositoryImpl.MAX_COMPLETION_TOKENS}"""))
            assertTrue(body.contains(""""role":"system""""))
        }

    @Test
    fun `a length finish is reported`() =
        runTest {
            server.enqueue(
                SseTestData.streamResponse(
                    SseTestData.textChunk("Long") + SseTestData.finishChunk("length") + SseTestData.DONE,
                ),
            )

            assertEquals(
                listOf(ChatStreamEvent.TextDelta("Long"), ChatStreamEvent.Finished(FinishReason.LENGTH, usage = null)),
                events(),
            )
        }

    @Test
    fun `401 before the stream is an invalid key`() =
        runTest {
            enqueueError(401, errorBody("invalid_api_key"))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.InvalidApiKey)), events())
        }

    @Test
    fun `429 with insufficient_quota before the stream is quota exceeded`() =
        runTest {
            enqueueError(429, errorBody("insufficient_quota"))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.QuotaExceeded)), events())
        }

    @Test
    fun `429 with another code before the stream is rate limited`() =
        runTest {
            enqueueError(429, errorBody("rate_limit_exceeded"))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.RateLimited)), events())
        }

    @Test
    fun `500 before the stream is a server error`() =
        runTest {
            enqueueError(500, errorBody(null))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.Server(500))), events())
        }

    @Test
    fun `400 before the stream keeps the provider message`() =
        runTest {
            enqueueError(400, errorBody("unsupported_value"))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.InvalidResponse("Provider says no"))), events())
        }

    @Test
    fun `a malformed chunk is an invalid response`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.event("""{"choices": [""")))

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.InvalidResponse(detail = null))), events())
        }

    @Test
    fun `a stream with no text is an invalid response that names the reason`() =
        runTest {
            val noText = SseTestData.ROLE_CHUNK + SseTestData.finishChunk("stop") + SseTestData.DONE
            server.enqueue(SseTestData.streamResponse(noText))

            assertEquals(
                listOf(ChatStreamEvent.Failed(AiError.InvalidResponse("The reply had no text (stop)."))),
                events(),
            )
        }

    @Test
    fun `a slow provider before the stream is a timeout`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .addHeader("Content-Type", "text/event-stream")
                    .body(SseTestData.reply("too late"))
                    .headersDelay(3, TimeUnit.SECONDS)
                    .build(),
            )

            val events = repository(timeouts = NetworkTimeouts(readMillis = 1_000)).streamCompletion(history).toList()

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.Timeout)), events)
        }

    @Test
    fun `an unreachable host is no network`() =
        runTest {
            val events = repository(baseUrl = "http://127.0.0.1:1/v1/").streamCompletion(history).toList()

            assertEquals(listOf(ChatStreamEvent.Failed(AiError.NoNetwork)), events)
        }

    @Test
    fun `a drop after some text keeps the text and then fails with no network`() =
        runTest {
            server.enqueue(SseTestData.droppedStreamResponse(SseTestData.textChunk("Hel")))

            assertEquals(
                listOf(ChatStreamEvent.TextDelta("Hel"), ChatStreamEvent.Failed(AiError.NoNetwork)),
                events(),
            )
        }
}
