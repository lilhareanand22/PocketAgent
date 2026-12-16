package com.example.pocketagent.presentation.structuredoutput

import androidx.annotation.StringRes
import com.example.pocketagent.R

/**
 * Everything the StructuredOutput screen draws. Placeholder for now; Phase 5 adds the real state
 * for JSON-schema structured responses.
 */
data class StructuredOutputUiState(
    @param:StringRes val titleRes: Int = R.string.structured_title,
    @param:StringRes val descriptionRes: Int = R.string.structured_description,
    val phase: Int = 5,
)
