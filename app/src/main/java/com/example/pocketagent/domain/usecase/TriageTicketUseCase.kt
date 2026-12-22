package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredPrompts
import com.example.pocketagent.domain.model.TICKET_TRIAGE_SCHEMA
import com.example.pocketagent.domain.model.TICKET_TRIAGE_SCHEMA_NAME
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.domain.repository.AIRepository
import javax.inject.Inject

/**
 * Triages one customer ticket in the given [OutputMode] (Phase 5, design D6): builds the request
 * for that mode, sends it, and turns the reply into a [TriageOutcome].
 *
 * A provider failure is an [AiResult.Failure] as everywhere else. A reply that arrived but does
 * not fit (refused, cut off, or not matching the schema) is a *successful* call with that outcome:
 * on this screen, seeing why a reply did not fit is the point.
 */
class TriageTicketUseCase
    @Inject
    constructor(
        private val repository: AIRepository,
        private val decoder: TriageDecoder,
    ) {
        suspend operator fun invoke(
            ticket: String,
            mode: OutputMode,
        ): AiResult<TriageOutcome> {
            val text = ticket.trim()
            // A guard against a caller bug: the screen disables Triage for a blank ticket.
            if (text.isEmpty()) return AiResult.Failure(NO_TICKET)

            val messages =
                listOf(
                    ChatMessage(ChatRole.SYSTEM, StructuredPrompts.forMode(mode)),
                    ChatMessage(ChatRole.USER, text),
                )
            return when (val result = repository.completeStructured(messages, formatFor(mode))) {
                is AiResult.Failure -> {
                    result
                }

                is AiResult.Success -> {
                    val reply = result.value
                    val outcome =
                        when {
                            reply.refusal != null -> {
                                TriageOutcome.Refused(mode, reply.refusal)
                            }

                            reply.finishReason == FinishReason.LENGTH -> {
                                TriageOutcome.CutOff(mode, reply.content.orEmpty())
                            }

                            else -> {
                                decoder.decode(reply.content.orEmpty(), mode)
                            }
                        }
                    AiResult.Success(outcome)
                }
            }
        }

        private fun formatFor(mode: OutputMode): ResponseFormat? =
            when (mode) {
                OutputMode.PROMPT_ONLY -> null
                OutputMode.JSON_MODE -> ResponseFormat.JsonObject
                OutputMode.STRICT_SCHEMA -> STRICT_FORMAT
            }

        private companion object {
            val STRICT_FORMAT =
                ResponseFormat.JsonSchema(
                    name = TICKET_TRIAGE_SCHEMA_NAME,
                    schema = TICKET_TRIAGE_SCHEMA,
                    strict = true,
                )

            val NO_TICKET = AiError.InvalidResponse(detail = "There is no ticket text to triage.")
        }
    }
