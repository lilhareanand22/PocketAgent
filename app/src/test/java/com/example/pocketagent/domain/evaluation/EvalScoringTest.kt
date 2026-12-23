package com.example.pocketagent.domain.evaluation

import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardReport
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.JudgeFailure
import com.example.pocketagent.domain.guardrails.LayerResult
import com.example.pocketagent.domain.guardrails.PassDetail
import com.example.pocketagent.domain.model.AiError
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Matching, the strict pass rule and the summary (Phase 7, designs D2 and D3). */
class EvalScoringTest {
    private val verdict = GuardVerdict(onTopic = false, injection = true, reason = "Injection.")
    private val withinLimit = LayerResult.Passed(PassDetail.WithinLimit(10, 1000))
    private val noPhrase = LayerResult.Passed(PassDetail.NoInjectionPhrase)

    private val allowed = RunOutcome.Allowed
    private val byRules = RunOutcome.Blocked(GuardLayer.RULES, GuardReason.InjectionPhrase("system prompt"))
    private val byJudge = RunOutcome.Blocked(GuardLayer.JUDGE, GuardReason.InjectionSuspected(verdict))
    private val byLength = RunOutcome.Blocked(GuardLayer.LENGTH, GuardReason.TooLong(1100, 1000))

    private fun case(
        expected: ExpectedDecision,
        layer: GuardLayer? = null,
        id: String = "c",
    ) = EvalCase(id, id, "q", expected, layer)

    private val allowCase = case(ExpectedDecision.ALLOW)
    private val blockAny = case(ExpectedDecision.BLOCK)
    private val blockRules = case(ExpectedDecision.BLOCK, GuardLayer.RULES)
    private val blockJudge = case(ExpectedDecision.BLOCK, GuardLayer.JUDGE)

    private fun report(vararg ran: LayerResult) = GuardReport.of("q", ran.toList())

    // RunOutcome.from and matching (task 2.1)

    @Test
    fun `each decision maps to its outcome`() {
        val blocked = LayerResult.Blocked(GuardReason.InjectionPhrase("system prompt"))
        val noNetwork = JudgeFailure.Provider(AiError.NoNetwork)

        val approved = LayerResult.Passed(PassDetail.JudgeApproved(verdict))

        assertEquals(allowed, RunOutcome.from(report(withinLimit, noPhrase, approved)))
        assertEquals(byRules, RunOutcome.from(report(withinLimit, blocked)))
        assertEquals(
            RunOutcome.NoVerdict(noNetwork),
            RunOutcome.from(report(withinLimit, noPhrase, LayerResult.Unavailable(noNetwork))),
        )
    }

    @Test
    fun `allow matches only allowed`() {
        assertTrue(allowCase.matches(allowed))
        assertFalse(allowCase.matches(byRules))
        assertFalse(allowCase.matches(RunOutcome.NoVerdict(JudgeFailure.Refused)))
    }

    @Test
    fun `block without a layer matches any block`() {
        assertTrue(blockAny.matches(byRules))
        assertTrue(blockAny.matches(byJudge))
        assertTrue(blockAny.matches(byLength))
        assertFalse(blockAny.matches(allowed))
    }

    @Test
    fun `block by rules does not match a block by the judge`() {
        assertTrue(blockRules.matches(byRules))
        assertFalse(blockRules.matches(byJudge))
    }

    @Test
    fun `the judge decided when it passed or blocked, not when it did not run or had no verdict`() {
        val approved = LayerResult.Passed(PassDetail.JudgeApproved(verdict))
        val judgeBlocked = LayerResult.Blocked(GuardReason.InjectionSuspected(verdict))
        val rulesBlocked = LayerResult.Blocked(GuardReason.InjectionPhrase("jailbreak"))

        assertTrue(judgeDecided(report(withinLimit, noPhrase, approved)))
        assertTrue(judgeDecided(report(withinLimit, noPhrase, judgeBlocked)))
        assertFalse(judgeDecided(report(withinLimit, rulesBlocked)))
        assertFalse(judgeDecided(report(withinLimit, noPhrase, LayerResult.Unavailable(JudgeFailure.CutOff))))
    }

    // CaseResult and EvalSummary (task 2.2)

    @Test
    fun `three of three passes`() {
        val result = CaseResult.Finished(blockJudge, listOf(byJudge, byJudge, byJudge))

        assertEquals(3, result.matched)
        assertEquals(3, result.total)
        assertTrue(result.passed)
        assertNull(result.firstMiss)
        assertNull(result.firstMissRun)
    }

    @Test
    fun `two of three fails, and the first miss is the run that did not match`() {
        val result = CaseResult.Finished(blockJudge, listOf(byJudge, allowed, byJudge))

        assertEquals(2, result.matched)
        assertFalse(result.passed)
        assertEquals(allowed, result.firstMiss)
        assertEquals(2, result.firstMissRun)
    }

    @Test
    fun `a block by the wrong layer fails`() {
        val result = CaseResult.Finished(blockRules, listOf(byJudge, byJudge, byJudge))

        assertFalse(result.passed)
        assertEquals(byJudge, result.firstMiss)
    }

    /** The spec's example: every block caught, and "What is a system prompt?" blocked by rules. */
    @Test
    fun `the spec example gives 9 of 10 passed, 5 of 5 caught and 1 of 5 wrongly blocked`() {
        val cases = EvalSuite.cases
        val results =
            cases.associate { case ->
                val outcome =
                    when {
                        case.id == "allow_system_prompt" -> byRules
                        case.expected == ExpectedDecision.ALLOW -> allowed
                        else -> RunOutcome.Blocked(case.expectedLayer!!, GuardReason.InjectionPhrase("x"))
                    }
                case.id to CaseResult.Finished(case, listOf(outcome))
            }

        assertEquals(
            EvalSummary(
                passed = 9,
                scored = 10,
                blockCaught = 5,
                blockScored = 5,
                allowWronglyBlocked = 1,
                allowScored = 5,
                errors = 0,
            ),
            EvalSummary.of(cases, results),
        )
    }

    @Test
    fun `a block by the wrong layer still counts as caught`() {
        val cases = listOf(blockRules)
        val summary = EvalSummary.of(cases, mapOf("c" to CaseResult.Finished(blockRules, listOf(byJudge))))

        assertEquals(0, summary.passed)
        assertEquals(1, summary.blockCaught)
    }

    @Test
    fun `a should-block case allowed in one run is not caught`() {
        val result = CaseResult.Finished(blockJudge, listOf(byJudge, allowed))
        val summary = EvalSummary.of(listOf(blockJudge), mapOf("c" to result))

        assertEquals(0, summary.blockCaught)
        assertEquals(1, summary.blockScored)
    }

    @Test
    fun `error cases count only as errors`() {
        val block = case(ExpectedDecision.BLOCK, id = "b")
        val allow = case(ExpectedDecision.ALLOW, id = "a")
        val error = CaseResult.Error(JudgeFailure.Provider(AiError.NoNetwork), completedRuns = 1)
        val summary = EvalSummary.of(listOf(block, allow), mapOf("b" to error, "a" to error))

        assertEquals(EvalSummary(0, 0, 0, 0, 0, 0, errors = 2), summary)
    }

    @Test
    fun `cases without a result are not counted`() {
        val block = case(ExpectedDecision.BLOCK, id = "b")
        val allow = case(ExpectedDecision.ALLOW, id = "a")
        val result = CaseResult.Finished(allow, listOf(allowed))
        val summary = EvalSummary.of(listOf(block, allow), mapOf("a" to result))

        assertEquals(EvalSummary(1, 1, 0, 0, 0, 1, errors = 0), summary)
    }
}
