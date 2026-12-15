package com.example.pocketagent.presentation.home

import com.example.pocketagent.domain.usecase.GetGreetingUseCase
import com.example.pocketagent.presentation.mvi.MviViewModel

class HomeViewModel(
    private val getGreeting: GetGreetingUseCase,
) : MviViewModel<HomeState, HomeIntent, HomeEffect>(HomeState()) {
    protected override suspend fun handleIntent(intent: HomeIntent) {
        when (intent) {
            is HomeIntent.Load -> load(intent.name)
            HomeIntent.GreetingClicked -> sendEffect(HomeEffect.ShowMessage(state.value.greeting))
        }
    }

    private suspend fun load(name: String) {
        setState { copy(isLoading = true) }
        val greeting = getGreeting(name)
        setState { copy(greeting = greeting.message, isLoading = false) }
    }
}
