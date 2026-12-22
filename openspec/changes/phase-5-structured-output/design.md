# Design

## Context

See proposal.md for why, and `specs/structured-output/spec.md` for the required behavior. The relevant current state:

- **OpenAI client.** `AIRepositoryImpl` sends `ChatCompletionRequest` through Retrofit's `OpenAiApi`, maps every throwable with `OpenAiErrorMapper`, and caps replies at `MAX_COMPLETION_TOKENS = 4096`. `ChatCompletionRequest` already has optional `tools` and `reasoning_effort`. `MessageDto` has `role`, `content`, `tool_calls` and `tool_call_id`, and no `refusal`. `FunctionDefinitionDto.strict` exists from Phase 4.
- **Shared `Json`** (`createJson()`): `ignoreUnknownKeys = true`, `explicitNulls = false`, no `encodeDefaults`. That suits the wire DTOs. It would be wrong for decoding the triage, though: it ignores extra keys, and with `explicitNulls = false` a *missing* nullable field decodes as null. Both would hide exactly the mismatches the spec requires to be shown.
- **Schemas today** are written by hand with `buildJsonObject` (`singlePropertySchema` in `data/tools/DummyJsonFailures.kt`).
- **Finish reasons.** `ChatStreamEvent` already has a domain finish-reason type and the repository maps `finish_reason` text to it (`toFinishReason()`).
- **Structured tab** is a placeholder (`StructuredOutputScreen`, `StructuredOutputUiState`, `StructuredOutputViewModel`). `PlaceholderViewModelsTest` expects it to be one.
- **Shared UI.** `MissingKeyBanner`, `ErrorCard` and `AiError.messageRes()` are in `presentation/components` since Phase 4.
- **Konsist rules:** domain imports nothing from Android, Retrofit, OkHttp, data or presentation; kotlinx-serialization is allowed in domain (Phase 4 uses `JsonObject` there).
- **User decisions:** ticket triage; a Prompt only / JSON mode / Strict schema toggle; a hand-written schema kept in step with the data class by a test.

## Goals / Non-Goals

**Goals:**
- Show on one screen the gap between "asked for JSON", "guaranteed JSON" and "guaranteed schema", with on-device decoding as the second safety net in every mode.
- Keep the decode path in plain, JVM-testable domain code, so every mismatch case is a unit test.
- Make it impossible for the hand-written schema and the data class to drift apart silently.

**Non-Goals:**
- Generating JSON Schema from the `@Serializable` descriptor at runtime.
- Repairing replies: no stripping of code fences, no case-insensitive enums, no retrying a mismatch automatically.
- Streaming partial JSON, history of past triages, comparing modes side by side.
- Structured output through tool calls (`strict` function arguments already exist from Phase 4) or the Responses API.
- Changing Chat or Agent requests.

## Decisions

### D1. Wire format: optional `response_format` and `refusal`
New DTOs in `ChatCompletionDtos.kt`:

- `ResponseFormatDto(type: String, jsonSchema: JsonSchemaFormatDto? = null)`, with `@SerialName("json_schema")`;
- `JsonSchemaFormatDto(name: String, strict: Boolean, schema: JsonObject)`.

New optional fields, defaulting to null:

- `ChatCompletionRequest.responseFormat` (`response_format`);
- `MessageDto.refusal`.

`type` has **no default**, for the same reason as `ToolDto.type` (Phase 4 D1): with `encodeDefaults = false` a default `"json_object"` would be left out of the body. Because of `explicitNulls = false`, Chat and Agent bodies serialize exactly as before; the existing body tests prove it.

*Alternative:* a separate request DTO for structured calls. Rejected for the same reason as in Phase 4: it would duplicate `model`, `messages` and `max_completion_tokens`.

### D2. Domain types
In `domain/model/StructuredModels.kt`:

- `TicketTriage`, `@Serializable`: `category: TicketCategory`, `priority: TicketPriority`, `sentiment: TicketSentiment`, `summary: String`, `customerName: String?`, `orderId: String?`, `actionItems: List<String>`.
  - **No default values.** A property with a default is optional to kotlinx-serialization, but strict mode requires every field. Nullable without a default means "required, may be null", which is exactly strict mode's `["string","null"]`.
  - The three enums use `@SerialName` with the snake_case wire values (`product_defect`, `urgent`, ...).
- `OutputMode { PROMPT_ONLY, JSON_MODE, STRICT_SCHEMA }`.
- `ResponseFormat`, a sealed interface: `JsonObject` and `JsonSchema(name, schema: JsonObject, strict: Boolean)`. Prompt only passes `null`. This keeps `OutputMode`, a UI concept, out of the repository.
- `StructuredReply(content: String?, refusal: String?, finishReason)`: what the repository returns.
- `TriageOutcome`, a sealed interface, each case carrying its `mode`:
  - `Parsed(triage, prettyJson)`;
  - `SchemaMismatch(rawText, reason: MismatchReason)`;
  - `CutOff(partialText)`;
  - `Refused(message)`.
- `MismatchReason`, a sealed interface: `NotJson`, `MissingFields(names)`, `UnknownFields(names)`, `InvalidValue(field: String?, detail)`.

*Why is a mismatch an outcome and not an `AiError`?* `AiError` means "the provider call failed" (spec `ai-error-handling`). Here the call succeeded and the reply did not fit, which is what the demo is about. As in Phase 4, `AiError` stays the provider-failure set and the screen has its own outcome type.

### D3. The schema, written by hand, checked by a test
`domain/model/TicketTriageSchema.kt` holds `TICKET_TRIAGE_SCHEMA_NAME = "ticket_triage"` and `TICKET_TRIAGE_SCHEMA: JsonObject`, built with `buildJsonObject`:

- `type: object`, `additionalProperties: false`, `required` listing all seven fields;
- enums as `{"type":"string","enum":[...]}`;
- `customerName` and `orderId` as `{"type":["string","null"]}`;
- `actionItems` as `{"type":"array","items":{"type":"string"}}`;
- a `description` on each field, which also guides the model.

`TicketTriageSchemaTest` compares the schema with `TicketTriage.serializer().descriptor`:

- property names and `required` both equal the descriptor's element names;
- no element is optional (`isElementOptional` is false for all);
- an element is nullable exactly when its schema type includes `"null"`;
- each enum's `enum` list equals the enum descriptor's element names (its serial names);
- `actionItems` is a list of strings on both sides;
- `additionalProperties` is false.

So adding, renaming or making optional a field on one side only fails the build's unit tests.

*Alternative:* generate the schema from the descriptor. Rejected for this phase (user decision): the schema is the thing being taught and should be readable as written, and a generator is a topic of its own.

### D4. Prompts per mode
In `domain/model/StructuredPrompts.kt`:

- `FIELD_GUIDE`: a plain-text description of the seven fields and their allowed values, used by Prompt only and JSON mode;
- Prompt only: role and task, then `FIELD_GUIDE`, then "Reply with only the object.";
- JSON mode: the same, worded "Reply with a JSON object ...". It must contain "JSON", or the API rejects `json_object` with a 400. A test asserts the word is there.
- Strict schema: role and task only; the field rules are in the schema.

The user message is the ticket text as entered, trimmed.

### D5. Repository: one more provider call
`AIRepository.completeStructured(messages: List<ChatMessage>, format: ResponseFormat?): AiResult<StructuredReply>`:

- the same missing-key short-circuit, `CancellationException` rethrow and `OpenAiErrorMapper` as `complete()`;
- maps `ResponseFormat` to `ResponseFormatDto` (`json_object`, or `json_schema` with `strict`);
- no `reasoning_effort` (the model's default applies; see Open Questions);
- returns `content`, `refusal` and the mapped finish reason of `choices[0]` without judging them, except that a reply with no choices, or with neither content nor refusal and a finish reason other than `length`, is `InvalidResponse`, as in Chat.

Deciding what the reply *means* is the use case's job (D6), as in Phase 4.

### D6. `TriageTicketUseCase`: build, send, decode
`suspend operator fun invoke(ticket: String, mode: OutputMode): AiResult<TriageOutcome>`:

```
messages = [System(prompt(mode)), User(ticket.trim())]
format   = null | ResponseFormat.JsonObject | ResponseFormat.JsonSchema(name, TICKET_TRIAGE_SCHEMA, strict = true)
reply    = repository.completeStructured(messages, format)
Failure                      -> Failure(error)                       // provider failure, unchanged
reply.refusal != null        -> Refused(refusal)
finishReason == LENGTH       -> CutOff(content ?: "")
otherwise                    -> TriageDecoder.decode(content)
```

A blank ticket returns `Failure(InvalidResponse)` without a request, as `conversationFor` does in Chat; the UI already prevents it.

`TriageDecoder` (domain, pure) decodes in three steps, so each mismatch gets a clear reason:

1. `Json.parseToJsonElement(text)`; if that fails, or the element is not an object → `NotJson`. A fenced reply fails here; it is not cleaned up (Non-Goals).
2. Compare the object's keys with the descriptor's element names: missing → `MissingFields`, extra → `UnknownFields`.
3. `strictJson.decodeFromString(TicketTriage.serializer(), text)`; a `SerializationException` (for example `"High"`, or a number for `summary`) → `InvalidValue`, with the field taken from the exception's `$.field` path when present and the message as detail. It decodes the text, not the parsed element: found during task 3.1, the tree decoder's messages have no JSON path ("TicketPriority does not contain element with name 'High'"), while the string decoder's do.

Success → `Parsed(triage, prettyJson)`, where `prettyJson` is the element re-encoded with `prettyPrint`. The UI shows it and needs no JSON library.

`strictJson` is the library default `Json {}`: unknown keys fail, absent fields are not filled with null, enums are case-sensitive and there is no lenient parsing. The shared `Json` is deliberately not used (Context).

### D7. Presentation
- **`StructuredOutputUiState`:**
  - `ticket`, `mode` (default `STRICT_SCHEMA`), `isRunning`;
  - `outcome: TriageOutcome?`, `failure: AiError?`, `isConfigured`;
  - `lastRequest: TriageRequest(ticket, mode)?`, which is what Retry resends;
  - derived `canTriage` (configured, non-blank, not running) and `canRetry`.
- **`StructuredOutputViewModel`** injects `TriageTicketUseCase` and `IsAiConfiguredUseCase` and keeps one job:
  - `onTicketChange` (also used by the sample chips, which pass the sample's text: the samples are resources, which the ViewModel does not read) and `onModeSelected`;
  - `triage()`: records `lastRequest`, clears the failure, keeps the ticket;
  - `retry()`: resends `lastRequest`, for a retryable failure (all but `MissingApiKey` and `InvalidApiKey`) or a `CutOff` outcome;
  - `dismissError()`.
  - The outcome is replaced only when a new reply arrives; a failure leaves the previous outcome hidden behind the error card and clears it on the next success.
- **`StructuredOutputScreen`** (stateless, like Chat and Agent), from top to bottom:
  - missing-key banner;
  - mode segmented buttons;
  - sample chips (a horizontally scrolling row);
  - multi-line ticket field and the Triage button with progress;
  - error card, or the outcome.
- **Outcome composables** in `presentation/structuredoutput/TriageOutcomeCards.kt`:
  - `TriageResultCard`: three chips, summary, name and order id ("Not given" for null), action items, mode label, and an expandable "Raw JSON" section (`rememberSaveable`, collapsed by default);
  - `SchemaMismatchCard`, `CutOffCard` (with Retry) and `RefusalCard`.
  - Enum labels and mismatch reasons are string resources; field names inside reasons are shown as they are.
- **Samples** are a string-array resource of four tickets:
  1. a refund request with a name and order number;
  2. a late delivery with an order number only;
  3. an angry, all-caps defect report with no name or order;
  4. a polite, mixed-topic message (account and billing). Its wording tempts a prompt-only reply to use a value outside the enums.

### D8. Tests and Konsist
- `PlaceholderViewModelsTest` stops expecting Structured to be a placeholder.
- No new Konsist rule. The existing rules already keep `TriageTicketUseCase`, `TriageDecoder` and the schema free of Android, Retrofit and data imports.

## Risks / Trade-offs

- **[Configured model rejects `json_schema` or strict mode]** OpenAI answers 400, shown as "invalid response" with the provider's message. → The manual check (task 7) catches it. Prompt only and JSON mode still work, so the tab stays usable.
- **[Reasoning tokens use up the 4096 limit]** With the model's default reasoning, a reply could stop at `length`. → It is shown as cut off with Retry (spec). If it happens in the manual check, set `reasoning_effort` on structured requests only (Open Questions).
- **[Prompt only works too well]** A good model may return clean JSON every time, so the mismatch path is never seen. → The mixed-topic sample is written to tempt an invalid value. Unit tests cover every mismatch reason regardless, and the guide explains the cases.
- **[Exception messages as reasons]** The field name for `InvalidValue` comes from kotlinx-serialization's message text, which can change between versions. → Steps 1 and 2 of D6 catch missing and unknown fields without relying on messages; `InvalidValue.field` is nullable and the UI falls back to the detail text. A test pins the current behavior for `"High"`.
- **[Schema drift]** The schema and data class are separate code. → `TicketTriageSchemaTest` (D3).
- **[Untrusted ticket text]** A ticket can contain instructions ("ignore the above"). → The output is constrained to the schema and only displayed; nothing acts on it. Proper handling is Phase 6.

## Migration Plan

Nothing to migrate: the change replaces a placeholder tab and adds optional request fields. To roll back, revert the change; Chat and Agent do not depend on it.

## Resolved During the Manual Check

- **`reasoning_effort` for structured requests: keep the model's default (not sent).** On the emulator against the configured model (task 7.1), each structured request took about 2.1–2.4 s (OkHttp timings), used about 60 reasoning tokens out of the 4096-token limit, and ended with `finish_reason: "stop"`; no reply was cut off. Strict `json_schema` was accepted. Unlike tool calls (Phase 4 D1), structured output does not require reasoning off, so there is no reason to send the field.
- **Prompt only did not fail in practice.** All four samples, and a ticket that asked for Spanish, an extra `language` field and capital-letter priority, decoded cleanly in Prompt only mode; the model kept the field names and lower-case enum values and only wrote the summary in Spanish. This is the "Prompt only works too well" risk above: the mismatch path is covered by `TriageDecoderTest` and `StructuredOutputScreenTest`, and the guide explains why it still matters with other models and prompts.
