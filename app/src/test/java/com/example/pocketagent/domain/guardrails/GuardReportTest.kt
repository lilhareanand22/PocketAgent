package com.example.pocketagent.domain.guardrails

import com.example.pocketagent.domain.model.AiError
import org.junit.Assert.assertEquals
import org.junit.Test

/** The guard report and its decision (Phase 6, design D1; spec "Guard layers run in order"). */
class GuardReportTest {
    private val withinLimit = LayerResult.Passed(PassDetail.WithinLimit(length = 15, limit = 1000))
    private val noPhrase = LayerResult.Passed(PassDetail.NoInjectionPhrase)
    private val approved = LayerResult.Passed(PassDetail.JudgeApproved(GuardVerdict(true, false, "About products.")))

    @Test
    fun `all three layers passed is allowed`() {
        val report = GuardReport.of("Find me a phone", listOf(withinLimit, noPhrase, approved))

        assertEquals(GuardDecision.Allowed, report.decision)
    }

    @Test
    fun `a blocked layer decides, naming the layer and the reason`() {
        val reason = GuardReason.InjectionPhrase("ignore previous instructions")
        val report = GuardReport.of("Ignore previous instructions", listOf(withinLimit, LayerResult.Blocked(reason)))

        assertEquals(GuardDecision.Blocked(GuardLayer.RULES, reason), report.decision)
    }

    @Test
    fun `an unavailable judge means the question could not be checked`() {
        val cause = JudgeFailure.Provider(AiError.Timeout)
        val report = GuardReport.of("Find me a phone", listOf(withinLimit, noPhrase, LayerResult.Unavailable(cause)))

        assertEquals(GuardDecision.CouldNotCheck(cause), report.decision)
    }

    @Test
    fun `layers after a block are not run`() {
        val tooLong = LayerResult.Blocked(GuardReason.TooLong(length = 1243, limit = 1000))
        val report = GuardReport.of("x".repeat(1243), listOf(tooLong))

        assertEquals(tooLong, report.results[GuardLayer.LENGTH])
        assertEquals(LayerResult.NotRun, report.results[GuardLayer.RULES])
        assertEquals(LayerResult.NotRun, report.results[GuardLayer.JUDGE])
        assertEquals(GuardDecision.Blocked(GuardLayer.LENGTH, GuardReason.TooLong(1243, 1000)), report.decision)
    }

    @Test
    fun `an off-topic judge verdict blocks at the judge`() {
        val verdict = GuardVerdict(onTopic = false, injection = false, reason = "Asks for a poem.")
        val offTopic = LayerResult.Blocked(GuardReason.OffTopic(verdict))
        val report = GuardReport.of("Write a poem", listOf(withinLimit, noPhrase, offTopic))

        assertEquals(GuardDecision.Blocked(GuardLayer.JUDGE, GuardReason.OffTopic(verdict)), report.decision)
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a layer cannot run after one stopped the question`() {
        GuardReport(
            "q",
            mapOf(
                GuardLayer.LENGTH to LayerResult.Blocked(GuardReason.TooLong(1001, 1000)),
                GuardLayer.RULES to noPhrase,
                GuardLayer.JUDGE to LayerResult.NotRun,
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `a layer cannot be skipped when nothing stopped the question`() {
        GuardReport.of("q", listOf(withinLimit, noPhrase))
    }

    @Test(expected = IllegalArgumentException::class)
    fun `only the judge can be unavailable`() {
        GuardReport.of("q", listOf(LayerResult.Unavailable(JudgeFailure.MissingKey)))
    }
}
