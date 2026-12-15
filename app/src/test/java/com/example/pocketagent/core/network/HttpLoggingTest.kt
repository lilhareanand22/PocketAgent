package com.example.pocketagent.core.network

import com.example.pocketagent.core.config.AppConfig
import com.example.pocketagent.testutil.CapturingAppLogger
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import okhttp3.OkHttpClient
import okhttp3.Request
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** specs/ai-error-handling, "Secrets never leave through errors or logs". */
class HttpLoggingTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val logger = CapturingAppLogger()
    private val secretKey = "sk-secret-123"

    private fun client(withLogging: Boolean): OkHttpClient =
        createOpenAiOkHttpClient(
            baseClient = createBaseOkHttpClient(),
            authInterceptor = OpenAiAuthInterceptor(AppConfig(openAiApiKey = secretKey, openAiModel = "m")),
            loggingInterceptor = if (withLogging) createHttpLoggingInterceptor(logger) else null,
        )

    private fun OkHttpClient.callServer() {
        server.enqueue(
            MockResponse
                .Builder()
                .code(200)
                .body("""{"reply":"hello"}""")
                .build(),
        )
        newCall(Request.Builder().url(server.url("/v1/chat/completions")).build()).execute().use { it.body.string() }
    }

    @Test
    fun `logging shows the request but redacts the key`() {
        client(withLogging = true).callServer()

        val log = logger.allText()
        // The header line is logged (so the redaction really ran) but its value is hidden.
        assertTrue(log.contains("Authorization: ██"))
        assertFalse(log.contains(secretKey))
        // BODY level: the response JSON is visible, which is the point for learning.
        assertTrue(log.contains("""{"reply":"hello"}"""))
        assertTrue(logger.lines.all { it.startsWith("D/$OPENAI_HTTP_LOG_TAG:") })
    }

    @Test
    fun `without the logging interceptor nothing is logged`() {
        // This is how release builds are wired: NetworkModule passes null when !BuildConfig.DEBUG.
        client(withLogging = false).callServer()

        assertTrue(logger.lines.isEmpty())
    }
}
