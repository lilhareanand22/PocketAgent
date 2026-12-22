package com.example.pocketagent.presentation

import com.example.pocketagent.R
import com.example.pocketagent.presentation.evaluation.EvaluationViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Initial state of the last placeholder ViewModel (Chat, Agent, Structured and Guardrails have
 * their own ViewModel tests since Phases 2, 4, 5 and 6). A plain JVM test: the ViewModel has no
 * dependencies yet and its state is read straight from `uiState.value`.
 */
class PlaceholderViewModelsTest {
    @Test
    fun `evaluation starts with its title and phase 7`() {
        val state = EvaluationViewModel().uiState.value

        assertEquals(R.string.evaluation_title, state.titleRes)
        assertEquals(R.string.evaluation_description, state.descriptionRes)
        assertEquals(7, state.phase)
    }
}
