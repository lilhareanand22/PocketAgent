package com.example.pocketagent.presentation.home

/** One-shot events for the Home screen (shown once, not kept in state). */
sealed interface HomeEffect {
    data class ShowMessage(
        val message: String,
    ) : HomeEffect
}
