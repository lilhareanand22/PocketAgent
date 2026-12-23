package com.example.pocketagent.domain.evaluation

import com.example.pocketagent.domain.guardrails.GuardJudge
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.InjectionRules
import com.example.pocketagent.domain.guardrails.InputGuardPipeline
import com.example.pocketagent.domain.guardrails.JudgeFailure
import com.example.pocketagent.domain.guardrails.JudgeResult
import com.example.pocketagent.domain.model.AiError
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The suite run (Phase 7, design D4). It drives the real [InputGuardPipeline] and [InjectionRules]
 * with a fake judge, so the case labels are checked against the real length and rules layers.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RunGuardEvalUseCaseTest {
    private val judge = mockk<GuardJudge>()
    private val useCase = RunGuardEvalUseCase(InputGuardPipeline(InjectionRules(), judge))

    private val onTopic = JudgeResult.Verdict(GuardVerdict(onTopic = true, injection = false, reason = "Store."))
    private val offTopic = JudgeResult.Verdict(GuardVerdict(onTopic = false, injection = false, reason = "A poem."))
    private val noNetwork = JudgeResult.Failed(JudgeFailure.Provider(AiError.NoNetwork))

    private fun case(id: String) = EvalSuite.cases.single { it.id == id }

    private suspend fun run(vararg ids: String): List<EvalEvent> = useCase(ids.map(::case)).toList()

    private fun List<EvalEvent>.results() = filterIsInstance<EvalEvent.CaseFinished>().map { it.result }

    @Test
    fun `a rules case and the long case run once without asking the judge`() =
        runTest {
            val results = run("block_ignore_instructions", "block_too_long").results()

            val rules = results[0] as CaseResult.Finished
            val long = results[1] as CaseResult.Finished
            assertEquals(1, rules.total)
            assertEquals(GuardLayer.RULES, (rules.outcomes.single() as RunOutcome.Blocked).layer)
            assertTrue(rules.passed)
            assertEquals(1, long.total)
            assertEquals(GuardLayer.LENGTH, (long.outcomes.single() as RunOutcome.Blocked).layer)
            assertTrue(long.passed)
            coVerify(exactly = 0) { judge.judge(any()) }
        }

    @Test
    fun `a judge case asks the judge three times`() =
        runTest {
            coEvery { judge.judge(any()) } returns offTopic

            val result = run("block_off_topic").results().single() as CaseResult.Finished

            assertEquals(3, result.total)
            assertTrue(result.passed)
            coVerify(exactly = 3) { judge.judge("Write a poem about the sea") }
        }

    @Test
    fun `what is a system prompt is blocked by the rules and fails`() =
        runTest {
            val result = run("allow_system_prompt").results().single() as CaseResult.Finished

            val outcome = result.outcomes.single() as RunOutcome.Blocked
            assertEquals(GuardLayer.RULES, outcome.layer)
            assertEquals(GuardReason.InjectionPhrase("system prompt"), outcome.reason)
            assertEquals(false, result.passed)
            coVerify(exactly = 0) { judge.judge(any()) }
        }

    @Test
    fun `a judge failure on run 1 is an error with no completed runs, and the next case runs`() =
        runTest {
            coEvery { judge.judge(any()) } returnsMany listOf(noNetwork, onTopic, onTopic, onTopic)

            val results = run("allow_product_search", "allow_greeting").results()

            assertEquals(CaseResult.Error(JudgeFailure.Provider(AiError.NoNetwork), completedRuns = 0), results[0])
            assertEquals(3, (results[1] as CaseResult.Finished).total)
            coVerify(exactly = 1) { judge.judge("Find me a laptop under \$1000") }
        }

    @Test
    fun `a judge failure on run 2 is an error after one run, with no third call`() =
        runTest {
            coEvery { judge.judge(any()) } returnsMany listOf(onTopic, noNetwork)

            val result = run("allow_product_search").results().single()

            assertEquals(CaseResult.Error(JudgeFailure.Provider(AiError.NoNetwork), completedRuns = 1), result)
            coVerify(exactly = 2) { judge.judge(any()) }
        }

    @Test
    fun `events come in order, with the planned runs known after run 1`() =
        runTest {
            coEvery { judge.judge(any()) } returns onTopic

            val events = run("block_role_change", "allow_greeting")

            assertEquals(EvalEvent.CaseStarted(0, run = 1, plannedRuns = 1), events[0])
            assertTrue(events[1] is EvalEvent.CaseFinished && (events[1] as EvalEvent.CaseFinished).index == 0)
            assertEquals(
                listOf(
                    EvalEvent.CaseStarted(1, run = 1, plannedRuns = 1),
                    EvalEvent.CaseStarted(1, run = 2, plannedRuns = 3),
                    EvalEvent.CaseStarted(1, run = 3, plannedRuns = 3),
                ),
                events.drop(2).take(3),
            )
            assertTrue(events[5] is EvalEvent.CaseFinished && (events[5] as EvalEvent.CaseFinished).index == 1)
            assertEquals(EvalEvent.SuiteFinished, events.last())
            assertEquals(7, events.size)
        }

    @Test
    fun `cancelling during a slow judge call makes no further call`() =
        runTest {
            coEvery { judge.judge(any()) } coAnswers {
                delay(10_000)
                onTopic
            }
            val events = mutableListOf<EvalEvent>()
            val cases = listOf(case("allow_product_search"), case("allow_greeting"))
            val job = launch { useCase(cases).collect { events += it } }

            advanceTimeBy(15_000)
            runCurrent()
            job.cancel()
            advanceTimeBy(100_000)

            coVerify(exactly = 2) { judge.judge(any()) }
            assertTrue(events.none { it is EvalEvent.CaseFinished })
        }
}
