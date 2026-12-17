package com.example.pocketagent.data.repository

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.core.network.OpenAiAuthInterceptor
import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createOpenAiOkHttpClient
import com.example.pocketagent.core.network.createRetrofit
import com.example.pocketagent.data.remote.openai.OpenAiApi
import com.example.pocketagent.data.remote.openai.OpenAiErrorMapper
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolDefinition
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
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/** `completeWithTools` against MockWebServer (Phase 4, design D1 and D3). */
class AIRepositoryImplToolsTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()
    private val config = AppConfig(openAiApiKey = "sk-test-123", openAiModel = "gpt-5-mini")

    private val schema = buildJsonObject { put("type", "object") }
    private val tools = listOf(ToolDefinition("get_user", "Fetch one user", schema))
    private val question = listOf(AgentMessage.System("Use tools."), AgentMessage.User("Who is user 1?"))

    private fun repository(): AIRepositoryImpl {
        val client =
            createOpenAiOkHttpClient(
                baseClient = createBaseOkHttpClient(),
                authInterceptor = OpenAiAuthInterceptor(config),
                loggingInterceptor = null,
            )
        val api: OpenAiApi = createRetrofit(server.url("/v1/").toString(), client, json).create()
        return AIRepositoryImpl(api, config, OpenAiErrorMapper(json), streamingClient = mockk())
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

    private fun reply(message: String): String = """{"id":"r1","choices":[{"index":0,"message":$message}]}"""

    private fun sentBody(): JsonObject = json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject

    @Test
    fun `a text reply is an answer without tool calls`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":"Hello!"}"""))

            val result = repository().completeWithTools(question, tools)

            assertEquals(AiResult.Success(AgentMessage.Assistant(text = "Hello!")), result)
        }

    @Test
    fun `a reply with two tool calls keeps both in order`() =
        runTest {
            enqueue(
                reply(
                    """
                    {"role":"assistant","content":null,"tool_calls":[
                      {"id":"call_1","type":"function","function":{"name":"get_user","arguments":"{\"id\":1}"}},
                      {"id":"call_2","type":"function","function":{"name":"get_user","arguments":"{\"id\":2}"}}]}
                    """.trimIndent(),
                ),
            )

            val result = repository().completeWithTools(question, tools)

            val expected =
                AgentMessage.Assistant(
                    text = null,
                    toolCalls =
                        listOf(
                            ToolCall("call_1", "get_user", """{"id":1}"""),
                            ToolCall("call_2", "get_user", """{"id":2}"""),
                        ),
                )
            assertEquals(AiResult.Success(expected), result)
        }

    @Test
    fun `the request has the tools and replays tool calls and results with their ids`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":"Done."}"""))
            val calls =
                listOf(ToolCall("call_1", "get_user", """{"id":1}"""), ToolCall("call_2", "get_user", """{"id":2}"""))
            val history =
                question +
                    listOf(
                        AgentMessage.Assistant(text = null, toolCalls = calls),
                        AgentMessage.ToolResult(callId = "call_1", content = """{"id":1}"""),
                        AgentMessage.ToolResult(callId = "call_2", content = """{"error":"not_found"}"""),
                    )

            repository().completeWithTools(history, tools)

            val body = sentBody()
            assertEquals("none", body.getValue("reasoning_effort").jsonPrimitive.content)
            val tools = body.getValue("tools").jsonArray
            val tool = tools.single().jsonObject
            assertEquals("function", tool.getValue("type").jsonPrimitive.content)
            val function = tool.getValue("function").jsonObject
            assertEquals("get_user", function.getValue("name").jsonPrimitive.content)
            assertEquals(true, function.getValue("strict").jsonPrimitive.boolean)

            val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
            assertEquals(
                listOf("system", "user", "assistant", "tool", "tool"),
                messages.map { it.getValue("role").jsonPrimitive.content },
            )
            val assistant = messages[2]
            assertFalse(assistant.containsKey("content"))
            val sentCalls = assistant.getValue("tool_calls").jsonArray.map { it.jsonObject }
            assertEquals(listOf("call_1", "call_2"), sentCalls.map { it.getValue("id").jsonPrimitive.content })
            val firstCall = sentCalls.first()
            assertEquals("function", firstCall.getValue("type").jsonPrimitive.content)
            assertEquals(
                """{"id":1}""",
                firstCall
                    .getValue("function")
                    .jsonObject
                    .getValue("arguments")
                    .jsonPrimitive.content,
            )
            val resultIds = messages.drop(3).map { it.getValue("tool_call_id").jsonPrimitive.content }
            assertEquals(listOf("call_1", "call_2"), resultIds)
        }

    @Test
    fun `a reply with no text and no tool calls is an invalid response`() =
        runTest {
            enqueue(reply("""{"role":"assistant","content":""}"""))

            val result = repository().completeWithTools(question, tools) as AiResult.Failure

            assertEquals(AiError.InvalidResponse::class, result.error::class)
        }

    @Test
    fun `401 is an invalid key`() =
        runTest {
            enqueue("""{"error":{"message":"bad key","code":"invalid_api_key"}}""", code = 401)

            assertEquals(AiResult.Failure(AiError.InvalidApiKey), repository().completeWithTools(question, tools))
        }
}
