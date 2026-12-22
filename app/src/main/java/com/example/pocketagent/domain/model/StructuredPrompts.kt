package com.example.pocketagent.domain.model

/**
 * System prompts for ticket triage, one per [OutputMode] (Phase 5, design D4). Like [ChatPrompts]
 * they are product rules, so they live in the domain.
 *
 * Prompt only and JSON mode can only *describe* the fields, so they carry [FIELD_GUIDE]. Strict
 * mode sends the rules as a schema, which the API enforces, so its prompt states only the task.
 */
object StructuredPrompts {
    private const val ROLE =
        "You are a support-ticket triage assistant. Read the customer's ticket and classify it."

    /** The fields and their allowed values, in words; generated from the enums so they cannot drift. */
    val FIELD_GUIDE: String =
        """
        |Return an object with exactly these fields:
        |- category: one of ${TicketCategory.entries.joinToString { it.wireName }}
        |- priority: one of ${TicketPriority.entries.joinToString { it.wireName }}
        |- sentiment: one of ${TicketSentiment.entries.joinToString { it.wireName }}
        |- summary: one sentence saying what the customer wants
        |- customerName: the customer's name, or null if not given
        |- orderId: the order number without '#', or null if not given
        |- actionItems: a list of short next steps for the support agent (may be empty)
        """.trimMargin()

    /** Prompt only: the field guide and a request for the object, nothing enforced. */
    val PROMPT_ONLY: String = "$ROLE\n$FIELD_GUIDE\nReply with only the object."

    /**
     * JSON mode: the same guide. It must contain the word "JSON": the API rejects
     * `response_format: json_object` with a 400 when no message mentions JSON.
     */
    val JSON_MODE: String = "$ROLE\n$FIELD_GUIDE\nReply with a single JSON object and nothing else."

    /** Strict schema: the task only; the fields and values come from the schema. */
    const val STRICT_SCHEMA: String = "$ROLE Fill in every field of the response schema."

    /** The system prompt for [mode]. */
    fun forMode(mode: OutputMode): String =
        when (mode) {
            OutputMode.PROMPT_ONLY -> PROMPT_ONLY
            OutputMode.JSON_MODE -> JSON_MODE
            OutputMode.STRICT_SCHEMA -> STRICT_SCHEMA
        }
}
