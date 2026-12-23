package com.example.pocketagent.presentation.guardrails

import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.model.ToolPolicy
import com.example.pocketagent.presentation.components.canRetryCheck

/**
 * Everything the Guardrails inspector draws (Phase 6, design D8): the question being typed, the
 * last guard report, and which agent tools ask for confirmation.
 */
data class GuardrailsUiState(
    val input: String = "",
    /** True while the guards run; the judge may take a few seconds. */
    val isChecking: Boolean = false,
    /** The last check's result, replaced by the next one. */
    val report: GuardReport? = null,
    /** The question the last check ran on, so Retry checks the same text. */
    val lastChecked: String? = null,
    /** False when no API key is configured: shows the missing-key banner. */
    val isConfigured: Boolean = true,
    /** Every agent tool and whether it asks for confirmation. */
    val policies: List<ToolPolicy> = emptyList(),
) {
    val canCheck: Boolean get() = input.isNotBlank() && !isChecking

    /** Retry when the judge gave no verdict for a reason that checking again can fix. */
    val canRetry: Boolean
        get() = !isChecking && lastChecked != null && report?.decision?.canRetryCheck == true
}
