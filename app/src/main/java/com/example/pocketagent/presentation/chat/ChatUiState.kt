package com.example.pocketagent.presentation.chat

import androidx.annotation.StringRes
import com.example.pocketagent.R

/**
 * Everything the Chat screen draws. Phase 2 adds the message list, loading and error
 * state; Phase 3 adds streaming. [input] already lives here so the typed text survives
 * switching tabs (spec: app-navigation, "Destination state is preserved").
 */
data class ChatUiState(
    @param:StringRes val titleRes: Int = R.string.chat_title,
    @param:StringRes val descriptionRes: Int = R.string.chat_description,
    val phase: Int = 2,
    val input: String = "",
)
