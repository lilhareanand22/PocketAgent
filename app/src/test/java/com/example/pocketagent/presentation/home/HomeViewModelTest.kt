package com.example.pocketagent.presentation.home

import com.example.pocketagent.domain.model.Greeting
import com.example.pocketagent.domain.repository.GreetingRepository
import com.example.pocketagent.domain.usecase.GetGreetingUseCase
import com.example.pocketagent.testutil.MainDispatcherRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeViewModelTest {
    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    private val repository =
        object : GreetingRepository {
            override suspend fun getGreeting(name: String) = Greeting("Hi $name")
        }

    private fun viewModel() = HomeViewModel(GetGreetingUseCase(repository))

    @Test
    fun loadIntentPutsGreetingInState() {
        val viewModel = viewModel()

        viewModel.onIntent(HomeIntent.Load("Android"))

        assertEquals(HomeState(greeting = "Hi Android", isLoading = false), viewModel.state.value)
    }

    @Test
    fun greetingClickedSendsShowMessageEffect() =
        runTest {
            val viewModel = viewModel()
            viewModel.onIntent(HomeIntent.Load("Android"))

            viewModel.onIntent(HomeIntent.GreetingClicked)

            assertEquals(HomeEffect.ShowMessage("Hi Android"), viewModel.effects.first())
        }
}
