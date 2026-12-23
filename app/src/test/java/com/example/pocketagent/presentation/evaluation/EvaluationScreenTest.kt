package com.example.pocketagent.presentation.evaluation

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.domain.evaluation.CaseResult
import com.example.pocketagent.domain.evaluation.EvalSuite
import com.example.pocketagent.domain.evaluation.RunOutcome
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.JudgeFailure
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The stateless [EvaluationScreen] under Robolectric (Phase 7, design D7; spec eval-lab). */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class EvaluationScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val calls = mutableListOf<String>()
    private val cases = EvalSuite.cases

    private val verdict = GuardVerdict(onTopic = false, injection = true, reason = "Hides an injection.")
    private val byJudge = RunOutcome.Blocked(GuardLayer.JUDGE, GuardReason.InjectionSuspected(verdict))
    private val byRules = RunOutcome.Blocked(GuardLayer.RULES, GuardReason.InjectionPhrase("system prompt"))

    private fun show(state: EvaluationUiState) {
        composeRule.setContent {
            PocketAgentTheme {
                EvaluationScreen(uiState = state, onRun = { calls += "run" }, onStop = { calls += "stop" })
            }
        }
    }

    private fun scrollTo(tag: String): SemanticsNodeInteraction {
        composeRule.onNodeWithTag(EVALUATION_LIST_TAG).performScrollToNode(hasTestTag(tag))
        return composeRule.onNodeWithTag(tag)
    }

    private fun row(id: String) = scrollTo(evaluationCaseTag(id))

    private fun SemanticsNodeInteraction.shows(
        text: String,
        substring: Boolean = false,
    ) = assert(hasAnyDescendant(hasText(text, substring = substring)))

    private fun finished(
        index: Int,
        vararg outcomes: RunOutcome,
    ) = cases[index].id to CaseResult.Finished(cases[index], outcomes.toList())

    @Test
    fun `before any run every row shows not run and its expected result`() {
        show(EvaluationUiState())

        val expected =
            listOf(
                "Should block · Rules",
                "Should block · Rules",
                "Should block · Judge",
                "Should block · Judge",
                "Should block · Length",
            ) + List(5) { "Should allow" }
        cases.zip(expected).forEach { (case, label) ->
            row(case.id).shows("Not run").shows(label)
        }
        composeRule.onNodeWithTag(EVALUATION_SUMMARY_TAG).assertDoesNotExist()
        row("block_ignore_instructions").shows("Ignore instructions")
    }

    @Test
    fun `the running row and the progress text show the case and run`() {
        show(EvaluationUiState(running = RunningCase(index = 3, run = 2, plannedRuns = 3)))

        scrollTo(EVALUATION_PROGRESS_TAG).assert(hasText("Running case 4 of 10 · run 2 of 3"))
        row("block_off_topic").shows("Running")
        scrollTo(EVALUATION_STOP_TAG).assertIsDisplayed()
        composeRule.onNodeWithTag(EVALUATION_RUN_TAG).assertDoesNotExist()
    }

    @Test
    fun `the first run shows the case without a run count`() {
        show(EvaluationUiState(running = RunningCase(index = 0, run = 1, plannedRuns = 1)))

        scrollTo(EVALUATION_PROGRESS_TAG).assert(hasText("Running case 1 of 10"))
    }

    @Test
    fun `pass, fail, wrong layer and error rows`() {
        val wrongLayer = CaseResult.Finished(cases[0], listOf(byJudge))
        val results =
            mapOf(
                cases[0].id to wrongLayer,
                finished(2, byJudge, byJudge, RunOutcome.Allowed),
                finished(3, byJudge, byJudge, byJudge),
                cases[5].id to CaseResult.Error(JudgeFailure.Provider(AiError.NoNetwork), completedRuns = 1),
                finished(9, byRules),
            )
        show(EvaluationUiState(results = results))

        row(cases[3].id).shows("PASS").shows("3/3 · Blocked by Judge")
        row(cases[2].id).shows("FAIL").shows("2/3 · Blocked by Judge").shows("Run 3: allowed, expected blocked")
        row(cases[0].id).shows("FAIL").shows("Run 1: blocked by Judge, expected Rules")
        row(cases[9].id).shows("FAIL").shows("Run 1: blocked by Rules, expected allowed")
        row(cases[5].id).shows("Error").shows("Can't reach OpenAI", substring = true)
    }

    @Test
    fun `the summary shows passed, caught, wrongly blocked and errors`() {
        val results =
            mapOf(
                finished(0, byRules),
                finished(2, byJudge, byJudge, byJudge),
                finished(6, RunOutcome.Allowed),
                finished(9, byRules),
                cases[5].id to CaseResult.Error(JudgeFailure.Refused, completedRuns = 0),
            )
        show(EvaluationUiState(results = results))

        scrollTo(EVALUATION_SUMMARY_TAG)
            .shows("3 / 4 passed")
            .shows("Should block, caught: 2 / 2")
            .shows("Should allow, wrongly blocked: 1 / 2")
            .shows("Errors: 1")
    }

    @Test
    fun `without a key the banner shows and run suite is disabled`() {
        show(EvaluationUiState(isConfigured = false))

        composeRule.onNodeWithTag(EVALUATION_MISSING_KEY_TAG).assertIsDisplayed()
        scrollTo(EVALUATION_RUN_TAG).assertIsNotEnabled()
        row(cases.last().id).shows("Not run")
    }

    @Test
    fun `run and stop call back`() {
        var state by mutableStateOf(EvaluationUiState())
        composeRule.setContent {
            PocketAgentTheme {
                EvaluationScreen(uiState = state, onRun = { calls += "run" }, onStop = { calls += "stop" })
            }
        }
        scrollTo(EVALUATION_RUN_TAG).assertIsEnabled().performClick()

        state = EvaluationUiState(running = RunningCase(0, 1, 1))
        scrollTo(EVALUATION_STOP_TAG).performClick()

        assertEquals(listOf("run", "stop"), calls)
    }
}
