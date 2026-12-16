package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.domain.model.AiError
import kotlinx.serialization.SerializationException
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Test
import retrofit2.HttpException
import retrofit2.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/** The mapper is a pure function of the throwable, so plain unit tests cover every rule. */
class OpenAiErrorMapperTest {
    private val mapper = OpenAiErrorMapper(createJson())

    /** The same HttpException Retrofit throws for a non-2xx reply with this status and body. */
    private fun http(
        code: Int,
        body: String = "",
    ): HttpException = HttpException(Response.error<Any>(code, body.toResponseBody("application/json".toMediaType())))

    private fun errorBody(
        message: String,
        code: String?,
    ): String {
        val codeJson = if (code == null) "null" else "\"$code\""
        return """{"error":{"message":"$message","type":"some_type","param":null,"code":$codeJson}}"""
    }

    @Test
    fun `401 is an invalid key`() {
        assertEquals(AiError.InvalidApiKey, mapper.map(http(401, errorBody("Incorrect API key", "invalid_api_key"))))
    }

    @Test
    fun `429 with insufficient_quota is quota exceeded`() {
        val error = mapper.map(http(429, errorBody("You exceeded your current quota", "insufficient_quota")))

        assertEquals(AiError.QuotaExceeded, error)
    }

    @Test
    fun `429 with another code is rate limited`() {
        val error = mapper.map(http(429, errorBody("Rate limit reached for requests", "rate_limit_exceeded")))

        assertEquals(AiError.RateLimited, error)
    }

    @Test
    fun `429 without a readable body is rate limited`() {
        assertEquals(AiError.RateLimited, mapper.map(http(429, "Too Many Requests")))
    }

    @Test
    fun `500 is a server error with its code`() {
        assertEquals(AiError.Server(500), mapper.map(http(500, errorBody("Internal error", null))))
    }

    @Test
    fun `503 is a server error with its code`() {
        assertEquals(AiError.Server(503), mapper.map(http(503)))
    }

    @Test
    fun `400 is an invalid response that keeps the provider message`() {
        val message = "Unsupported value: 'temperature' does not support 0.2 with this model."

        val error = mapper.map(http(400, errorBody(message, "unsupported_value")))

        assertEquals(AiError.InvalidResponse(detail = message), error)
    }

    @Test
    fun `404 model_not_found keeps the hint to fix the model`() {
        val message = "The model `gpt-x` does not exist or you do not have access to it."

        val error = mapper.map(http(404, errorBody(message, "model_not_found")))

        assertEquals(AiError.InvalidResponse(detail = message), error)
    }

    @Test
    fun `400 without a readable body is an invalid response with no detail`() {
        assertEquals(AiError.InvalidResponse(detail = null), mapper.map(http(400, "<html>Bad Request</html>")))
    }

    @Test
    fun `socket timeout is a timeout`() {
        assertEquals(AiError.Timeout, mapper.map(SocketTimeoutException("timeout")))
    }

    @Test
    fun `whole-call timeout is a timeout`() {
        // OkHttp's callTimeout fails the call with a plain InterruptedIOException("timeout").
        assertEquals(AiError.Timeout, mapper.map(InterruptedIOException("timeout")))
    }

    @Test
    fun `unknown host is no network`() {
        assertEquals(AiError.NoNetwork, mapper.map(UnknownHostException("api.openai.com")))
    }

    @Test
    fun `refused connection is no network`() {
        assertEquals(AiError.NoNetwork, mapper.map(ConnectException("Failed to connect")))
    }

    @Test
    fun `unparseable success body is an invalid response`() {
        assertEquals(AiError.InvalidResponse(detail = null), mapper.map(SerializationException("Unexpected JSON")))
    }

    @Test
    fun `an unexpected exception is still a typed error`() {
        assertEquals(AiError.InvalidResponse(detail = null), mapper.map(IllegalStateException("boom")))
    }

    // Streaming (Phase 3): the same rules for statuses that arrive before the stream starts.

    @Test
    fun `stream 401 is an invalid key`() {
        val error = mapper.map(OpenAiHttpException(401, errorBody("Bad key", "invalid_api_key")))

        assertEquals(AiError.InvalidApiKey, error)
    }

    @Test
    fun `stream 429 with insufficient_quota is quota exceeded`() {
        val error = mapper.map(OpenAiHttpException(429, errorBody("No credit", "insufficient_quota")))

        assertEquals(AiError.QuotaExceeded, error)
    }

    @Test
    fun `stream 429 with another code is rate limited`() {
        val error = mapper.map(OpenAiHttpException(429, errorBody("Slow down", "rate_limit_exceeded")))

        assertEquals(AiError.RateLimited, error)
    }

    @Test
    fun `stream 503 without a body is a server error`() {
        assertEquals(AiError.Server(503), mapper.map(OpenAiHttpException(503, errorBody = null)))
    }

    @Test
    fun `a stream that goes silent is a timeout`() {
        assertEquals(AiError.Timeout, mapper.map(SocketTimeoutException("timeout")))
    }

    @Test
    fun `a stream that drops midway is no network`() {
        assertEquals(AiError.NoNetwork, mapper.map(IOException("unexpected end of stream")))
    }

    @Test
    fun `a reply that is not an event stream is an invalid response`() {
        val error = mapper.map(IllegalStateException("Invalid content-type: application/json"))

        assertEquals(AiError.InvalidResponse(detail = null), error)
    }

    @Test
    fun `an error object inside the stream keeps its message`() {
        val error = mapper.map(OpenAiStreamErrorException(OpenAiErrorDto(message = "The server had an error")))

        assertEquals(AiError.InvalidResponse(detail = "The server had an error"), error)
    }
}
