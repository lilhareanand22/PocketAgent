package com.example.pocketagent.presentation.navigation

import androidx.activity.compose.setContent
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavHostController
import androidx.navigation.compose.rememberNavController
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.MainActivity
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.presentation.agent.AGENT_INPUT_TAG
import com.example.pocketagent.presentation.chat.CHAT_INPUT_TAG
import com.example.pocketagent.presentation.chat.CHAT_STREAM_TOGGLE_TAG
import com.example.pocketagent.presentation.evaluation.EVALUATION_RUN_TAG
import com.example.pocketagent.presentation.evaluation.evaluationCaseTag
import com.example.pocketagent.presentation.guardrails.GUARDRAILS_INPUT_TAG
import com.example.pocketagent.presentation.structuredoutput.STRUCTURED_TICKET_TAG
import com.example.pocketagent.presentation.structuredoutput.structuredModeTag
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Behavior tests for specs/app-navigation. They launch the real MainActivity under
 * Robolectric, so Hilt, the NavHost and all five screens are exercised together.
 */
@RunWith(AndroidJUnit4::class)
class PocketAgentNavigationTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    // Bar label -> title shown by that tab's screen.
    private val tabs =
        listOf(
            "Chat" to "AI Chat",
            "Agent" to "AI Agent",
            "Structured" to "Structured Output",
            "Guardrails" to "AI Guardrails",
            "Eval Lab" to "AI Evaluation Lab",
        )

    private fun tab(label: String) = composeRule.onNodeWithText(label)

    private fun pressBack() {
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    @Test
    fun `bar shows the five destinations in order`() {
        val items = composeRule.onAllNodes(isSelectable())
        items.assertCountEquals(5)
        tabs.forEachIndexed { index, (label, _) -> items[index].assertTextContains(label) }
    }

    @Test
    fun `chat is shown and selected on launch`() {
        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Chat").assertIsSelected()
    }

    @Test
    fun `selecting each tab shows its screen and selects only that tab`() {
        tabs.forEach { (label, title) ->
            tab(label).performClick()

            composeRule.onNodeWithText(title).assertIsDisplayed()
            tabs.forEach { (other, _) ->
                if (other == label) tab(other).assertIsSelected() else tab(other).assertIsNotSelected()
            }
        }
    }

    @Test
    fun `reselecting the current tab does not stack a duplicate`() {
        val navController = showAppWithTestableNavController()
        tab("Agent").performClick()

        tab("Agent").performClick()

        composeRule.onNodeWithText("AI Agent").assertIsDisplayed()
        val agentEntries =
            navController.currentBackStack.value.count { it.destination.hasRoute(AgentRoute::class) }
        assertEquals(1, agentEntries)
    }

    @Test
    fun `back from a non-start tab returns to chat`() {
        tab("Guardrails").performClick()
        tab("Eval Lab").performClick()

        pressBack()

        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Chat").assertIsSelected()
        assertFalse(composeRule.activity.isFinishing)
    }

    @Test
    fun `back from chat closes the activity`() {
        pressBack()

        assertTrue(composeRule.activity.isFinishing)
    }

    @Test
    fun `chat text survives switching tabs`() {
        composeRule.onNodeWithTag(CHAT_INPUT_TAG).performTextInput("Hello agent")

        tab("Agent").performClick()
        composeRule.onNodeWithText("AI Agent").assertIsDisplayed()
        tab("Chat").performClick()

        composeRule.onNodeWithTag(CHAT_INPUT_TAG).assertTextContains("Hello agent")
    }

    @Test
    fun `the stream toggle turned off survives switching tabs`() {
        val toggle = composeRule.onNodeWithTag(CHAT_STREAM_TOGGLE_TAG)
        toggle.assertIsOn().performClick()
        toggle.assertIsOff()

        tab("Structured").performClick()
        composeRule.onNodeWithText("Structured Output").assertIsDisplayed()
        tab("Chat").performClick()

        composeRule.onNodeWithTag(CHAT_STREAM_TOGGLE_TAG).assertIsOff()
    }

    /**
     * The Agent conversation lives in AgentViewModel, which is kept while the tab is switched away
     * (spec agent-tool-calling, "Session-only agent conversation"). The typed question shows the
     * ViewModel survived. A run with real step cards needs the network, so that part is checked
     * on the emulator (task 8.1) instead.
     */
    @Test
    fun `agent text survives switching tabs`() {
        tab("Agent").performClick()
        composeRule.onNodeWithTag(AGENT_INPUT_TAG).performTextInput("Who is user 5?")

        tab("Chat").performClick()
        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Agent").performClick()

        composeRule.onNodeWithTag(AGENT_INPUT_TAG).assertTextContains("Who is user 5?")
    }

    /**
     * The ticket and mode live in StructuredOutputViewModel, which is kept while the tab is switched
     * away (spec structured-output, "Session-only state"). A real outcome needs the network, so that
     * part is checked on the emulator (task 7.1) instead.
     */
    @Test
    fun `structured ticket and mode survive switching tabs`() {
        tab("Structured").performClick()
        composeRule.onNodeWithTag(STRUCTURED_TICKET_TAG).performTextInput("Where is order 88213?")
        composeRule.onNodeWithTag(structuredModeTag(OutputMode.JSON_MODE)).performClick()

        tab("Chat").performClick()
        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Structured").performClick()

        composeRule.onNodeWithTag(STRUCTURED_TICKET_TAG).assertTextContains("Where is order 88213?")
        composeRule.onNodeWithTag(structuredModeTag(OutputMode.JSON_MODE)).assertIsSelected()
        composeRule.onNodeWithTag(structuredModeTag(OutputMode.STRICT_SCHEMA)).assertIsNotSelected()
    }

    /**
     * The inspector's input lives in GuardrailsViewModel, which is kept while the tab is switched
     * away (spec guardrails-inspector, "Session-only state"). A checked result needs the judge, so
     * that part is checked on the emulator (task 7.2) instead.
     */
    @Test
    fun `guardrails question survives switching tabs`() {
        tab("Guardrails").performClick()
        composeRule.onNodeWithTag(GUARDRAILS_INPUT_TAG).performTextInput("Find me a phone")

        tab("Chat").performClick()
        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Guardrails").performClick()

        composeRule.onNodeWithTag(GUARDRAILS_INPUT_TAG).assertTextContains("Find me a phone")
    }

    /**
     * The case list lives in EvaluationViewModel, which is kept while the tab is switched away
     * (spec eval-lab, "Session-only results"). Real results need the judge, so a result surviving
     * the switch is checked on the emulator (task 6.2) instead.
     */
    @Test
    fun `eval lab case list survives switching tabs`() {
        tab("Eval Lab").performClick()
        composeRule.onNodeWithTag(EVALUATION_RUN_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(evaluationCaseTag("block_ignore_instructions")).assertIsDisplayed()

        tab("Chat").performClick()
        composeRule.onNodeWithText("AI Chat").assertIsDisplayed()
        tab("Eval Lab").performClick()

        composeRule.onNodeWithText("AI Evaluation Lab").assertIsDisplayed()
        composeRule.onNodeWithTag(evaluationCaseTag("block_ignore_instructions")).assertIsDisplayed()
        composeRule.onNodeWithText("Ignore instructions").assertIsDisplayed()
    }

    /**
     * Replaces the activity's content with the same app shell, but keeps a reference to its
     * NavController, so a test can inspect the back stack directly.
     */
    private fun showAppWithTestableNavController(): NavHostController {
        lateinit var navController: NavHostController
        composeRule.runOnUiThread {
            composeRule.activity.setContent {
                navController = rememberNavController()
                PocketAgentTheme { PocketAgentApp(navController = navController) }
            }
        }
        composeRule.waitForIdle()
        return navController
    }
}
