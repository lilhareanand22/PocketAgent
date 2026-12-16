package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.core.network.NetworkTimeouts
import com.example.pocketagent.core.network.OpenAiAuthInterceptor
import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createHttpLoggingInterceptor
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createOpenAiOkHttpClient
import com.example.pocketagent.core.network.createOpenAiStreamingOkHttpClient
import com.example.pocketagent.testutil.CapturingAppLogger
import com.example.pocketagent.testutil.GatedSseBody
import com.example.pocketagent.testutil.SilentAfterSseBody
import com.example.pocketagent.testutil.SseTestData
import com.example.pocketagent.testutil.UntilClosedSseBody
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import okhttp3.Interceptor
import okhttp3.sse.EventSources
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

/**
 * The streaming client against a local MockWebServer that speaks SSE, built with the same
 * factory functions as the app (design D11).
 */
class OpenAiStreamingClientTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()
    private val logger = CapturingAppLogger()

    private val request =
        ChatCompletionRequest(
            model = "gpt-5-mini",
            messages = listOf(MessageDto("user", "Hi")),
            stream = true,
            streamOptions = StreamOptionsDto(includeUsage = true),
        )

    private fun client(
        timeouts: NetworkTimeouts = NetworkTimeouts(),
        logging: Interceptor? = null,
    ): OpenAiStreamingClient {
        val config =
            AppConfig(openAiApiKey = KEY, openAiModel = "gpt-5-mini", openAiBaseUrl = server.url("/v1/").toString())
        val openAi = createOpenAiOkHttpClient(createBaseOkHttpClient(timeouts), OpenAiAuthInterceptor(config), logging)
        val factory = EventSources.createFactory(createOpenAiStreamingOkHttpClient(openAi))
        return OpenAiStreamingClient(factory, json, config)
    }

    /** Collects the flow and returns the failure it ended with, or null if it completed. */
    private suspend fun OpenAiStreamingClient.failureOf(): Throwable? {
        var failure: Throwable? = null
        stream(request).catch { failure = it }.toList()
        return failure
    }

    @Test
    fun `chunks arrive in order and done completes the flow`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.reply("Hel", "lo")))

            val chunks = client().stream(request).toList()

            val texts =
                chunks.mapNotNull {
                    it.choices
                        .firstOrNull()
                        ?.delta
                        ?.content
                }
            assertEquals(listOf("", "Hel", "lo"), texts)
            assertEquals("stop", chunks.firstNotNullOf { it.choices.firstOrNull()?.finishReason })
            assertEquals(12, chunks.last().usage?.totalTokens)
        }

    @Test
    fun `request is a streaming POST with the key and event-stream accept header`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.reply("Hi")))

            client().stream(request).toList()

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/v1/chat/completions", recorded.url.encodedPath)
            assertEquals("text/event-stream", recorded.headers["Accept"])
            assertEquals("Bearer $KEY", recorded.headers["Authorization"])
            val body = recorded.body!!.utf8()
            assertTrue(body.contains("\"stream\":true"))
            assertTrue(body.contains("\"include_usage\":true"))
        }

    @Test
    fun `a 401 before the stream fails with its status and body`() =
        runTest {
            val errorJson = """{"error":{"message":"Incorrect API key","code":"invalid_api_key"}}"""
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(401)
                    .addHeader("Content-Type", "application/json")
                    .body(errorJson)
                    .build(),
            )

            val failure = client().failureOf()

            assertTrue("got $failure", failure is OpenAiHttpException)
            assertEquals(401, (failure as OpenAiHttpException).code)
            assertEquals(errorJson, failure.errorBody)
        }

    @Test
    fun `a malformed chunk fails as unreadable`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SseTestData.event("""{"id": "c1", "choices": [""")))

            val failure = client().failureOf()

            assertTrue("got $failure", failure is IllegalArgumentException)
        }

    @Test
    fun `an error object in the stream fails with its message`() =
        runTest {
            val errorEvent = SseTestData.event("""{"error":{"message":"Server overloaded"}}""")
            server.enqueue(SseTestData.streamResponse(errorEvent))

            val failure = client().failureOf()

            assertEquals("Server overloaded", (failure as OpenAiStreamErrorException).error.message)
        }

    @Test
    fun `a stream that drops midway fails with an IOException after the first chunk`() =
        runTest {
            server.enqueue(SseTestData.droppedStreamResponse(SseTestData.textChunk("Hel")))
            val received = mutableListOf<String?>()

            var failure: Throwable? = null
            client()
                .stream(request)
                .catch { failure = it }
                .collect {
                    received +=
                        it.choices
                            .firstOrNull()
                            ?.delta
                            ?.content
                }

            assertEquals(listOf("Hel"), received)
            assertTrue("got $failure", failure is IOException)
        }

    @Test
    fun `a silent stream fails with a read timeout`() =
        runTest {
            server.enqueue(SseTestData.streamResponse(SilentAfterSseBody(SseTestData.textChunk("Hel"), 3_000)))
            val oneSecond = NetworkTimeouts(readMillis = 1_000)

            val failure = client(oneSecond).failureOf()

            assertTrue("got $failure", failure is SocketTimeoutException)
        }

    @Test
    fun `the first chunk arrives before the rest is sent, even with debug logging`() =
        runTest {
            val body = GatedSseBody(SseTestData.textChunk("Hel"), SseTestData.textChunk("lo") + SseTestData.DONE)
            server.enqueue(SseTestData.streamResponse(body))
            var restWrittenAtFirstChunk: Boolean? = null

            client(logging = createHttpLoggingInterceptor(logger))
                .stream(request)
                .collect {
                    if (restWrittenAtFirstChunk == null) {
                        restWrittenAtFirstChunk = body.restWritten
                        body.release()
                    }
                }

            assertEquals("the first chunk must arrive while the server holds the rest", false, restWrittenAtFirstChunk)
            assertTrue(logger.allText().contains("chat/completions"))
            assertFalse("the key must never be logged", logger.allText().contains(KEY))
        }

    @Test
    fun `cancelling the collector closes the connection`() =
        runTest {
            val body = UntilClosedSseBody(SseTestData.textChunk("Hel"))
            server.enqueue(SseTestData.streamResponse(body))

            val first = client().stream(request).first() // first() cancels the flow after one chunk.

            assertEquals(
                "Hel",
                first.choices
                    .single()
                    .delta.content,
            )
            assertTrue(
                "the server's next write should fail once the client cancels",
                body.clientClosed.await(5, TimeUnit.SECONDS),
            )
        }

    private companion object {
        const val KEY = "sk-stream-secret"
    }
}
