package com.example.pocketagent.data.remote.openai

import com.example.pocketagent.domain.model.AiError
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import retrofit2.HttpException
import java.io.IOException
import java.io.InterruptedIOException
import javax.inject.Inject

/**
 * Turns anything thrown by an [OpenAiApi] call into exactly one [AiError] (design D6).
 *
 * All mapping lives in this one function, so the rules are tested in one place and the
 * repository only needs a single `catch`. It never rethrows and never keeps the exception,
 * so stack traces and raw bodies cannot reach the UI.
 *
 * Callers must rethrow `CancellationException` before calling this: cancellation is not an
 * error, it is how Clear stops a pending request.
 */
class OpenAiErrorMapper
    @Inject
    constructor(
        private val json: Json,
    ) {
        fun map(throwable: Throwable): AiError =
            when (throwable) {
                is HttpException -> mapHttp(throwable)

                // Checked before IOException, because both are IOExceptions. This covers
                // SocketTimeoutException (connect, read or write timeout) and the
                // InterruptedIOException OkHttp throws when the whole-call timeout expires.
                is InterruptedIOException -> AiError.Timeout

                // UnknownHostException (offline or DNS), ConnectException, a dropped connection...
                is IOException -> AiError.NoNetwork

                // HTTP 200 whose body does not match the DTOs.
                is SerializationException -> AiError.InvalidResponse(detail = null)

                // Anything unexpected is still reported as a typed error instead of crashing.
                else -> AiError.InvalidResponse(detail = null)
            }

        private fun mapHttp(exception: HttpException): AiError {
            val code = exception.code()
            return when {
                code == HTTP_UNAUTHORIZED -> {
                    AiError.InvalidApiKey
                }

                // OpenAI uses 429 for two different problems; only the body's code tells them apart.
                code == HTTP_TOO_MANY_REQUESTS -> {
                    if (errorBody(exception)?.code == INSUFFICIENT_QUOTA) {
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
                    AiError.InvalidResponse(detail = errorBody(exception)?.message)
                }
            }
        }

        /** Reads OpenAI's `{"error": {...}}` body, or null when it is missing or not that shape. */
        private fun errorBody(exception: HttpException): OpenAiErrorDto? {
            val body = exception.response()?.errorBody()?.string() ?: return null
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
