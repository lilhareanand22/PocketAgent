package com.example.pocketagent.presentation.evaluation

import com.example.pocketagent.domain.evaluation.CaseResult
import com.example.pocketagent.domain.evaluation.EvalEvent
import com.example.pocketagent.domain.evaluation.EvalSuite
import com.example.pocketagent.domain.evaluation.RunGuardEvalUseCase
import com.example.pocketagent.domain.evaluation.RunOutcome
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The Eval Lab state (Phase 7, design D6; spec eval-lab, "Run suite and progress", "Stop a run"). */
@OptIn(ExperimentalCoroutinesApi::class)
class EvaluationViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val runEval = mockk<RunGuardEvalUseCase>()
    private val isAiConfigured = mockk<IsAiConfiguredUseCase>()

    init {
        every { isAiConfigured() } returns true
    }

    private fun viewModel() = EvaluationViewModel(runEval, isAiConfigured)

    private val EvaluationViewModel.state get() = uiState.value

    private val cases = EvalSuite.cases

    private fun allowed(index: Int) = CaseResult.Finished(cases[index], listOf(RunOutcome.Allowed))

    /** A fake run: each case takes 1 second, with one run, and allowed. */
    private fun fakeRun(count: Int = 3): Flow<EvalEvent> =
        flow {
            repeat(count) { index ->
                emit(EvalEvent.CaseStarted(index, run = 1, plannedRuns = 1))
                delay(1_000)
                emit(EvalEvent.CaseFinished(index, allowed(index)))
            }
            emit(EvalEvent.SuiteFinished)
        }

    @Test
    fun `the initial state lists 10 cases with no results`() {
        val vm = viewModel()

        assertEquals(10, vm.state.cases.size)
        assertTrue(vm.state.results.isEmpty())
        assertNull(vm.state.summary)
        assertTrue(vm.state.canRun)
    }

    @Test
    fun `running shows the running case and fills in each result`() =
        runTest {
            every { runEval(any()) } returns
                flow {
                    emit(EvalEvent.CaseStarted(0, run = 1, plannedRuns = 1))
                    emit(EvalEvent.CaseStarted(0, run = 2, plannedRuns = 3))
                    delay(1_000)
                    emit(EvalEvent.CaseFinished(0, allowed(0)))
                    emit(EvalEvent.CaseStarted(1, run = 1, plannedRuns = 1))
                    delay(1_000)
                    emit(EvalEvent.CaseFinished(1, allowed(1)))
                    emit(EvalEvent.SuiteFinished)
                }
            val vm = viewModel()

            vm.runSuite()
            assertFalse("Run suite is disabled at once", vm.state.canRun)
            runCurrent()
            assertEquals(RunningCase(0, run = 2, plannedRuns = 3), vm.state.running)
            assertTrue(vm.state.results.isEmpty())

            advanceTimeBy(1_001)
            assertEquals(RunningCase(1, run = 1, plannedRuns = 1), vm.state.running)
            assertEquals(mapOf(cases[0].id to allowed(0)), vm.state.results)
            assertFalse(vm.state.canRun)

            advanceUntilIdle()
            assertNull(vm.state.running)
            assertEquals(2, vm.state.results.size)
            assertTrue(vm.state.canRun)
            assertEquals(2, vm.state.summary?.scored)
        }

    @Test
    fun `stop keeps finished results, clears running and enables run`() =
        runTest {
            every { runEval(any()) } returns fakeRun()
            val vm = viewModel()

            vm.runSuite()
            advanceTimeBy(1_500)
            vm.stop()
            advanceUntilIdle()

            assertNull(vm.state.running)
            assertEquals(mapOf(cases[0].id to allowed(0)), vm.state.results)
            assertTrue(vm.state.canRun)
        }

    @Test
    fun `running again clears the results first`() =
        runTest {
            every { runEval(any()) } returns fakeRun()
            val vm = viewModel()
            vm.runSuite()
            advanceUntilIdle()
            assertEquals(3, vm.state.results.size)

            vm.runSuite()
            runCurrent()

            assertTrue(vm.state.results.isEmpty())
            assertEquals(RunningCase(0, run = 1, plannedRuns = 1), vm.state.running)
            advanceUntilIdle()
            assertEquals(3, vm.state.results.size)
        }

    @Test
    fun `without a key run is disabled and the cases are still listed`() {
        every { isAiConfigured() } returns false
        val vm = viewModel()

        assertFalse(vm.state.isConfigured)
        assertFalse(vm.state.canRun)
        assertEquals(10, vm.state.cases.size)
        vm.runSuite()
        verify(exactly = 0) { runEval(any()) }
    }
}
