package com.example.pocketagent.core.network

import com.example.pocketagent.core.config.AppConfig
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

/**
 * Checks the auth header on real HTTP requests: MockWebServer is a local HTTP server that
 * records every request it receives, so the test can inspect exactly what was sent.
 */
class OpenAiAuthInterceptorTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private fun config(key: String) = AppConfig(openAiApiKey = key, openAiModel = "test-model")

    private fun openAiClient(key: String): OkHttpClient =
        createOpenAiOkHttpClient(
            baseClient = createBaseOkHttpClient(),
            authInterceptor = OpenAiAuthInterceptor(config(key)),
            loggingInterceptor = null,
        )

    private fun OkHttpClient.get() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .body("{}")
                .build(),
        )
        newCall(Request.Builder().url(server.url("/v1/chat/completions")).build()).execute().close()
    }

    @Test
    fun `openai client sends the key as a bearer token`() {
        openAiClient(key = "sk-test-123").get()

        assertEquals("Bearer sk-test-123", server.takeRequest().headers["Authorization"])
    }

    @Test
    fun `base client never sends the key`() {
        createBaseOkHttpClient().get()

        assertNull(server.takeRequest().headers["Authorization"])
    }

    @Test
    fun `no header is added when no key is configured`() {
        openAiClient(key = "").get()

        assertNull(server.takeRequest().headers["Authorization"])
    }
}
