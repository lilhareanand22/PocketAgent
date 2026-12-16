package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.core.network.NetworkTimeouts
import com.example.pocketagent.core.network.OpenAiAuthInterceptor
import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createOpenAiOkHttpClient
import com.example.pocketagent.core.network.createRetrofit
import com.example.pocketagent.data.remote.openai.OpenAiApi
import com.example.pocketagent.data.remote.openai.OpenAiErrorMapper
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.create
import java.util.concurrent.TimeUnit

/**
 * Integration tests: the real Retrofit, OkHttp, JSON and error mapping, wired with the same
 * factory functions as the app, talking to a local MockWebServer instead of api.openai.com.
 */
class AIRepositoryImplTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()
    private val config = AppConfig(openAiApiKey = "sk-test-123", openAiModel = "gpt-5-mini")

    private val history =
        listOf(
            ChatMessage(ChatRole.SYSTEM, "You are PocketAgent."),
            ChatMessage(ChatRole.USER, "What is an LLM?"),
        )

    private fun repository(
        baseUrl: String = server.url("/v1/").toString(),
        timeouts: NetworkTimeouts = NetworkTimeouts(),
    ): AIRepositoryImpl {
        val client =
            createOpenAiOkHttpClient(
                baseClient = createBaseOkHttpClient(timeouts),
                authInterceptor = OpenAiAuthInterceptor(config),
                loggingInterceptor = null,
            )
        val api: OpenAiApi = createRetrofit(baseUrl, client, json).create()
        // One-shot tests only; the streaming path has its own test class.
        return AIRepositoryImpl(api, config, OpenAiErrorMapper(json), streamingClient = mockk())
    }

    private fun enqueue(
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

    private fun success(content: String?): String {
        val contentJson = if (content == null) "null" else "\"$content\""
        return """
            {"id":"chatcmpl-1","choices":[{"index":0,
            "message":{"role":"assistant","content":$contentJson},"finish_reason":"stop"}],
            "usage":{"prompt_tokens":12,"completion_tokens":5,"total_tokens":17}}
            """.trimIndent()
    }

    private fun error(code: String?): String {
        val codeJson = if (code == null) "null" else "\"$code\""
        return """{"error":{"message":"Provider says no","type":"some_type","code":$codeJson}}"""
    }

    /** Answers the next request with [code] and [body], and returns the repository's result. */
    private suspend fun completeWith(
        code: Int,
        body: String,
    ): AiResult<ChatMessage> {
        enqueue(code, body)
        return repository().complete(history)
    }

    @Test
    fun `success returns the assistant reply`() =
        runTest {
            enqueue(200, success("An LLM predicts text."))

            val result = repository().complete(history)

            assertEquals(AiResult.Success(ChatMessage(ChatRole.ASSISTANT, "An LLM predicts text.")), result)
        }

    @Test
    fun `request carries the key, the configured model and the messages with wire role names`() =
        runTest {
            enqueue(200, success("Hi"))

            repository().complete(history)

            val recorded = server.takeRequest()
            assertEquals("Bearer sk-test-123", recorded.headers["Authorization"])
            val body = json.parseToJsonElement(recorded.body!!.utf8()).jsonObject
            assertEquals("gpt-5-mini", body.getValue("model").jsonPrimitive.content)
            assertEquals(
                AIRepositoryImpl.MAX_COMPLETION_TOKENS.toString(),
                body.getValue("max_completion_tokens").jsonPrimitive.content,
            )
            val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
            assertEquals(listOf("system", "user"), messages.map { it.getValue("role").jsonPrimitive.content })
            assertEquals(
                listOf("You are PocketAgent.", "What is an LLM?"),
                messages.map { it.getValue("content").jsonPrimitive.content },
            )
        }

    @Test
    fun `401 is an invalid key`() =
        runTest {
            val result = completeWith(401, error("invalid_api_key"))

            assertEquals(AiResult.Failure(AiError.InvalidApiKey), result)
        }

    @Test
    fun `429 with insufficient_quota is quota exceeded`() =
        runTest {
            val result = completeWith(429, error("insufficient_quota"))

            assertEquals(AiResult.Failure(AiError.QuotaExceeded), result)
        }

    @Test
    fun `429 with another code is rate limited`() =
        runTest {
            val result = completeWith(429, error("rate_limit_exceeded"))

            assertEquals(AiResult.Failure(AiError.RateLimited), result)
        }

    @Test
    fun `500 is a server error`() =
        runTest {
            val result = completeWith(500, error(null))

            assertEquals(AiResult.Failure(AiError.Server(500)), result)
        }

    @Test
    fun `400 is an invalid response with the provider message`() =
        runTest {
            val result = completeWith(400, error("unsupported_value"))

            assertEquals(AiResult.Failure(AiError.InvalidResponse("Provider says no")), result)
        }

    @Test
    fun `malformed JSON is an invalid response`() =
        runTest {
            val result = completeWith(200, """{"id": "chatcmpl-1", "choices": [""")

            assertEquals(AiResult.Failure(AiError.InvalidResponse(detail = null)), result)
        }

    @Test
    fun `empty choices is an invalid response`() =
        runTest {
            val result = completeWith(200, """{"id":"chatcmpl-1","choices":[]}""")

            assertEquals(AiResult.Failure(AiError.InvalidResponse("The reply had no text (no choices).")), result)
        }

    @Test
    fun `a reply without text is an invalid response that names the finish reason`() =
        runTest {
            val result = completeWith(200, success(content = null))

            assertEquals(AiResult.Failure(AiError.InvalidResponse("The reply had no text (stop).")), result)
        }

    @Test
    fun `a slow provider is a timeout`() =
        runTest {
            server.enqueue(
                MockResponse
                    .Builder()
                    .code(200)
                    .body(success("too late"))
                    .headersDelay(3, TimeUnit.SECONDS)
                    .build(),
            )
            val oneSecond = NetworkTimeouts(readMillis = 1_000, callMillis = 1_000)

            val result = repository(timeouts = oneSecond).complete(history)

            assertEquals(AiResult.Failure(AiError.Timeout), result)
        }

    @Test
    fun `an unreachable host is no network`() =
        runTest {
            // Nothing listens on port 1, so the connection is refused at once.
            val result = repository(baseUrl = "http://127.0.0.1:1/v1/").complete(history)

            assertEquals(AiResult.Failure(AiError.NoNetwork), result)
        }
}
