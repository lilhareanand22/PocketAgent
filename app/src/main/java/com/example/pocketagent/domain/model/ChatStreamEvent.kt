package com.example.pocketagent.domain.model

/**
 * One event of a streamed reply (design D5). A stream emits zero or more [TextDelta]s and then
 * exactly one [Finished] or [Failed]. Failures are events, not exceptions, so a `when` over
 * the events handles every outcome, as with [AiResult].
 */
sealed interface ChatStreamEvent {
    /** The next piece of reply text, to append to what arrived before. */
    data class TextDelta(
        val text: String,
    ) : ChatStreamEvent

    /** The reply ended normally. */
    data class Finished(
        val reason: FinishReason,
        /** Token counts, when the provider sent them. */
        val usage: TokenUsage? = null,
    ) : ChatStreamEvent

    /** The stream failed; text already received stays valid. */
    data class Failed(
        val error: AiError,
    ) : ChatStreamEvent
}

/** Why a reply ended (the provider's `finish_reason`). */
enum class FinishReason {
    /** The model finished its answer. */
    STOP,

    /** The reply hit the length limit, so it is cut off. */
    LENGTH,

    /** Any other or missing reason. */
    OTHER,
}

/** Tokens a request was billed for. */
data class TokenUsage(
    val promptTokens: Int,
    val completionTokens: Int,
    val totalTokens: Int,
)
