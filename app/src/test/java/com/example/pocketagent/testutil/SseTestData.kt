package com.example.pocketagent.testutil

import mockwebserver3.MockResponse
import mockwebserver3.MockResponseBody
import mockwebserver3.SocketEffect
import okio.BufferedSink
import java.io.IOException
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Builds server-sent event text and MockWebServer responses for streaming tests. */
object SseTestData {
    private const val MISSING_BYTES = 1_000L

    /** One SSE event: a `data:` line and the blank line that ends the event. */
    fun event(data: String): String = "data: $data\n\n"

    val DONE: String = event("[DONE]")

    /** One chunk with a single choice; [delta] and [finishReason] are raw JSON. */
    private fun choiceChunk(
        delta: String,
        finishReason: String,
    ): String = event("""{"id":"c1","choices":[{"index":0,"delta":$delta,"finish_reason":$finishReason}]}""")

    fun textChunk(text: String): String = choiceChunk(delta = """{"content":"$text"}""", finishReason = "null")

    val ROLE_CHUNK: String =
        event("""{"id":"c1","choices":[{"index":0,"delta":{"role":"assistant","content":""},"finish_reason":null}]}""")

    fun finishChunk(reason: String): String = choiceChunk(delta = "{}", finishReason = "\"$reason\"")

    val USAGE_CHUNK: String =
        event("""{"id":"c1","choices":[],"usage":{"prompt_tokens":9,"completion_tokens":3,"total_tokens":12}}""")

    /** A complete streamed reply made of [parts], ending with `stop`, usage and `[DONE]`. */
    fun reply(vararg parts: String): String =
        ROLE_CHUNK + parts.joinToString("") { textChunk(it) } + finishChunk("stop") + USAGE_CHUNK + DONE

    /** A 200 `text/event-stream` response with a fixed body. */
    fun streamResponse(body: String): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "text/event-stream")
            .body(body)
            .build()

    /**
     * A 200 `text/event-stream` response that promises more bytes than it sends: it writes
     * [first] and then closes the socket, so to the client the connection drops mid-stream.
     */
    fun droppedStreamResponse(first: String): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "text/event-stream")
            .body(
                object : MockResponseBody {
                    override val contentLength: Long = first.length + MISSING_BYTES

                    override fun writeTo(sink: BufferedSink) {
                        sink.writeUtf8(first).flush()
                    }
                },
            ).onResponseEnd(SocketEffect.CloseSocket())
            .build()

    /** A 200 `text/event-stream` response whose body is written by [body] (chunked). */
    fun streamResponse(body: MockResponseBody): MockResponse =
        MockResponse
            .Builder()
            .code(200)
            .addHeader("Content-Type", "text/event-stream")
            .body(body)
            .build()
}

/**
 * A streamed body that writes [first], then waits until the test calls [release] before writing
 * [rest]. So a test can prove it received [first] while the server had not sent [rest] yet.
 */
class GatedSseBody(
    private val first: String,
    private val rest: String,
) : MockResponseBody {
    private val gate = CountDownLatch(1)

    /** True once the server has written [rest]. */
    @Volatile
    var restWritten: Boolean = false
        private set

    override val contentLength: Long = -1

    override fun writeTo(sink: BufferedSink) {
        sink.writeUtf8(first).flush()
        if (!gate.await(GATE_TIMEOUT_SECONDS, TimeUnit.SECONDS)) throw IOException("test never released the gate")
        sink.writeUtf8(rest).flush()
        restWritten = true
    }

    fun release() = gate.countDown()

    private companion object {
        const val GATE_TIMEOUT_SECONDS = 10L
    }
}

/**
 * A streamed body that writes [first], then keeps writing filler comments until a write fails
 * because the client closed the connection. [clientClosed] tells the test that it happened.
 */
class UntilClosedSseBody(
    private val first: String,
) : MockResponseBody {
    val clientClosed = CountDownLatch(1)

    override val contentLength: Long = -1

    override fun writeTo(sink: BufferedSink) {
        sink.writeUtf8(first).flush()
        try {
            repeat(MAX_WRITES) {
                // Lines starting with ":" are SSE comments, which clients ignore.
                sink.writeUtf8(": keep-alive ${"x".repeat(FILLER_SIZE)}\n\n").flush()
                Thread.sleep(WRITE_PAUSE_MILLIS)
            }
        } catch (e: IOException) {
            clientClosed.countDown()
            throw e
        }
    }

    private companion object {
        const val MAX_WRITES = 500
        const val FILLER_SIZE = 1024
        const val WRITE_PAUSE_MILLIS = 10L
    }
}

/** A streamed body that writes [first] and then stays silent for [silenceMillis]. */
class SilentAfterSseBody(
    private val first: String,
    private val silenceMillis: Long,
) : MockResponseBody {
    override val contentLength: Long = -1

    override fun writeTo(sink: BufferedSink) {
        sink.writeUtf8(first).flush()
        Thread.sleep(silenceMillis)
    }
}
