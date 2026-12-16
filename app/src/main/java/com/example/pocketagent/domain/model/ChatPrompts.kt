package com.example.pocketagent.domain.model

/**
 * Prompts that define the assistant's behaviour. They are product rules, not transport
 * details, so they live in the domain (design D3). Phase 6 adds the scope rules here.
 */
object ChatPrompts {
    /** Sent as the first message of every request; never stored in or shown with the history. */
    const val SYSTEM: String =
        "You are PocketAgent, a helpful assistant inside an Android app. " +
            "Answer clearly and concisely in plain language. " +
            "If you are not sure about something, say so instead of guessing."
}
