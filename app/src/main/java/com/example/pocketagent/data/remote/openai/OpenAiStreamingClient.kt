package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.core.config.AppConfig
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.channels.onFailure
import kotlinx.coroutines.channels.trySendBlocking
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.sse.EventSource
import okhttp3.sse.EventSourceListener
import java.io.IOException
import javax.inject.Inject

/**
 * Streams a Chat Completions reply as server-sent events (Phase 3, design D2).
 *
 * The wire format: OpenAI answers with `Content-Type: text/event-stream` and sends one event
 * per chunk, `data: {json}` followed by a blank line, and finally `data: [DONE]`. okhttp-sse
 * splits the stream into events and calls [EventSourceListener]; this class bridges those
 * callbacks into a cold [Flow] with `callbackFlow`:
 * - nothing happens until the flow is collected; each collection opens its own request;
 * - cancelling the collector (Stop, Clear) runs `awaitClose`, which cancels the HTTP call.
 */
class OpenAiStreamingClient
    @Inject
    constructor(
        private val eventSourceFactory: EventSource.Factory,
        private val json: Json,
        private val appConfig: AppConfig,
    ) {
        /**
         * Emits each chunk in order and completes after `[DONE]`. Fails with
         * [OpenAiHttpException] for a non-2xx status, [OpenAiStreamErrorException] for an error
         * object in the stream, an `IllegalArgumentException` for an unreadable chunk, or the
         * network's `IOException`. [OpenAiErrorMapper] turns each of these into an `AiError`.
         */
        fun stream(request: ChatCompletionRequest): Flow<ChatCompletionChunk> =
            callbackFlow {
                val listener =
                    object : EventSourceListener() {
                        override fun onEvent(
                            eventSource: EventSource,
                            id: String?,
                            type: String?,
                            data: String,
                        ) {
                            if (data.trim() == DONE) {
                                channel.close()
                                return
                            }
                            try {
                                val chunk = decode(data)
                                // Called on OkHttp's reader thread: wait for room instead of dropping a
                                // chunk when the collector is slow. If the flow was cancelled, stop reading.
                                // trySendBlocking returns a result and does not throw, so the catches
                                // below only see decode failures.
                                trySendBlocking(chunk).onFailure { eventSource.cancel() }
                            } catch (e: IllegalArgumentException) {
                                // SerializationException is an IllegalArgumentException.
                                channel.close(e)
                                eventSource.cancel()
                            } catch (e: OpenAiStreamErrorException) {
                                channel.close(e)
                                eventSource.cancel()
                            }
                        }

                        override fun onFailure(
                            eventSource: EventSource,
                            t: Throwable?,
                            response: Response?,
                        ) {
                            // After Stop or Clear the channel is already closed, so this is a no-op.
                            channel.close(failureCause(t, response))
                        }

                        override fun onClosed(eventSource: EventSource) {
                            // The server ended the stream without [DONE]: treat it as a normal end.
                            channel.close()
                        }
                    }
                val eventSource = eventSourceFactory.newEventSource(httpRequest(request), listener)
                awaitClose { eventSource.cancel() }
            }

        private fun httpRequest(request: ChatCompletionRequest): Request {
            val body = json.encodeToString(ChatCompletionRequest.serializer(), request)
            return Request
                .Builder()
                .url(appConfig.openAiBaseUrl.toHttpUrl().resolve(CHAT_COMPLETIONS_PATH)!!)
                .header("Accept", EVENT_STREAM)
                .post(body.toRequestBody(JSON_MEDIA_TYPE))
                .build()
        }

        private fun decode(data: String): ChatCompletionChunk {
            val element: JsonObject = json.parseToJsonElement(data).jsonObject
            if (ERROR_KEY in element) {
                val error = json.decodeFromJsonElement(OpenAiErrorResponse.serializer(), element).error
                throw OpenAiStreamErrorException(error)
            }
            return json.decodeFromJsonElement(ChatCompletionChunk.serializer(), element)
        }

        /** An HTTP error status carries its body for the mapper; anything else keeps its cause. */
        private fun failureCause(
            t: Throwable?,
            response: Response?,
        ): Throwable =
            if (response != null && !response.isSuccessful) {
                // The body is still open inside this callback; read it now.
                OpenAiHttpException(response.code, runCatching { response.body.string() }.getOrNull())
            } else {
                t ?: IOException("The stream failed")
            }

        private companion object {
            const val CHAT_COMPLETIONS_PATH = "chat/completions"
            const val DONE = "[DONE]"
            const val ERROR_KEY = "error"
            const val EVENT_STREAM = "text/event-stream"
            val JSON_MEDIA_TYPE = "application/json".toMediaType()
        }
    }
