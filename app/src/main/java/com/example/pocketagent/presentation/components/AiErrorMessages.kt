package com.example.pocketagent.presentation.components

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.pocketagent.R
import com.example.pocketagent.domain.model.AiError

/**
 * The plain-language message for each [AiError] kind (spec ai-error-handling, design D8).
 * `when` over the sealed interface has no `else`, so a new error kind will not compile until
 * it gets a message here.
 */
@StringRes
fun AiError.messageRes(): Int =
    when (this) {
        AiError.MissingApiKey -> R.string.ai_error_missing_key
        AiError.InvalidApiKey -> R.string.ai_error_invalid_key
        AiError.RateLimited -> R.string.ai_error_rate_limited
        AiError.QuotaExceeded -> R.string.ai_error_quota_exceeded
        AiError.Timeout -> R.string.ai_error_timeout
        AiError.NoNetwork -> R.string.ai_error_no_network
        is AiError.Server -> R.string.ai_error_server
        is AiError.InvalidResponse -> R.string.ai_error_invalid_response
    }

/** Retrying cannot fix a missing or rejected key, so those errors offer no Retry. */
val AiError.canRetry: Boolean
    get() = this !is AiError.MissingApiKey && this !is AiError.InvalidApiKey

/** The plain-language message for [error], with the HTTP status filled in for a server error. */
@Composable
fun aiErrorMessage(error: AiError): String =
    if (error is AiError.Server) {
        stringResource(error.messageRes(), error.code)
    } else {
        stringResource(error.messageRes())
    }
