package com.example.pocketagent.domain.model

/**
 * The outcome of an AI call: either a value or a typed [AiError] (design D2).
 *
 * Unlike `kotlin.Result`, whose failure is an untyped `Throwable`, the failure here is one of
 * the closed set of [AiError] kinds, so `when (result)` can show the right message for each.
 * `out T` plus `AiResult<Nothing>` lets one [Failure] value stand for any result type.
 */
sealed interface AiResult<out T> {
    data class Success<T>(
        val value: T,
    ) : AiResult<T>

    data class Failure(
        val error: AiError,
    ) : AiResult<Nothing>
}
