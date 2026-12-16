package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createRetrofit
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/**
 * Checks the Chat Completions wire format against a local MockWebServer, using the same
 * factory functions the app uses (design D4), so only the base URL differs from production.
 */
class OpenAiApiTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()

    private val api: OpenAiApi by lazy {
        // MockWebServer's URL plays the role of https://api.openai.com/v1/.
        createRetrofit(server.url("/v1/").toString(), createBaseOkHttpClient(), json).create()
    }

    private val request =
        ChatCompletionRequest(
            model = "gpt-5-mini",
            messages =
                listOf(
                    MessageDto(role = "system", content = "You are PocketAgent."),
                    MessageDto(role = "user", content = "What is an LLM?"),
                    MessageDto(role = "assistant", content = "A large language model."),
                    MessageDto(role = "user", content = "Give an example."),
                ),
            maxCompletionTokens = 1024,
        )

    private fun enqueueSuccess() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .addHeader("Content-Type", "application/json")
                .body(SUCCESS_BODY)
                .build(),
        )
    }

    @Test
    fun `request is a POST to chat completions`() =
        runTest {
            enqueueSuccess()

            api.createChatCompletion(request)

            val recorded = server.takeRequest()
            assertEquals("POST", recorded.method)
            assertEquals("/v1/chat/completions", recorded.url.encodedPath)
        }

    @Test
    fun `request body has the model, ordered messages and max_completion_tokens but no temperature`() =
        runTest {
            enqueueSuccess()

            api.createChatCompletion(request)

            val body = json.parseToJsonElement(server.takeRequest().body!!.utf8()).jsonObject
            assertEquals("gpt-5-mini", body.string("model"))
            assertEquals(1024, body.getValue("max_completion_tokens").jsonPrimitive.int)
            assertFalse("temperature must not be sent to a reasoning model", "temperature" in body)
            assertFalse("the old max_tokens name must not be sent", "max_tokens" in body)

            val messages = body.getValue("messages").jsonArray.map { it.jsonObject }
            assertEquals(listOf("system", "user", "assistant", "user"), messages.map { it.string("role") })
            assertEquals(
                listOf("You are PocketAgent.", "What is an LLM?", "A large language model.", "Give an example."),
                messages.map { it.string("content") },
            )
        }

    @Test
    fun `a sample success body parses, ignoring fields the app does not model`() =
        runTest {
            enqueueSuccess()

            val response = api.createChatCompletion(request)

            assertEquals("chatcmpl-123", response.id)
            val choice = response.choices.single()
            assertEquals(0, choice.index)
            assertEquals(MessageDto(role = "assistant", content = "An LLM predicts text."), choice.message)
            assertEquals("stop", choice.finishReason)
            assertEquals(UsageDto(promptTokens = 20, completionTokens = 7, totalTokens = 27), response.usage)
        }

    @Test
    fun `an error body parses`() {
        val error =
            json.decodeFromString<OpenAiErrorResponse>(
                """{"error":{"message":"You exceeded your current quota.","type":"insufficient_quota",""" +
                    """"param":null,"code":"insufficient_quota"}}""",
            )

        assertEquals(
            OpenAiErrorDto(
                message = "You exceeded your current quota.",
                type = "insufficient_quota",
                code = "insufficient_quota",
            ),
            error.error,
        )
    }

    private fun JsonObject.string(key: String): String = getValue(key).jsonPrimitive.content

    private companion object {
        // A trimmed real reply. "object", "created", "model" and the usage details are not
        // modelled, which proves ignoreUnknownKeys keeps parsing working.
        val SUCCESS_BODY =
            """
            {
              "id": "chatcmpl-123",
              "object": "chat.completion",
              "created": 1765800000,
              "model": "gpt-5-mini-2025-08-07",
              "choices": [
                {
                  "index": 0,
                  "message": { "role": "assistant", "content": "An LLM predicts text.", "refusal": null },
                  "finish_reason": "stop"
                }
              ],
              "usage": {
                "prompt_tokens": 20,
                "completion_tokens": 7,
                "total_tokens": 27,
                "completion_tokens_details": { "reasoning_tokens": 0 }
              }
            }
            """.trimIndent()
    }
}
