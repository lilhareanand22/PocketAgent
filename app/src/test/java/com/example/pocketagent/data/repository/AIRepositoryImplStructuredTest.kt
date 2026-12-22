package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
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
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredReply
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/** `completeStructured` against MockWebServer (Phase 5, design D1 and D5). */
class AIRepositoryImplStructuredTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()
    private val config = AppConfig(openAiApiKey = "sk-test-123", openAiModel = "gpt-5-mini")

    private val schema = buildJsonObject { put("type", "object") }
    private val messages =
        listOf(ChatMessage(ChatRole.SYSTEM, "Triage it."), ChatMessage(ChatRole.USER, "My order broke"))

    private fun repository(appConfig: AppConfig = config): AIRepositoryImpl {
        val client =
            createOpenAiOkHttpClient(
                baseClient = createBaseOkHttpClient(),
                authInterceptor = OpenAiAuthInterceptor(appConfig),
                loggingInterceptor = null,
            )
        val api: OpenAiApi = createRetrofit(server.url("/v1/").toString(), client, json).create()
        return AIRepositoryImpl(api, appConfig, OpenAiErrorMapper(json), streamingClient = mockk())
    }

    private fun enqueue(
        body: String,
        code: Int = 200,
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

    private fun reply(
        message: String,
        finishReason: String = "stop",
    ): String = """{"id":"r1","choices":[{"index":0,"finish_reason":"$finishReason","message":$message}]}"""

    private val okReply = reply("""{"role":"assistant","content":"{\"category\":\"billing\"}"}""")

    private fun sentBody(): JsonObject = json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject

    @Test
    fun `prompt only sends no response_format and no reasoning_effort`() =
        runTest {
            enqueue(okReply)

            repository().completeStructured(messages, format = null)

            val body = sentBody()
            assertFalse(body.containsKey("response_format"))
            assertFalse(body.containsKey("reasoning_effort"))
            assertEquals(2, body.getValue("messages").jsonArray.size)
        }

    @Test
    fun `json mode sends response_format json_object`() =
        runTest {
            enqueue(okReply)

            repository().completeStructured(messages, ResponseFormat.JsonObject)

            val body = sentBody()
            assertEquals(buildJsonObject { put("type", "json_object") }, body.getValue("response_format"))
            assertFalse(body.containsKey("reasoning_effort"))
        }

    @Test
    fun `strict mode sends the json_schema with its name, strict flag and schema`() =
        runTest {
            enqueue(okReply)

            repository().completeStructured(messages, ResponseFormat.JsonSchema("ticket_triage", schema, strict = true))

            val body = sentBody()
            val format = body.getValue("response_format").jsonObject
            assertEquals("json_schema", format.getValue("type").jsonPrimitive.content)
            val jsonSchema = format.getValue("json_schema").jsonObject
            assertEquals("ticket_triage", jsonSchema.getValue("name").jsonPrimitive.content)
            assertTrue(jsonSchema.getValue("strict").jsonPrimitive.boolean)
            assertEquals(schema, jsonSchema.getValue("schema"))
            assertFalse(body.containsKey("reasoning_effort"))
        }

    @Test
    fun `a content reply returns its text and finish reason`() =
        runTest {
            enqueue(okReply)

            val result = repository().completeStructured(messages, ResponseFormat.JsonObject)

            assertEquals(
                AiResult.Success(StructuredReply("""{"category":"billing"}""", refusal = null, FinishReason.STOP)),
                result,
            )
        }

    @Test
    fun `a refusal reply returns the refusal`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":null,"refusal":"I can't help with that."}"""))

            val result = repository().completeStructured(messages, ResponseFormat.JsonObject)

            assertEquals(
                AiResult.Success(StructuredReply(null, refusal = "I can't help with that.", FinishReason.STOP)),
                result,
            )
        }

    @Test
    fun `a reply cut off at the token limit returns the partial text`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":"{\"categ"}""", finishReason = "length"))

            val result = repository().completeStructured(messages, ResponseFormat.JsonObject)

            assertEquals(AiResult.Success(StructuredReply("""{"categ""", null, FinishReason.LENGTH)), result)
        }

    @Test
    fun `a reply with no choices is an invalid response`() =
        runTest {
            enqueue("""{"id":"r1","choices":[]}""")

            val result = repository().completeStructured(messages, null)

            assertTrue(result is AiResult.Failure && result.error is AiError.InvalidResponse)
        }

    @Test
    fun `a reply with neither content nor refusal is an invalid response`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":null}"""))

            val result = repository().completeStructured(messages, null)

            assertTrue(result is AiResult.Failure && result.error is AiError.InvalidResponse)
        }

    @Test
    fun `401 is an invalid api key`() =
        runTest {
            enqueue("""{"error":{"message":"Incorrect API key","code":"invalid_api_key"}}""", code = 401)

            val result = repository().completeStructured(messages, null)

            assertEquals(AiResult.Failure(AiError.InvalidApiKey), result)
        }

    @Test
    fun `a blank key makes no request`() =
        runTest {
            val api = mockk<OpenAiApi>()
            val noKey = AppConfig(openAiApiKey = "", openAiModel = "gpt-5-mini")
            val repository = AIRepositoryImpl(api, noKey, OpenAiErrorMapper(json), streamingClient = mockk())

            val result = repository.completeStructured(messages, ResponseFormat.JsonObject)

            assertEquals(AiResult.Failure(AiError.MissingApiKey), result)
            coVerify(exactly = 0) { api.createChatCompletion(any()) }
        }
}
