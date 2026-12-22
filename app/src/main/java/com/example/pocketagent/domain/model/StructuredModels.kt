package com.example.pocketagent.domain.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/*
 * Structured output (Phase 5, design D2): the support-ticket triage the model must return, how the
 * app asks for it, and what came back.
 */

/**
 * The model's triage of one customer ticket, decoded from its JSON reply.
 *
 * No property has a default value, on purpose. To kotlinx-serialization a default makes a field
 * optional, but OpenAI's strict mode requires every field to be present. Nullable *without* a
 * default means "required, may be null", which is exactly strict mode's `["string","null"]`.
 * `TicketTriageSchemaTest` keeps this class and [TICKET_TRIAGE_SCHEMA] in step.
 */
@Serializable
data class TicketTriage(
    val category: TicketCategory,
    val priority: TicketPriority,
    val sentiment: TicketSentiment,
    /** One sentence saying what the customer wants. */
    val summary: String,
    /** Null when the ticket does not give a name. */
    val customerName: String?,
    /** Null when the ticket does not give an order number. */
    val orderId: String?,
    /** Short next steps for the support agent; may be empty. */
    val actionItems: List<String>,
)

/** What the ticket is about. [SerialName] is the exact value on the wire (case-sensitive). */
@Serializable
enum class TicketCategory {
    @SerialName("billing")
    BILLING,

    @SerialName("shipping")
    SHIPPING,

    @SerialName("product_defect")
    PRODUCT_DEFECT,

    @SerialName("account")
    ACCOUNT,

    @SerialName("other")
    OTHER,
}

/** How soon support should act. */
@Serializable
enum class TicketPriority {
    @SerialName("low")
    LOW,

    @SerialName("medium")
    MEDIUM,

    @SerialName("high")
    HIGH,

    @SerialName("urgent")
    URGENT,
}

/** The customer's tone. */
@Serializable
enum class TicketSentiment {
    @SerialName("positive")
    POSITIVE,

    @SerialName("neutral")
    NEUTRAL,

    @SerialName("negative")
    NEGATIVE,
}

/** The three ways of asking for JSON that the Structured tab compares (spec "Output mode selection"). */
enum class OutputMode {
    /** Fields described in the system prompt only; no `response_format`. */
    PROMPT_ONLY,

    /** `response_format: json_object`: any valid JSON object, of any shape. */
    JSON_MODE,

    /** `response_format: json_schema` with `strict: true`: JSON that follows the schema. */
    STRICT_SCHEMA,
}

/**
 * The response format a structured request asks the API for. Prompt-only requests pass `null`,
 * so the repository never needs to know about [OutputMode], which is a screen concept.
 */
sealed interface ResponseFormat {
    /** Any valid JSON object. */
    data object JsonObject : ResponseFormat

    /**
     * JSON that follows [schema], named [name]; [strict] makes the API enforce it. The schema type
     * is written in full because the nested [JsonObject] above shadows kotlinx's class here.
     */
    data class JsonSchema(
        val name: String,
        val schema: kotlinx.serialization.json.JsonObject,
        val strict: Boolean,
    ) : ResponseFormat
}

/**
 * The reply to a structured request, as the provider sent it, not yet judged (design D5):
 * the text, a refusal, and why generation stopped.
 */
data class StructuredReply(
    val content: String?,
    val refusal: String?,
    val finishReason: FinishReason,
)

/** What a triage request produced (design D2). Every case says which [mode] asked for it. */
sealed interface TriageOutcome {
    val mode: OutputMode

    /** The reply decoded into [triage]; [prettyJson] is the reply re-encoded for the raw view. */
    data class Parsed(
        override val mode: OutputMode,
        val triage: TicketTriage,
        val prettyJson: String,
    ) : TriageOutcome

    /** The reply did not fit [TicketTriage]; [rawText] is the reply exactly as received. */
    data class SchemaMismatch(
        override val mode: OutputMode,
        val rawText: String,
        val reason: MismatchReason,
    ) : TriageOutcome

    /** The reply stopped at the token limit, so [partialText] is incomplete and was not decoded. */
    data class CutOff(
        override val mode: OutputMode,
        val partialText: String,
    ) : TriageOutcome

    /** The model declined to answer, with its [message]. */
    data class Refused(
        override val mode: OutputMode,
        val message: String,
    ) : TriageOutcome
}

/** Why a reply did not decode into [TicketTriage] (spec "Replies that do not match the schema"). */
sealed interface MismatchReason {
    /** The text is not a JSON object (also: JSON inside a Markdown code fence). */
    data object NotJson : MismatchReason

    /** Required fields that are absent. */
    data class MissingFields(
        val names: List<String>,
    ) : MismatchReason

    /** Fields the schema does not have. */
    data class UnknownFields(
        val names: List<String>,
    ) : MismatchReason

    /** A field has a value of the wrong type or outside its allowed set; [field] when known. */
    data class InvalidValue(
        val field: String?,
        val detail: String,
    ) : MismatchReason
}
