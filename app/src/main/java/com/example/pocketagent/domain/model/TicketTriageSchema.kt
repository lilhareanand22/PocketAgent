package com.example.pocketagent.domain.model

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject

/*
 * The JSON Schema of [TicketTriage], written by hand so it can be read as it is sent (Phase 5,
 * design D3). `TicketTriageSchemaTest` fails if it and the data class disagree.
 *
 * OpenAI's strict mode accepts only part of JSON Schema and adds rules of its own:
 * - every property must be listed in `required`;
 * - a field that may be empty is a type union with "null", not an optional field;
 * - every object needs `"additionalProperties": false`.
 */

/** The `json_schema.name` sent with the schema; the API uses it in errors and logs. */
const val TICKET_TRIAGE_SCHEMA_NAME: String = "ticket_triage"

/** Every field of [TicketTriage], in declaration order; all are required.
 * Declared before the schema: top-level properties are initialized in file order. */
private val TRIAGE_FIELDS =
    listOf("category", "priority", "sentiment", "summary", "customerName", "orderId", "actionItems")

/** The schema of [TicketTriage], sent as `response_format.json_schema.schema` in Strict mode. */
val TICKET_TRIAGE_SCHEMA: JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            enumProperty("category", "What the ticket is about.", TicketCategory.entries.map { it.wireName })
            enumProperty("priority", "How soon support should act.", TicketPriority.entries.map { it.wireName })
            enumProperty("sentiment", "The customer's tone.", TicketSentiment.entries.map { it.wireName })
            putJsonObject("summary") {
                put("type", "string")
                put("description", "One sentence saying what the customer wants.")
            }
            nullableString("customerName", "The customer's name, or null if the ticket does not give one.")
            nullableString("orderId", "The order number without '#', or null if the ticket does not give one.")
            putJsonObject("actionItems") {
                put("type", "array")
                put("description", "Short next steps for the support agent. May be empty.")
                putJsonObject("items") { put("type", "string") }
            }
        }
        putJsonArray("required") { TRIAGE_FIELDS.forEach { add(JsonPrimitive(it)) } }
        put("additionalProperties", false)
    }

private fun JsonObjectBuilder.enumProperty(
    name: String,
    description: String,
    values: List<String>,
) {
    putJsonObject(name) {
        put("type", "string")
        put("description", description)
        put("enum", JsonArray(values.map(::JsonPrimitive)))
    }
}

private fun JsonObjectBuilder.nullableString(
    name: String,
    description: String,
) {
    putJsonObject(name) {
        put("type", JsonArray(listOf(JsonPrimitive("string"), JsonPrimitive("null"))))
        put("description", description)
    }
}

/*
 * The wire value of each enum entry. Written out rather than read from the serializer, so the
 * schema states the values itself and the test can check them against the @SerialNames.
 */

internal val TicketCategory.wireName: String
    get() =
        when (this) {
            TicketCategory.BILLING -> "billing"
            TicketCategory.SHIPPING -> "shipping"
            TicketCategory.PRODUCT_DEFECT -> "product_defect"
            TicketCategory.ACCOUNT -> "account"
            TicketCategory.OTHER -> "other"
        }

internal val TicketPriority.wireName: String
    get() =
        when (this) {
            TicketPriority.LOW -> "low"
            TicketPriority.MEDIUM -> "medium"
            TicketPriority.HIGH -> "high"
            TicketPriority.URGENT -> "urgent"
        }

internal val TicketSentiment.wireName: String
    get() =
        when (this) {
            TicketSentiment.POSITIVE -> "positive"
            TicketSentiment.NEUTRAL -> "neutral"
            TicketSentiment.NEGATIVE -> "negative"
        }
