package com.example.pocketagent.presentation.structuredoutput

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketCategory
import com.example.pocketagent.domain.model.TicketPriority
import com.example.pocketagent.domain.model.TicketSentiment
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The stateless [StructuredOutputScreen] under Robolectric: each test draws one state and checks
 * what is shown and which callbacks are called (spec structured-output).
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class StructuredOutputScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()

    private val ticket = "My order #4512 arrived broken"
    private val request = TriageRequest(ticket, OutputMode.STRICT_SCHEMA)
    private val prettyJson =
        """
        {
            "category": "product_defect"
        }
        """.trimIndent()
    private val triage =
        TicketTriage(
            category = TicketCategory.PRODUCT_DEFECT,
            priority = TicketPriority.HIGH,
            sentiment = TicketSentiment.NEGATIVE,
            summary = "Order arrived broken; customer wants a refund.",
            customerName = null,
            orderId = "4512",
            actionItems = listOf("Issue a refund"),
        )

    private fun show(state: StructuredOutputUiState) {
        composeRule.setContent {
            PocketAgentTheme {
                StructuredOutputScreen(
                    uiState = state,
                    onTicketChange = { calls += "ticket:$it" },
                    onModeSelected = { calls += "mode:$it" },
                    onTriage = { calls += "triage" },
                    onRetry = { calls += "retry" },
                    onDismissError = { calls += "dismiss" },
                )
            }
        }
    }

    private fun showOutcome(outcome: TriageOutcome) =
        show(StructuredOutputUiState(ticket = ticket, outcome = outcome, lastRequest = request))

    private fun text(value: String) = composeRule.onNodeWithText(value, substring = true).performScrollTo()

    @Test
    fun `strict schema is selected by default and other modes can be picked`() {
        show(StructuredOutputUiState())

        composeRule.onNodeWithTag(structuredModeTag(OutputMode.STRICT_SCHEMA)).assertIsSelected()
        composeRule.onNodeWithTag(structuredModeTag(OutputMode.PROMPT_ONLY)).assertIsNotSelected().performClick()

        assertEquals(listOf("mode:PROMPT_ONLY"), calls)
    }

    @Test
    fun `a sample chip fills the ticket without triaging`() {
        show(StructuredOutputUiState())

        composeRule.onNodeWithText("Refund").performClick()

        assertEquals(1, calls.size)
        assertTrue(calls.single(), calls.single().startsWith("ticket:Hi, this is Priya Sharma. Order #4512"))
    }

    @Test
    fun `triage is disabled for a blank ticket`() {
        show(StructuredOutputUiState(ticket = "  "))

        composeRule.onNodeWithTag(STRUCTURED_TRIAGE_TAG).assertIsNotEnabled()
    }

    @Test
    fun `triage is enabled for a ticket and calls back`() {
        show(StructuredOutputUiState(ticket = ticket))

        composeRule.onNodeWithTag(STRUCTURED_TRIAGE_TAG).assertIsEnabled().performClick()

        assertEquals(listOf("triage"), calls)
    }

    @Test
    fun `while running, triage is disabled and progress is shown`() {
        show(StructuredOutputUiState(ticket = ticket, isRunning = true))

        composeRule.onNodeWithTag(STRUCTURED_TRIAGE_TAG).assertIsNotEnabled()
        composeRule.onNodeWithTag(STRUCTURED_PROGRESS_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(STRUCTURED_TICKET_TAG).assertTextContains(ticket)
    }

    @Test
    fun `a parsed result shows its labels, fields and mode`() {
        showOutcome(TriageOutcome.Parsed(OutputMode.STRICT_SCHEMA, triage, prettyJson))

        text("Product defect").assertIsDisplayed()
        text("High").assertIsDisplayed()
        text("Negative").assertIsDisplayed()
        text("Order arrived broken; customer wants a refund.").assertIsDisplayed()
        text("Customer: Not given").assertIsDisplayed()
        text("Order: 4512").assertIsDisplayed()
        text("• Issue a refund").assertIsDisplayed()
        text("From Strict schema").assertIsDisplayed()
    }

    @Test
    fun `raw json is collapsed, expands to the pretty json and collapses again`() {
        showOutcome(TriageOutcome.Parsed(OutputMode.JSON_MODE, triage, prettyJson))
        composeRule.onNodeWithTag(STRUCTURED_RAW_TEXT_TAG).assertDoesNotExist()

        composeRule.onNodeWithTag(STRUCTURED_RAW_TOGGLE_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(STRUCTURED_RAW_TEXT_TAG).performScrollTo().assertTextContains(prettyJson)

        composeRule.onNodeWithTag(STRUCTURED_RAW_TOGGLE_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(STRUCTURED_RAW_TEXT_TAG).assertDoesNotExist()
    }

    @Test
    fun `a not-json mismatch explains it and keeps the raw reply`() {
        val raw = "```json\n{}\n```"
        showOutcome(TriageOutcome.SchemaMismatch(OutputMode.PROMPT_ONLY, raw, MismatchReason.NotJson))

        text("The reply did not match the schema").assertIsDisplayed()
        text("not valid JSON").assertIsDisplayed()
        text("From Prompt only").assertIsDisplayed()
        composeRule.onNodeWithTag(STRUCTURED_RAW_TOGGLE_TAG).performScrollTo().performClick()
        composeRule.onNodeWithTag(STRUCTURED_RAW_TEXT_TAG).performScrollTo().assertTextContains(raw)
    }

    @Test
    fun `missing and unknown fields are named`() {
        showOutcome(
            TriageOutcome.SchemaMismatch(OutputMode.JSON_MODE, "{}", MismatchReason.MissingFields(listOf("orderId"))),
        )
        text("Missing fields: orderId").assertIsDisplayed()
    }

    @Test
    fun `unknown fields are named`() {
        showOutcome(
            TriageOutcome.SchemaMismatch(OutputMode.JSON_MODE, "{}", MismatchReason.UnknownFields(listOf("language"))),
        )
        text("Fields the schema does not have: language").assertIsDisplayed()
    }

    @Test
    fun `an invalid value names its field and shows the detail`() {
        val reason = MismatchReason.InvalidValue("priority", "TicketPriority does not contain element with name 'High'")
        showOutcome(TriageOutcome.SchemaMismatch(OutputMode.PROMPT_ONLY, "{}", reason))

        text("Invalid value for priority").assertIsDisplayed()
        text("does not contain element with name 'High'").assertIsDisplayed()
    }

    @Test
    fun `a cut-off reply shows its message and retry`() {
        showOutcome(TriageOutcome.CutOff(OutputMode.STRICT_SCHEMA, "{\"cat"))

        text("The reply was cut off").assertIsDisplayed()
        composeRule.onNodeWithTag(STRUCTURED_RETRY_TAG).performScrollTo().performClick()

        assertEquals(listOf("retry"), calls)
    }

    @Test
    fun `a refusal shows the model's message`() {
        showOutcome(TriageOutcome.Refused(OutputMode.STRICT_SCHEMA, "I can't help with that."))

        text("The model refused").assertIsDisplayed()
        text("I can't help with that.").assertIsDisplayed()
    }

    @Test
    fun `a retryable error offers retry and dismiss`() {
        show(StructuredOutputUiState(ticket = ticket, failure = AiError.Timeout, lastRequest = request))

        composeRule.onNodeWithTag(STRUCTURED_ERROR_TAG).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Retry").performScrollTo().performClick()
        composeRule.onNodeWithText("Dismiss").performScrollTo().performClick()

        assertEquals(listOf("retry", "dismiss"), calls)
    }

    @Test
    fun `an invalid key error offers no retry`() {
        show(StructuredOutputUiState(ticket = ticket, failure = AiError.InvalidApiKey, lastRequest = request))

        text("The API key was rejected").assertIsDisplayed()
        composeRule.onNodeWithText("Retry").assertDoesNotExist()
    }

    @Test
    fun `missing key shows the banner and disables triage`() {
        show(StructuredOutputUiState(ticket = ticket, isConfigured = false))

        composeRule.onNodeWithTag(STRUCTURED_MISSING_KEY_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(STRUCTURED_TRIAGE_TAG).assertIsNotEnabled()
    }
}
