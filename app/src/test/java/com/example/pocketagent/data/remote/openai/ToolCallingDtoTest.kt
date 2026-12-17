package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.network.createJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The tool-calling wire format (Phase 4, design D1). */
class ToolCallingDtoTest {
    private val json = createJson()

    private val schema =
        buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
        }

    private fun encode(request: ChatCompletionRequest): JsonObject =
        json.parseToJsonElement(json.encodeToString(ChatCompletionRequest.serializer(), request)).jsonObject

    @Test
    fun `a tool request lists each function with its type, schema and strict flag`() {
        val tool = ToolDto("function", FunctionDefinitionDto("get_user", "Fetch a user", schema, strict = true))
        val body = encode(ChatCompletionRequest("m", listOf(MessageDto("user", "Hi")), tools = listOf(tool)))

        val tools = body.getValue("tools").jsonArray
        val sent = tools.single().jsonObject
        assertEquals("function", sent.getValue("type").jsonPrimitive.content)
        val function = sent.getValue("function").jsonObject
        assertEquals("get_user", function.getValue("name").jsonPrimitive.content)
        assertEquals(schema, function.getValue("parameters"))
        assertTrue(function.getValue("strict").jsonPrimitive.boolean)
    }

    @Test
    fun `a request without tools has no tool fields`() {
        val request = ChatCompletionRequest("m", listOf(MessageDto("user", "Hi")))

        val encoded = json.encodeToString(ChatCompletionRequest.serializer(), request)

        assertFalse(encoded.contains("tool"))
        assertFalse(encoded.contains("reasoning_effort"))
    }

    @Test
    fun `a tool result message has the tool role and the call id`() {
        val message = MessageDto(role = "tool", content = """{"id":5}""", toolCallId = "call_1")

        val encoded = json.parseToJsonElement(json.encodeToString(MessageDto.serializer(), message)).jsonObject

        assertEquals("tool", encoded.getValue("role").jsonPrimitive.content)
        assertEquals("call_1", encoded.getValue("tool_call_id").jsonPrimitive.content)
        assertEquals(JsonPrimitive("""{"id":5}"""), encoded.getValue("content"))
    }

    @Test
    fun `an assistant tool-call message keeps the type of each call`() {
        val call = ToolCallDto("call_1", "function", FunctionCallDto("get_user", """{"id":5}"""))
        val message = MessageDto(role = "assistant", toolCalls = listOf(call))

        val encoded = json.encodeToString(MessageDto.serializer(), message)

        assertTrue(encoded.contains(""""type":"function""""))
        assertFalse(encoded.contains("content"))
    }

    @Test
    fun `a reply with two tool calls parses, with the arguments kept as text`() {
        val reply =
            json.decodeFromString(
                ChatCompletionResponse.serializer(),
                """
                {"id":"r1","choices":[{"index":0,"finish_reason":"tool_calls",
                "message":{"role":"assistant","content":null,
                "tool_calls":[
                  {"id":"call_1","type":"function","function":{"name":"get_user","arguments":"{\"id\":1}"}},
                  {"id":"call_2","type":"function","function":{"name":"get_user","arguments":"{\"id\":2}"}}
                ]}}]}
                """.trimIndent(),
            )

        val choice = reply.choices.single()
        assertEquals("tool_calls", choice.finishReason)
        assertEquals(listOf("call_1", "call_2"), choice.message.toolCalls?.map { it.id })
        val firstCall = choice.message.toolCalls?.first()
        assertEquals("""{"id":1}""", firstCall?.function?.arguments)
    }
}
