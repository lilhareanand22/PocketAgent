package com.example.pocketagent.presentation.mvi

import com.example.pocketagent.testutil.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MviViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private data class CounterState(
        val count: Int = 0,
    )

    private sealed interface CounterIntent {
        data object Increment : CounterIntent

        data object Ping : CounterIntent
    }

    private sealed interface CounterEffect {
        data object Pong : CounterEffect
    }

    private class CounterViewModel : MviViewModel<CounterState, CounterIntent, CounterEffect>(CounterState()) {
        override suspend fun handleIntent(intent: CounterIntent) {
            when (intent) {
                CounterIntent.Increment -> setState { copy(count = count + 1) }
                CounterIntent.Ping -> sendEffect(CounterEffect.Pong)
            }
        }
    }

    @Test
    fun onIntentUpdatesState() {
        val viewModel = CounterViewModel()

        viewModel.onIntent(CounterIntent.Increment)
        viewModel.onIntent(CounterIntent.Increment)

        assertEquals(CounterState(count = 2), viewModel.state.value)
    }

    @Test
    fun effectIsDeliveredExactlyOnce() =
        runTest {
            val viewModel = CounterViewModel()
            val first = mutableListOf<CounterEffect>()
            val second = mutableListOf<CounterEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(first) }

            viewModel.onIntent(CounterIntent.Ping)
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(second) }

            assertEquals(listOf(CounterEffect.Pong), first)
            assertTrue("a later collector must not get the same effect again", second.isEmpty())
        }

    @Test
    fun effectSentBeforeCollectionIsBuffered() =
        runTest {
            val viewModel = CounterViewModel()
            viewModel.onIntent(CounterIntent.Ping)

            val received = mutableListOf<CounterEffect>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.effects.toList(received) }

            assertEquals(listOf(CounterEffect.Pong), received)
        }
}
