package com.example.pocketagent.presentation

import com.example.pocketagent.R
import com.example.pocketagent.presentation.agent.AgentViewModel
import com.example.pocketagent.presentation.chat.ChatViewModel
import com.example.pocketagent.presentation.evaluation.EvaluationViewModel
import com.example.pocketagent.presentation.guardrails.GuardrailsViewModel
import com.example.pocketagent.presentation.structuredoutput.StructuredOutputViewModel
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Initial state of the five placeholder ViewModels. Plain JVM tests: the ViewModels have
 * no dependencies yet and read their state straight from `uiState.value`.
 */
class PlaceholderViewModelsTest {
    @Test
    fun `chat starts with its title, phase 2 and an empty input`() {
        val state = ChatViewModel().uiState.value

        assertEquals(R.string.chat_title, state.titleRes)
        assertEquals(R.string.chat_description, state.descriptionRes)
        assertEquals(2, state.phase)
        assertEquals("", state.input)
    }

    @Test
    fun `agent starts with its title and phase 4`() {
        val state = AgentViewModel().uiState.value

        assertEquals(R.string.agent_title, state.titleRes)
        assertEquals(R.string.agent_description, state.descriptionRes)
        assertEquals(4, state.phase)
    }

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

    @Test
    fun `chat input change updates the state`() {
        val viewModel = ChatViewModel()

        viewModel.onInputChange("Show me all products")

        assertEquals("Show me all products", viewModel.uiState.value.input)
    }
}
