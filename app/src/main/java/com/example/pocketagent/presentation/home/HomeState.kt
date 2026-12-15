package com.example.pocketagent.presentation.home

/** Everything the Home screen shows. Immutable: change it only through MviViewModel.setState. */
data class HomeState(
    val greeting: String = "",
    val isLoading: Boolean = false,
)
