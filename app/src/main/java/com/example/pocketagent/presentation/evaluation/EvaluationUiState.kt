package com.example.pocketagent.presentation.evaluation

import androidx.annotation.StringRes
import com.example.pocketagent.R

/**
 * Everything the Evaluation screen draws. Placeholder for now; Phase 7 adds the real state
 * for deterministic evaluation of AI behavior.
 */
data class EvaluationUiState(
    @param:StringRes val titleRes: Int = R.string.evaluation_title,
    @param:StringRes val descriptionRes: Int = R.string.evaluation_description,
    val phase: Int = 7,
)
