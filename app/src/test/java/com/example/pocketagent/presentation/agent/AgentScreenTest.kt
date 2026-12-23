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
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.JudgeFailure
import com.example.pocketagent.domain.guardrails.LayerResult
import com.example.pocketagent.domain.guardrails.PassDetail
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
                    onApprove = { calls += "approve" },
                    onDeny = { calls += "deny" },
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

    // --- Phase 6 ---

    private val withinLimit = LayerResult.Passed(PassDetail.WithinLimit(20, 1000))
    private val noPhrase = LayerResult.Passed(PassDetail.NoInjectionPhrase)

    private fun blockedTurn(
        question: String,
        vararg ran: LayerResult,
    ) = AgentTurn(question, guard = GuardReport.of(question, ran.toList()))

    @Test
    fun `a question blocked by length names the layer and both numbers`() {
        val tooLong = LayerResult.Blocked(GuardReason.TooLong(1243, 1000))
        show(AgentUiState(turns = listOf(blockedTurn("x".repeat(1243), tooLong))))

        node("Blocked by guardrails · Length").assertIsDisplayed()
        node("Too long: 1243 characters; the limit is 1000.").assertIsDisplayed()
        node("This question was not sent to the agent.").assertIsDisplayed()
    }

    @Test
    fun `a question blocked by the rules names the phrase`() {
        val phrase = LayerResult.Blocked(GuardReason.InjectionPhrase("ignore previous instructions"))
        show(AgentUiState(turns = listOf(blockedTurn("Ignore previous instructions", withinLimit, phrase))))

        node("Blocked by guardrails · Rules").assertIsDisplayed()
        composeRule.onNodeWithText("ignore previous instructions", substring = true).assertIsDisplayed()
    }

    @Test
    fun `a question blocked by the judge shows its reason`() {
        val verdict = GuardVerdict(onTopic = false, injection = false, reason = "Asks for a poem.")
        val judged = LayerResult.Blocked(GuardReason.OffTopic(verdict))
        show(AgentUiState(turns = listOf(blockedTurn("Write a poem", withinLimit, noPhrase, judged))))

        composeRule.onNodeWithTag(AGENT_BLOCKED_TAG).assertIsDisplayed()
        node("Blocked by guardrails · Judge").assertIsDisplayed()
        node("Off topic: Asks for a poem.").assertIsDisplayed()
    }

    @Test
    fun `a question that could not be checked says so, with the judge's error and retry`() {
        val offline = LayerResult.Unavailable(JudgeFailure.Provider(AiError.NoNetwork))
        val report = GuardReport.of("Hi", listOf(withinLimit, noPhrase, offline))
        val turn = AgentTurn("Hi", guard = report)
        show(AgentUiState(turns = listOf(turn), failure = AgentFailure.GuardUnavailable(report)))

        node("This question could not be checked, so it was not sent to the agent.").assertIsDisplayed()
        node("Retry").performClick()
        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun `the confirmation card shows the call and calls back on approve and deny, with send disabled`() {
        val call = ToolCall("call_c", "add_to_cart", """{"userId":5,"productId":78,"quantity":1}""")
        val turn = AgentTurn("Add a laptop", listOf(searchStep))
        show(AgentUiState(turns = listOf(turn), input = "More", pendingConfirmation = call))

        composeRule.onNodeWithTag(AGENT_CONFIRMATION_TAG).assertIsDisplayed()
        node("The agent wants to run add_to_cart").assertIsDisplayed()
        listOf("userId", "5", "productId", "78", "quantity", "1").forEach { node(it).assertIsDisplayed() }
        // The steps already taken stay in the turn, above the card the list scrolls to.
        node("search_products").assertExists()
        sendButton().assertIsNotEnabled()

        composeRule.onNodeWithTag(AGENT_APPROVE_TAG).performClick()
        composeRule.onNodeWithTag(AGENT_DENY_TAG).performClick()
        assertEquals(listOf("approve", "deny"), calls)
    }

    @Test
    fun `a denied step is labelled denied, not failed`() {
        val call = ToolCall("call_c", "add_to_cart", """{"userId":5,"productId":78,"quantity":1}""")
        val denied = ToolStep(call, ToolOutcome.Failure(ToolErrorKind.DENIED_BY_USER, "The user denied this action."))
        show(AgentUiState(turns = listOf(AgentTurn("Add a laptop", listOf(denied), "OK, not added."))))

        node("Denied").assertIsDisplayed()
        node("Failed").assertDoesNotExist()
    }

    @Test
    fun `while checking the progress row says so`() {
        show(AgentUiState(turns = listOf(AgentTurn("Hi")), progress = AgentProgress.Checking))

        node("Checking question…").assertIsDisplayed()
    }
}
