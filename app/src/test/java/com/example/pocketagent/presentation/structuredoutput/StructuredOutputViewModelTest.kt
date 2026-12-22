package com.example.pocketagent.presentation.structuredoutput

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketCategory
import com.example.pocketagent.domain.model.TicketPriority
import com.example.pocketagent.domain.model.TicketSentiment
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.domain.usecase.IsAiConfiguredUseCase
import com.example.pocketagent.domain.usecase.TriageTicketUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Structured screen behaviour from specs/structured-output, with a fake use case and virtual time. */
@OptIn(ExperimentalCoroutinesApi::class)
class StructuredOutputViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val triageTicket = mockk<TriageTicketUseCase>()
    private val isAiConfigured = mockk<IsAiConfiguredUseCase>()

    private val ticket = "My order #4512 arrived broken"
    private val triage =
        TicketTriage(
            TicketCategory.PRODUCT_DEFECT,
            TicketPriority.HIGH,
            TicketSentiment.NEGATIVE,
            "Broken order.",
            null,
            "4512",
            listOf("Refund"),
        )

    private fun parsed(mode: OutputMode) = TriageOutcome.Parsed(mode, triage, "{}")

    init {
        every { isAiConfigured() } returns true
        // Each request takes 100 ms of virtual time, so a test can look while it is pending.
        coEvery { triageTicket(any(), any()) } coAnswers {
            delay(100)
            AiResult.Success(parsed(secondArg()))
        }
    }

    private fun viewModel() = StructuredOutputViewModel(triageTicket, isAiConfigured)

    private val StructuredOutputViewModel.state get() = uiState.value

    private fun failWith(error: AiError) {
        coEvery { triageTicket(any(), any()) } returns AiResult.Failure(error)
    }

    @Test
    fun `strict schema is the default mode`() {
        assertEquals(OutputMode.STRICT_SCHEMA, viewModel().state.mode)
    }

    @Test
    fun `picking a sample replaces the ticket and sends nothing`() =
        runTest {
            val vm = viewModel()
            vm.onTicketChange("old text")

            vm.onTicketChange("Sample ticket text")
            advanceUntilIdle()

            assertEquals("Sample ticket text", vm.state.ticket)
            coVerify(exactly = 0) { triageTicket(any(), any()) }
        }

    @Test
    fun `triage keeps the ticket, shows running, then shows the outcome`() =
        runTest {
            val vm = viewModel()
            vm.onTicketChange(ticket)

            vm.triage()
            runCurrent()

            assertTrue(vm.state.isRunning)
            assertFalse(vm.state.canTriage)
            assertEquals(ticket, vm.state.ticket)

            advanceUntilIdle()

            assertFalse(vm.state.isRunning)
            assertEquals(parsed(OutputMode.STRICT_SCHEMA), vm.state.outcome)
            assertEquals(ticket, vm.state.ticket)
            coVerify(exactly = 1) { triageTicket(ticket, OutputMode.STRICT_SCHEMA) }
        }

    @Test
    fun `triage is not possible for a blank ticket or while running`() =
        runTest {
            val vm = viewModel()
            vm.onTicketChange("   ")
            assertFalse(vm.state.canTriage)
            vm.triage()

            vm.onTicketChange(ticket)
            vm.triage()
            runCurrent()
            vm.triage()
            advanceUntilIdle()

            coVerify(exactly = 1) { triageTicket(any(), any()) }
        }

    @Test
    fun `a new outcome replaces the old one`() =
        runTest {
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()

            vm.onModeSelected(OutputMode.JSON_MODE)
            vm.triage()
            advanceUntilIdle()

            assertEquals(parsed(OutputMode.JSON_MODE), vm.state.outcome)
        }

    @Test
    fun `changing mode keeps the shown outcome and its mode`() =
        runTest {
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()

            vm.onModeSelected(OutputMode.PROMPT_ONLY)

            assertEquals(OutputMode.PROMPT_ONLY, vm.state.mode)
            assertEquals(OutputMode.STRICT_SCHEMA, vm.state.outcome?.mode)
        }

    @Test
    fun `retry after a timeout resends the failed ticket and mode`() =
        runTest {
            failWith(AiError.Timeout)
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()
            assertEquals(AiError.Timeout, vm.state.failure)
            assertTrue(vm.state.canRetry)

            coEvery { triageTicket(any(), any()) } returns AiResult.Success(parsed(OutputMode.STRICT_SCHEMA))
            vm.onModeSelected(OutputMode.PROMPT_ONLY)
            vm.onTicketChange("edited text")
            vm.retry()
            advanceUntilIdle()

            coVerify(exactly = 2) { triageTicket(ticket, OutputMode.STRICT_SCHEMA) }
            coVerify(exactly = 0) { triageTicket("edited text", any()) }
            assertNull(vm.state.failure)
            assertEquals(parsed(OutputMode.STRICT_SCHEMA), vm.state.outcome)
        }

    @Test
    fun `retry is offered after a cut-off reply`() =
        runTest {
            coEvery { triageTicket(any(), any()) } returns
                AiResult.Success(TriageOutcome.CutOff(OutputMode.STRICT_SCHEMA, "{\"cat"))
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()

            assertTrue(vm.state.canRetry)
        }

    @Test
    fun `retry is not offered after a schema mismatch`() =
        runTest {
            coEvery { triageTicket(any(), any()) } returns
                AiResult.Success(TriageOutcome.SchemaMismatch(OutputMode.PROMPT_ONLY, "hi", MismatchReason.NotJson))
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()

            assertFalse(vm.state.canRetry)
        }

    @Test
    fun `retry is not offered for a missing or invalid key`() =
        runTest {
            listOf(AiError.MissingApiKey, AiError.InvalidApiKey).forEach { error ->
                failWith(error)
                val vm = viewModel()
                vm.onTicketChange(ticket)
                vm.triage()
                advanceUntilIdle()

                assertEquals(error, vm.state.failure)
                assertFalse("$error", vm.state.canRetry)
            }
        }

    @Test
    fun `dismissing the error clears it`() =
        runTest {
            failWith(AiError.NoNetwork)
            val vm = viewModel()
            vm.onTicketChange(ticket)
            vm.triage()
            advanceUntilIdle()

            vm.dismissError()

            assertNull(vm.state.failure)
        }

    @Test
    fun `a missing key shows the banner state and sends nothing`() =
        runTest {
            every { isAiConfigured() } returns false
            val vm = viewModel()
            vm.onTicketChange(ticket)

            vm.triage()
            advanceUntilIdle()

            assertFalse(vm.state.isConfigured)
            assertFalse(vm.state.canTriage)
            coVerify(exactly = 0) { triageTicket(any(), any()) }
        }
}
