package com.example.pocketagent.presentation.agent

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The stateless [AgentScreen] under Robolectric: each test draws one [AgentUiState] and checks
 * what is shown and which callbacks are called (spec agent-tool-calling).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class AgentScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val searchCall = ToolCall("call_1", "search_products", """{"query":"phone"}""")
    private val searchStep = ToolStep(searchCall, ToolOutcome.Success("{}", "Found 3 products"))
    private val missingCall = ToolCall("call_2", "get_user", """{"id":999}""")
    private val missingStep =
        ToolStep(missingCall, ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "User 999 was not found."))

    private val answered = AgentTurn("Find me a phone", listOf(searchStep), "The iPhone 5s costs $199.99.")

    private fun show(state: AgentUiState) {
        composeRule.setContent {
            PocketAgentTheme {
                AgentScreen(
                    uiState = state,
                    onInputChange = { calls += "input:$it" },
                    onSend = { calls += "send" },
                    onRetry = { calls += "retry" },
                    onDismissError = { calls += "dismiss" },
                    onClear = { calls += "clear" },
                )
            }
        }
    }

    private fun node(text: String) = composeRule.onNodeWithText(text)

    private fun sendButton() = composeRule.onNodeWithContentDescription("Send")

    @Test
    fun `an empty conversation shows the title and the hint`() {
        show(AgentUiState())

        node("AI Agent").assertIsDisplayed()
        composeRule.onNodeWithTag(AGENT_EMPTY_TAG).assertIsDisplayed()
        sendButton().assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Clear conversation").assertIsNotEnabled()
    }

    @Test
    fun `a turn shows the question, a collapsed step card and the answer`() {
        show(AgentUiState(turns = listOf(answered)))

        node("Find me a phone").assertIsDisplayed()
        node("search_products").assertIsDisplayed()
        node("Found 3 products").assertIsDisplayed()
        node("The iPhone 5s costs $199.99.").assertIsDisplayed()
        node("Arguments").assertDoesNotExist()
    }

    @Test
    fun `tapping a step card shows the arguments the model sent`() {
        show(AgentUiState(turns = listOf(answered)))

        composeRule.onNodeWithTag(agentStepTag("call_1")).performClick()

        node("Arguments").assertIsDisplayed()
        composeRule.onNodeWithText(""""query": "phone"""", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a failed step is marked and shows its error, and its details when expanded`() {
        show(AgentUiState(turns = listOf(AgentTurn("Who is user 999?", listOf(missingStep), "No such user."))))

        node("Failed").assertIsDisplayed()
        node("User 999 was not found.").assertIsDisplayed()

        composeRule.onNodeWithTag(agentStepTag("call_2")).performClick()
        node("Error").assertIsDisplayed()
        composeRule.onNodeWithText(""""id": 999""", substring = true).assertIsDisplayed()
    }

    @Test
    fun `while thinking the progress row shows and send is disabled`() {
        show(AgentUiState(turns = listOf(AgentTurn("Hi")), input = "Next", progress = AgentProgress.Thinking))

        node("Thinking…").assertIsDisplayed()
        sendButton().assertIsNotEnabled()
    }

    @Test
    fun `while a tool runs the progress row names it, after the finished steps`() {
        val running = AgentTurn("Find me a phone", listOf(searchStep))
        show(AgentUiState(turns = listOf(running), progress = AgentProgress.RunningTool("get_user")))

        node("Running get_user…").assertIsDisplayed()
        node("search_products").assertIsDisplayed()
    }

    @Test
    fun `a provider failure uses the shared message with retry and dismiss`() {
        val turns = listOf(AgentTurn("Hi", listOf(searchStep)))
        val state = AgentUiState(turns = turns, failure = AgentFailure.Provider(AiError.Timeout))
        show(state)

        composeRule.onNodeWithTag(AGENT_ERROR_TAG).assertIsDisplayed()
        node("search_products").assertIsDisplayed()
        node("Retry").performClick()
        node("Dismiss").performClick()
        assertEquals(listOf("retry", "dismiss"), calls)
    }

    @Test
    fun `an invalid key offers no retry`() {
        show(AgentUiState(turns = listOf(AgentTurn("Hi")), failure = AgentFailure.Provider(AiError.InvalidApiKey)))

        composeRule.onNodeWithTag(AGENT_ERROR_TAG).assertIsDisplayed()
        node("Retry").assertDoesNotExist()
    }

    @Test
    fun `the step limit has its own message and can be retried`() {
        show(AgentUiState(turns = listOf(AgentTurn("Loop")), failure = AgentFailure.StepLimitReached(5)))

        composeRule.onNodeWithText("stopped after 5 steps", substring = true).assertIsDisplayed()
        node("Retry").performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun `a missing key shows the banner`() {
        show(AgentUiState(isConfigured = false))

        composeRule.onNodeWithTag(AGENT_MISSING_KEY_TAG).assertIsDisplayed()
    }

    @Test
    fun `typing, send and clear call back`() {
        show(AgentUiState(turns = listOf(answered), input = "Who is user 5?"))

        composeRule.onNodeWithTag(AGENT_INPUT_TAG).performTextInput("!")
        sendButton().assertIsEnabled().performClick()
        composeRule.onNodeWithContentDescription("Clear conversation").performClick()

        // Where the typed text lands depends on the cursor; only the callback matters here.
        assertTrue(calls.first().startsWith("input:") && calls.first().contains("!"))
        assertEquals(listOf("send", "clear"), calls.drop(1))
    }
}
