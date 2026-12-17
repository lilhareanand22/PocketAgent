package com.example.pocketagent.presentation.agent

import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.RunAgentUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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

/**
 * Agent screen behaviour from specs/agent-tool-calling. The use case returns fake flows with
 * `delay()`s, and virtual time picks which events have arrived when the test looks.
 */
class AgentViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val runAgent = mockk<RunAgentUseCase>()
    private val isAiConfigured = mockk<IsAiConfiguredUseCase>()
    private val sentHistory = slot<List<AgentMessage>>()

    private val call = ToolCall("call_1", "get_user", """{"id":5}""")
    private val step = ToolStep(call, ToolOutcome.Success("""{"id":5}""", "User Emma Miller"))

    init {
        every { isAiConfigured() } returns true
    }

    private fun viewModel() = AgentViewModel(runAgent, isAiConfigured)

    private val AgentViewModel.state get() = uiState.value

    /** The only turn, for tests that ask one question. */
    private val AgentViewModel.turn get() = state.turns.single()

    private fun AgentViewModel.ask(text: String) {
        onInputChange(text)
        send()
    }

    /** Thinking at 0, the tool from 100 ms, its step at 200 ms, then [end] at 300 ms. */
    private fun oneStepRun(end: AgentEvent = AgentEvent.Answered("Emma Miller, 31.")): Flow<AgentEvent> =
        flow {
            emit(AgentEvent.Thinking)
            delay(100)
            emit(AgentEvent.ToolStarted(call))
            delay(100)
            emit(AgentEvent.ToolFinished(step))
            emit(AgentEvent.Thinking)
            delay(100)
            emit(end)
        }

    private fun runs(vararg flows: Flow<AgentEvent>) {
        every { runAgent(capture(sentHistory)) } returnsMany flows.toList()
    }

    @Test
    fun `send adds the question, clears the input and ignores blank input`() =
        runTest {
            runs(oneStepRun())
            val vm = viewModel()

            vm.ask("   ")
            assertTrue(vm.state.turns.isEmpty())

            vm.ask(" Who is user 5? ")
            assertEquals(listOf(AgentTurn("Who is user 5?")), vm.state.turns)
            assertEquals("", vm.state.input)
            assertEquals(AgentProgress.Thinking, vm.state.progress)
            assertFalse(vm.state.canSend)
        }

    @Test
    fun `progress shows the running tool, steps appear as they finish, and the answer ends the run`() =
        runTest {
            runs(oneStepRun())
            val vm = viewModel()
            vm.ask("Who is user 5?")

            advanceTimeBy(150)
            assertEquals(AgentProgress.RunningTool("get_user"), vm.state.progress)
            assertTrue(vm.turn.steps.isEmpty())

            advanceTimeBy(100)
            assertEquals(listOf(step), vm.turn.steps)
            assertNull(vm.turn.answer)
            assertEquals(AgentProgress.Thinking, vm.state.progress)

            advanceUntilIdle()
            assertEquals(AgentTurn("Who is user 5?", listOf(step), "Emma Miller, 31."), vm.state.turns.single())
            assertNull(vm.state.progress)
            assertFalse(vm.state.isRunning)
        }

    @Test
    fun `a follow-up sends earlier questions and answers but no tool messages`() =
        runTest {
            runs(oneStepRun(), flowOf(AgentEvent.Answered("31.")))
            val vm = viewModel()
            vm.ask("Who is user 5?")
            advanceUntilIdle()

            vm.ask("How old are they?")
            advanceUntilIdle()

            assertEquals(
                listOf(
                    AgentMessage.User("Who is user 5?"),
                    AgentMessage.Assistant(text = "Emma Miller, 31."),
                    AgentMessage.User("How old are they?"),
                ),
                sentHistory.captured,
            )
        }

    @Test
    fun `a provider failure keeps the steps and shows the error with retry`() =
        runTest {
            runs(oneStepRun(end = AgentEvent.Failed(AgentFailure.Provider(AiError.Timeout))))
            val vm = viewModel()
            vm.ask("Who is user 5?")
            advanceUntilIdle()

            assertEquals(listOf(step), vm.turn.steps)
            assertEquals(AgentFailure.Provider(AiError.Timeout), vm.state.failure)
            assertTrue(vm.state.canRetry)
        }

    @Test
    fun `retry removes the old steps, keeps one question and runs again`() =
        runTest {
            runs(oneStepRun(end = AgentEvent.Failed(AgentFailure.Provider(AiError.Timeout))), oneStepRun())
            val vm = viewModel()
            vm.ask("Who is user 5?")
            advanceUntilIdle()

            vm.retry()
            runCurrent()
            assertEquals(listOf(AgentTurn("Who is user 5?")), vm.state.turns)
            assertNull(vm.state.failure)
            assertEquals(listOf(AgentMessage.User("Who is user 5?")), sentHistory.captured)

            advanceUntilIdle()
            assertEquals(listOf(step), vm.turn.steps)
            assertEquals("Emma Miller, 31.", vm.turn.answer)
        }

    @Test
    fun `retry is not offered for a missing or invalid key`() =
        runTest {
            listOf(AiError.MissingApiKey, AiError.InvalidApiKey).forEach { error ->
                runs(flowOf(AgentEvent.Failed(AgentFailure.Provider(error))))
                val vm = viewModel()
                vm.ask("Hi")
                advanceUntilIdle()

                assertFalse(vm.state.canRetry)
                vm.retry()
                verify(exactly = 1) { runAgent(any()) }
                clearMocks(runAgent)
            }
        }

    @Test
    fun `the step limit is shown and can be retried`() =
        runTest {
            runs(flowOf(AgentEvent.Failed(AgentFailure.StepLimitReached(5))), flowOf(AgentEvent.Answered("Ok.")))
            val vm = viewModel()
            vm.ask("Loop forever")
            advanceUntilIdle()

            assertEquals(AgentFailure.StepLimitReached(5), vm.state.failure)
            vm.retry()
            advanceUntilIdle()
            assertEquals("Ok.", vm.turn.answer)
        }

    @Test
    fun `dismissing an error keeps the conversation`() =
        runTest {
            runs(flowOf(AgentEvent.Failed(AgentFailure.Provider(AiError.NoNetwork))))
            val vm = viewModel()
            vm.ask("Hi")
            advanceUntilIdle()

            vm.dismissError()

            assertNull(vm.state.failure)
            assertEquals(listOf(AgentTurn("Hi")), vm.state.turns)
        }

    @Test
    fun `clear during a run empties the conversation, which stays empty`() =
        runTest {
            runs(oneStepRun())
            val vm = viewModel()
            vm.ask("Who is user 5?")
            advanceTimeBy(150)

            vm.clear()
            advanceUntilIdle()

            assertTrue(vm.state.turns.isEmpty())
            assertNull(vm.state.progress)
            assertNull(vm.state.failure)
        }

    @Test
    fun `send is ignored while a run is in progress`() =
        runTest {
            runs(oneStepRun())
            val vm = viewModel()
            vm.ask("First")
            vm.ask("Second")

            assertEquals(1, vm.state.turns.size)
            assertEquals("Second", vm.state.input)
        }

    @Test
    fun `a missing key shows the banner state`() {
        every { isAiConfigured() } returns false

        assertFalse(viewModel().state.isConfigured)
    }
}
