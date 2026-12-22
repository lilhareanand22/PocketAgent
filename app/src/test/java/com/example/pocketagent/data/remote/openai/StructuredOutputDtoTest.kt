package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.network.createJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The structured-output wire format (Phase 5, design D1). */
class StructuredOutputDtoTest {
    private val json = createJson()
    private val messages = listOf(MessageDto("user", "My order broke"))

    private val schema =
        buildJsonObject {
            put("type", "object")
            put("additionalProperties", false)
        }

    private fun encode(request: ChatCompletionRequest): JsonObject =
        json.parseToJsonElement(json.encodeToString(ChatCompletionRequest.serializer(), request)).jsonObject

    @Test
    fun `json mode sends response_format json_object and nothing else`() {
        val body = encode(ChatCompletionRequest("m", messages, responseFormat = ResponseFormatDto("json_object")))

        assertEquals(buildJsonObject { put("type", "json_object") }, body.getValue("response_format"))
    }

    @Test
    fun `strict mode sends the named schema with strict true`() {
        val format = ResponseFormatDto("json_schema", JsonSchemaFormatDto("ticket_triage", strict = true, schema))

        val body = encode(ChatCompletionRequest("m", messages, responseFormat = format))
        val sent = body.getValue("response_format").jsonObject

        assertEquals("json_schema", sent.getValue("type").jsonPrimitive.content)
        val jsonSchema = sent.getValue("json_schema").jsonObject
        assertEquals("ticket_triage", jsonSchema.getValue("name").jsonPrimitive.content)
        assertTrue(jsonSchema.getValue("strict").jsonPrimitive.boolean)
        assertEquals(schema, jsonSchema.getValue("schema"))
    }

    @Test
    fun `a request without a response format has no response_format field`() {
        val encoded = json.encodeToString(ChatCompletionRequest.serializer(), ChatCompletionRequest("m", messages))

        assertFalse(encoded.contains("response_format"))
        assertFalse(encoded.contains("refusal"))
    }

    @Test
    fun `a refusal reply with null content parses`() {
        val body =
            """
            {"id":"r1","choices":[{"index":0,"finish_reason":"stop",
             "message":{"role":"assistant","content":null,"refusal":"I can't help with that."}}]}
            """.trimIndent()

        val message =
            json
                .decodeFromString(ChatCompletionResponse.serializer(), body)
                .choices
                .single()
                .message

        assertNull(message.content)
        assertEquals("I can't help with that.", message.refusal)
    }
}
