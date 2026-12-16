package com.example.pocketagent.domain.model

/**
 * Who wrote a message. Chat models are trained on this three-role format:
 * - [SYSTEM]: instructions from the app that set the assistant's behaviour; the user never sees it.
 * - [USER]: what the person typed.
 * - [ASSISTANT]: what the model answered. Sending earlier answers back is how the model
 *   "remembers" the conversation, because the API itself keeps no state between calls.
 */
enum class ChatRole { SYSTEM, USER, ASSISTANT }

/** One message of a conversation, independent of any provider's wire format. */
data class ChatMessage(
    val role: ChatRole,
    val content: String,
)
