package com.example.pocketagent.testutil

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.rules.TestWatcher
import org.junit.runner.Description

/**
 * Replaces `Dispatchers.Main` with a test dispatcher for each test (design D9).
 *
 * `viewModelScope` launches on `Dispatchers.Main`, which does not exist in a plain JVM test.
 * A [StandardTestDispatcher] queues coroutines instead of running them at once, so a test can
 * look at the state *while* a request is pending and then let it finish with `advanceUntilIdle()`.
 * `runTest` picks up this dispatcher's scheduler, so both share one virtual clock.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class MainDispatcherRule(
    val testDispatcher: TestDispatcher = StandardTestDispatcher(),
) : TestWatcher() {
    override fun starting(description: Description) {
        Dispatchers.setMain(testDispatcher)
    }

    override fun finished(description: Description) {
        Dispatchers.resetMain()
    }
}
