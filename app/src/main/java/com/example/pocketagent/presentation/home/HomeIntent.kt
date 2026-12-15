package com.example.pocketagent.presentation.home

/** Every user action the Home screen can send. Sealed, so `when` must handle all of them. */
sealed interface HomeIntent {
    data class Load(
        val name: String,
    ) : HomeIntent

    data object GreetingClicked : HomeIntent
}
