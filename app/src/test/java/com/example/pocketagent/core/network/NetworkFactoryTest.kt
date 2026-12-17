package com.example.pocketagent.core.network

import kotlinx.serialization.Serializable
import okhttp3.Interceptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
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

    @Test
    fun `streaming client drops the call timeout but keeps the read timeout and interceptors`() {
        val auth = Interceptor { chain -> chain.proceed(chain.request()) }
        val logging = Interceptor { chain -> chain.proceed(chain.request()) }
        val openAi = createOpenAiOkHttpClient(createBaseOkHttpClient(), auth, logging)

        val streaming = createOpenAiStreamingOkHttpClient(openAi)

        assertEquals(0, streaming.callTimeoutMillis)
        assertEquals(60_000, streaming.readTimeoutMillis)
        assertEquals(listOf(auth, logging), streaming.interceptors)
        assertSame("shares the connection pool", openAi.connectionPool, streaming.connectionPool)
    }

    @Test
    fun `dummyjson client has only the logging interceptor and shares the base pool`() {
        val logging = Interceptor { chain -> chain.proceed(chain.request()) }
        val base = createBaseOkHttpClient()

        val dummyJson = createDummyJsonOkHttpClient(base, logging)

        assertEquals("no auth interceptor", listOf(logging), dummyJson.interceptors)
        assertEquals(90_000, dummyJson.callTimeoutMillis)
        assertSame(base.connectionPool, dummyJson.connectionPool)
    }

    @Test
    fun `dummyjson client without logging has no interceptors`() {
        assertEquals(emptyList<Interceptor>(), createDummyJsonOkHttpClient(createBaseOkHttpClient(), null).interceptors)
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
