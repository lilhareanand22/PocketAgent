package com.example.pocketagent.domain.model

/**
 * Every way a call to the AI provider can fail (spec ai-error-handling, design D2).
 *
 * A sealed interface is a closed set: a `when (error)` over it must handle every kind, and the
 * compiler checks that. So adding a kind later forces each screen to decide how to show it.
 * The types carry no exception and no response body, so nothing secret can reach the UI.
 */
sealed interface AiError {
    /** No OpenAI API key is configured in `local.properties`; no request was made. */
    data object MissingApiKey : AiError

    /** HTTP 401: the provider rejected the key. */
    data object InvalidApiKey : AiError

    /** HTTP 429 for too many requests or tokens per minute: waiting and retrying helps. */
    data object RateLimited : AiError

    /** HTTP 429 with code `insufficient_quota`: the account has no credit; retrying does not help. */
    data object QuotaExceeded : AiError

    /** The provider did not answer within the configured timeout. */
    data object Timeout : AiError

    /** The request could not reach the provider (offline, DNS failure, connection refused). */
    data object NoNetwork : AiError

    /** HTTP 5xx: a problem on the provider's side. */
    data class Server(
        val code: Int,
    ) : AiError

    /**
     * The reply could not be used: unparseable JSON, no reply text, or another 4xx such as an
     * unsupported parameter or `model_not_found`. [detail] is the provider's message, if any.
     */
    data class InvalidResponse(
        val detail: String? = null,
    ) : AiError
}
