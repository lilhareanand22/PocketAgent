package com.example.pocketagent.core.network

import kotlinx.serialization.Serializable
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class NetworkFactoryTest {
    @Test
    fun `base client uses the LLM-friendly default timeouts`() {
        val client = createBaseOkHttpClient()

        assertEquals(15_000, client.connectTimeoutMillis)
        assertEquals(30_000, client.writeTimeoutMillis)
        assertEquals(60_000, client.readTimeoutMillis)
        assertEquals(90_000, client.callTimeoutMillis)
    }

    @Serializable
    private data class Sample(
        val id: String,
        val note: String? = null,
    )

    @Test
    fun `json ignores fields the app does not model`() {
        val parsed = createJson().decodeFromString<Sample>("""{"id":"abc","added_by_openai_later":42}""")

        assertEquals(Sample(id = "abc"), parsed)
    }

    @Test
    fun `json leaves null properties out of request bodies`() {
        val encoded = createJson().encodeToString(Sample.serializer(), Sample(id = "abc", note = null))

        assertFalse(encoded.contains("note"))
    }
}
