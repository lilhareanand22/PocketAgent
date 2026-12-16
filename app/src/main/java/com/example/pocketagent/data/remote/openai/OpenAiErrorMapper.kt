package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.domain.model.AiError
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject

/**
 * Turns anything thrown by an OpenAI call, one-shot or streamed, into exactly one [AiError]
 * (Phase 2 design D6, Phase 3 design D4).
 *
 * All mapping lives in this one class, so the rules are tested in one place and each caller
 * only needs a single `catch`. It never rethrows and never keeps the exception, so stack
 * traces and raw bodies cannot reach the UI.
 *
 * Callers must rethrow `CancellationException` before calling this: cancellation is not an
 * error, it is how Clear and Stop end a pending request.
 */
class OpenAiErrorMapper
    @Inject
    constructor(
        private val json: Json,
    ) {
        fun map(throwable: Throwable): AiError =
            when (throwable) {
                // One-shot (Retrofit) and streamed (EventSource) HTTP statuses share one rule set.
                is HttpException -> mapHttp(throwable.code(), throwable.response()?.errorBody()?.string())

                is OpenAiHttpException -> mapHttp(throwable.code, throwable.errorBody)

                // A stream that sent an {"error": {...}} object instead of a chunk.
                is OpenAiStreamErrorException -> AiError.InvalidResponse(detail = throwable.error.message)

                // Checked before IOException, because both are IOExceptions. This covers
                // SocketTimeoutException (connect, read or write timeout; while streaming, a read
                // timeout means no data arrived for too long) and the InterruptedIOException OkHttp
                // throws when the whole-call timeout expires.
                is InterruptedIOException -> AiError.Timeout

                // UnknownHostException (offline or DNS), ConnectException, a dropped connection,
                // including one that drops in the middle of a stream.
                is IOException -> AiError.NoNetwork

                // HTTP 200 whose body (or one stream chunk) does not match the DTOs.
                is SerializationException -> AiError.InvalidResponse(detail = null)

                // Anything unexpected, such as okhttp-sse's "Invalid content-type" when the reply
                // is not an event stream, is still a typed error instead of a crash.
                else -> AiError.InvalidResponse(detail = null)
            }

        /** The rules for a non-2xx [code]; [errorBody] is OpenAI's `{"error": {...}}` JSON, if any. */
        fun mapHttp(
            code: Int,
            errorBody: String?,
        ): AiError =
            when {
                code == HTTP_UNAUTHORIZED -> {
                    AiError.InvalidApiKey
                }

                // OpenAI uses 429 for two different problems; only the body's code tells them apart.
                code == HTTP_TOO_MANY_REQUESTS -> {
                    if (parse(errorBody)?.code == INSUFFICIENT_QUOTA) {
                        AiError.QuotaExceeded
                    } else {
                        AiError.RateLimited
                    }
                }

                code >= HTTP_SERVER_ERROR -> {
                    AiError.Server(code)
                }

                // Other 4xx: keep the provider's message, for example "The model ... does not exist".
                else -> {
                    AiError.InvalidResponse(detail = parse(errorBody)?.message)
                }
            }

        /** Reads OpenAI's `{"error": {...}}` body, or null when it is missing or not that shape. */
        private fun parse(body: String?): OpenAiErrorDto? {
            if (body.isNullOrBlank()) return null
            return try {
                json.decodeFromString<OpenAiErrorResponse>(body).error
            } catch (_: SerializationException) {
                null
            }
        }

        private companion object {
            const val HTTP_UNAUTHORIZED = 401
            const val HTTP_TOO_MANY_REQUESTS = 429
            const val HTTP_SERVER_ERROR = 500
            const val INSUFFICIENT_QUOTA = "insufficient_quota"
        }
    }

/** A non-2xx reply to a streaming request; the stream never started. */
class OpenAiHttpException(
    val code: Int,
    /** OpenAI's error JSON. Never shown or logged: only [OpenAiErrorMapper] reads it. */
    val errorBody: String?,
) : IOException("HTTP $code")

/** An `{"error": {...}}` object that arrived inside a stream instead of a chunk. */
class OpenAiStreamErrorException(
    val error: OpenAiErrorDto,
) : IOException("Stream error")
