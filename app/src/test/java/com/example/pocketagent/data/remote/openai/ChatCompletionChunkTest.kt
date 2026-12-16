package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.network.createJson
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The streaming wire format (design D1): the request flags and each kind of chunk. */
class ChatCompletionChunkTest {
    private val json = createJson()

    private val messages = listOf(MessageDto(role = "user", content = "Hi"))

    @Test
    fun `a streaming request asks for a stream with usage`() {
        val request =
            ChatCompletionRequest(
                model = "gpt-5-mini",
                messages = messages,
                stream = true,
                streamOptions = StreamOptionsDto(includeUsage = true),
            )

        val body = json.parseToJsonElement(json.encodeToString(ChatCompletionRequest.serializer(), request)).jsonObject

        assertTrue(body.getValue("stream").jsonPrimitive.boolean)
        assertTrue(
            body
                .getValue("stream_options")
                .jsonObject
                .getValue("include_usage")
                .jsonPrimitive.boolean,
        )
    }

    @Test
    fun `a one-shot request has no stream fields`() {
        val encoded = json.encodeToString(ChatCompletionRequest.serializer(), ChatCompletionRequest("m", messages))

        assertFalse(encoded.contains("stream"))
    }

    @Test
    fun `the role chunk parses`() {
        val chunk =
            parse(
                """{"id":"c1","object":"chat.completion.chunk",""" +
                    """"choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}""",
            )

        assertEquals(DeltaDto(role = "assistant", content = ""), chunk.choices.single().delta)
        assertNull(chunk.choices.single().finishReason)
    }

    @Test
    fun `a text chunk parses`() {
        val chunk = parse("""{"id":"c1","choices":[{"index":0,"delta":{"content":"Hel"},"finish_reason":null}]}""")

        assertEquals(
            "Hel",
            chunk.choices
                .single()
                .delta.content,
        )
    }

    @Test
    fun `the finish chunk parses`() {
        val chunk = parse("""{"id":"c1","choices":[{"index":0,"delta":{},"finish_reason":"length"}]}""")

        assertEquals("length", chunk.choices.single().finishReason)
        assertNull(
            chunk.choices
                .single()
                .delta.content,
        )
    }

    @Test
    fun `the usage chunk parses`() {
        val chunk =
            parse("""{"id":"c1","choices":[],"usage":{"prompt_tokens":9,"completion_tokens":3,"total_tokens":12}}""")

        assertTrue(chunk.choices.isEmpty())
        assertEquals(UsageDto(promptTokens = 9, completionTokens = 3, totalTokens = 12), chunk.usage)
    }

    private fun parse(data: String): ChatCompletionChunk = json.decodeFromString(ChatCompletionChunk.serializer(), data)
}
