package com.example.pocketagent.presentation.structuredoutput

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.presentation.components.canRetry

/** What one Triage tap sent, kept so Retry resends exactly that (spec "Provider failures and retry"). */
data class TriageRequest(
    val ticket: String,
    val mode: OutputMode,
)

/**
 * Everything the Structured screen draws (Phase 5, design D7). One immutable value, replaced with
 * `copy(...)` by the ViewModel, as on the Chat and Agent screens.
 */
data class StructuredOutputUiState(
    /** The ticket being typed; it stays after Triage so it can be sent again in another mode. */
    val ticket: String = "",
    /** The mode the next Triage uses. Strict schema is the default (spec "Output mode selection"). */
    val mode: OutputMode = OutputMode.STRICT_SCHEMA,
    val isRunning: Boolean = false,
    /** The last reply's outcome. It carries its own mode, so changing [mode] does not relabel it. */
    val outcome: TriageOutcome? = null,
    /** Why the last request failed; shown instead of [outcome] until dismissed or retried. */
    val failure: AiError? = null,
    /** The request behind [outcome] or [failure]. */
    val lastRequest: TriageRequest? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
) {
    /** Triage is enabled only with a key, a non-blank ticket and no request in progress. */
    val canTriage: Boolean get() = isConfigured && ticket.isNotBlank() && !isRunning

    /**
     * Retry is offered after a failure retrying can fix, or after a cut-off reply (spec "Cut-off
     * reply"). A schema mismatch has no Retry: sending again is just another Triage tap.
     */
    val canRetry: Boolean
        get() {
            if (isRunning || lastRequest == null) return false
            val error = failure
            return if (error != null) error.canRetry else outcome is TriageOutcome.CutOff
        }
}
