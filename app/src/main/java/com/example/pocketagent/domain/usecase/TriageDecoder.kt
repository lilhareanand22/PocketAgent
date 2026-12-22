package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/**
 * Decodes a reply's text into [TicketTriage] on the device, whatever the mode (Phase 5, design D6).
 *
 * Strict mode makes the API follow the schema, but the app still checks: Prompt only and JSON mode
 * guarantee nothing about the shape, and decoding is the last safety net in every mode. The three
 * steps give each kind of mismatch its own reason:
 * 1. is it a JSON object at all?
 * 2. are exactly the schema's fields present?
 * 3. does each value have the right type and an allowed value?
 *
 * Nothing is repaired: a code fence, `"High"` or an extra field is reported, not fixed.
 */
class TriageDecoder
    @Inject
    constructor() {
        fun decode(
            text: String,
            mode: OutputMode,
        ): TriageOutcome {
            val element = parseObject(text)
            val shapeProblem = if (element == null) MismatchReason.NotJson else shapeProblem(element)
            return when {
                shapeProblem != null -> mismatch(mode, text, shapeProblem)
                else -> decodeValues(text, requireNotNull(element), mode)
            }
        }

        /** The reply as a JSON object, or null when it is not one (plain text, a fence, an array). */
        private fun parseObject(text: String): JsonObject? =
            // runCatching: any parse failure simply means "not JSON"; there is nothing to rethrow.
            runCatching { strictJson.parseToJsonElement(text) }.getOrNull() as? JsonObject

        /** Missing fields first, then unknown ones; null when the keys are exactly the schema's. */
        private fun shapeProblem(element: JsonObject): MismatchReason? {
            val missing = FIELDS.filter { it !in element.keys }
            val unknown = element.keys.filter { it !in FIELDS }
            return when {
                missing.isNotEmpty() -> MismatchReason.MissingFields(missing)
                unknown.isNotEmpty() -> MismatchReason.UnknownFields(unknown)
                else -> null
            }
        }

        /** Step 3: the values' types and allowed values, checked by decoding. */
        private fun decodeValues(
            text: String,
            element: JsonObject,
            mode: OutputMode,
        ): TriageOutcome =
            try {
                // Decoded from the text, not from [element]: the string decoder's messages carry
                // the JSON path of the bad value ("at path: $.priority"); the tree decoder's do not.
                val triage = strictJson.decodeFromString(TicketTriage.serializer(), text)
                TriageOutcome.Parsed(mode, triage, prettyJson.encodeToString(JsonElement.serializer(), element))
            } catch (e: IllegalArgumentException) {
                // SerializationException is an IllegalArgumentException, so this catches both.
                val detail =
                    e.message
                        .orEmpty()
                        .lineSequence()
                        .first()
                mismatch(mode, text, MismatchReason.InvalidValue(field = fieldIn(detail), detail = detail))
            }

        private fun mismatch(
            mode: OutputMode,
            text: String,
            reason: MismatchReason,
        ) = TriageOutcome.SchemaMismatch(mode = mode, rawText = text, reason = reason)

        /**
         * The field named in a kotlinx-serialization message, taken from its JSON path
         * (`... at path: $.priority`) or from a quoted field name. Null when neither is there;
         * the UI then shows the detail alone. Messages are library text, so a test pins them.
         */
        private fun fieldIn(detail: String): String? {
            val fromPath = PATH.find(detail)?.groupValues?.get(1)
            return fromPath ?: FIELDS.firstOrNull { "'$it'" in detail }
        }

        private companion object {
            /**
             * The library default: unknown keys fail, absent fields are not filled with null,
             * enums are case-sensitive and nothing is lenient. The app's shared Json is lenient in
             * exactly the ways that would hide a mismatch (design D6).
             */
            val strictJson = Json

            val prettyJson = Json { prettyPrint = true }

            @OptIn(ExperimentalSerializationApi::class)
            val FIELDS: List<String> =
                TicketTriage
                    .serializer()
                    .descriptor.elementNames
                    .toList()

            val PATH = Regex("""\$\.(\w+)""")
        }
    }
