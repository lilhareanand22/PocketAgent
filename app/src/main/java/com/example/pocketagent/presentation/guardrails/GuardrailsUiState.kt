package com.example.pocketagent.presentation.guardrails

import androidx.annotation.StringRes
import com.example.pocketagent.R

/**
 * Everything the Guardrails screen draws. Placeholder for now; Phase 6 adds the real state
 * for validation and confirmation of AI actions.
 */
data class GuardrailsUiState(
    @param:StringRes val titleRes: Int = R.string.guardrails_title,
    @param:StringRes val descriptionRes: Int = R.string.guardrails_description,
    val phase: Int = 6,
)
