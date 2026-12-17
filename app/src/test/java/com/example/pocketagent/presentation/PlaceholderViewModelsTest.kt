package com.example.pocketagent.presentation

import com.example.pocketagent.R
import com.example.pocketagent.presentation.evaluation.EvaluationViewModel
import com.example.pocketagent.presentation.guardrails.GuardrailsViewModel
import com.example.pocketagent.presentation.structuredoutput.StructuredOutputViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Initial state of the three placeholder ViewModels (Chat and Agent have their own ViewModel
 * tests since Phases 2 and 4). Plain JVM tests: the ViewModels have no dependencies yet and read their state
 * straight from `uiState.value`.
 */
class PlaceholderViewModelsTest {
    @Test
    fun `structured output starts with its title and phase 5`() {
        val state = StructuredOutputViewModel().uiState.value

        assertEquals(R.string.structured_title, state.titleRes)
        assertEquals(R.string.structured_description, state.descriptionRes)
        assertEquals(5, state.phase)
    }

    @Test
    fun `guardrails starts with its title and phase 6`() {
        val state = GuardrailsViewModel().uiState.value

        assertEquals(R.string.guardrails_title, state.titleRes)
        assertEquals(R.string.guardrails_description, state.descriptionRes)
        assertEquals(6, state.phase)
    }

    @Test
    fun `evaluation starts with its title and phase 7`() {
        val state = EvaluationViewModel().uiState.value

        assertEquals(R.string.evaluation_title, state.titleRes)
        assertEquals(R.string.evaluation_description, state.descriptionRes)
        assertEquals(7, state.phase)
    }
}
