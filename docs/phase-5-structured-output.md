# Phase 5: Structured output

This guide covers Phase 5 only: the Structured tab triages a customer support ticket. The model replies with JSON, and the app decodes it into a `TicketTriage` Kotlin data class. A toggle compares three ways of asking for JSON (Prompt only, JSON mode, Strict schema), and every reply is checked on the device, so you can see where each mode fails. Part A explains the implementation; Part B has 10 interview questions with answers tied to this code.

Source paths below start at `app/src/main/java/com/example/pocketagent/` (written `main/…`) and tests at `app/src/test/java/com/example/pocketagent/` (written `test/…`).

---

## Part A: How it works

### Why structured output

Phases 2 to 4 return free text, which a person can read but code cannot rely on. A real feature needs the answer as **data**: an enum it can switch on, a nullable order id, a list of action items. Structured output is how an LLM reply becomes a typed Kotlin object.

The model always produces text. The question is how much you can trust that text to have the right shape:

```
  Prompt only            JSON mode                   Strict schema
  "reply in JSON"        response_format:            response_format:
                         {type: json_object}         {type: json_schema, strict: true, schema}
      |                       |                            |
  may add a ```json      always valid JSON,          valid JSON that follows the
  fence, prose, or       but any shape: fields       schema: required fields,
  "High" for "high"      may be missing or extra     allowed enum values, no extras
      |                       |                            |
  least reliable  <------------------------------------->  most reliable
```

Whatever the mode, the app decodes the reply itself. The API's guarantee and checking on the device are two separate safety nets.

### The flow through the layers

```
StructuredOutputScreen --triage()--> StructuredOutputViewModel                 presentation
                                        | TriageRequest(ticket, mode)
                                        v
                               TriageTicketUseCase                              domain
                               | 1. prompt + response format for the mode
                               | 2. repository.completeStructured(...)
                               | 3. refusal? cut off? else TriageDecoder.decode(...)
                               v
                               AIRepositoryImpl.completeStructured              data
                               | ChatCompletionRequest + response_format
                               v
                               api.openai.com /v1/chat/completions
```

The use case returns `AiResult<TriageOutcome>`:

```
AiResult.Failure(AiError)          the request failed (timeout, 401, ...)  -> error card + Retry
AiResult.Success(TriageOutcome)
  +-- Parsed(triage, prettyJson)    decoded                                  -> result card
  +-- SchemaMismatch(raw, reason)   arrived, but did not fit                 -> mismatch card
  +-- CutOff(partialText)           finish_reason "length"                   -> cut-off card + Retry
  +-- Refused(message)              message.refusal was set                  -> refusal card
```

A mismatch is a **successful** call with a bad reply, not an `AiError`. `AiError` means "the provider call failed", and on this screen seeing why a reply did not fit is the point.

### The triage result

`main/domain/model/StructuredModels.kt`:

```kotlin
@Serializable
data class TicketTriage(
    val category: TicketCategory,     // billing | shipping | product_defect | account | other
    val priority: TicketPriority,     // low | medium | high | urgent
    val sentiment: TicketSentiment,   // positive | neutral | negative
    val summary: String,
    val customerName: String?,        // required, may be null
    val orderId: String?,             // required, may be null
    val actionItems: List<String>,
)
```

Two details matter:

1. **No default values.** To kotlinx-serialization, a default makes a field optional. Strict mode has no optional fields: every property must be in `required`. Nullable **without** a default means "must be present, may be null", which is exactly strict mode's `{"type": ["string", "null"]}`.
2. **Enums use `@SerialName`** with the exact wire value (`@SerialName("product_defect") PRODUCT_DEFECT`). Decoding is case-sensitive, so `"High"` is a mismatch, not a match.

The same file has `OutputMode`, `ResponseFormat` (`JsonObject` or `JsonSchema(name, schema, strict)`), `StructuredReply` (the raw reply), `TriageOutcome` and `MismatchReason` (`NotJson`, `MissingFields`, `UnknownFields`, `InvalidValue`).

### The schema, written by hand

`main/domain/model/TicketTriageSchema.kt` builds `TICKET_TRIAGE_SCHEMA` with `buildJsonObject`, following strict mode's rules:

- `"type": "object"` and `"additionalProperties": false`;
- all seven fields in `required`;
- enums as `{"type": "string", "enum": [...]}`;
- `customerName` and `orderId` as `{"type": ["string", "null"]}`;
- `actionItems` as `{"type": "array", "items": {"type": "string"}}`;
- a `description` on each field, which also guides the model.

It is written by hand on purpose: the schema is what this phase teaches, so it should read exactly as it is sent. The risk of writing it by hand is **drift**: someone adds a field to the data class and forgets the schema. `test/domain/model/TicketTriageSchemaTest` stops that by comparing the schema with `TicketTriage.serializer().descriptor`, the same metadata decoding uses:

| Check | Catches |
|---|---|
| property names = descriptor element names | a field added, removed or renamed on one side |
| `required` = all element names | a field left out of `required` |
| no element `isElementOptional` | a default value added to the data class |
| nullable ⇔ schema type includes `"null"` | `String?` vs `"string"` mismatches |
| each `enum` list = the enum's serial names | an enum value added or renamed |
| `actionItems` is a list of strings on both sides | a type change |
| `additionalProperties` is false | extra fields allowed by mistake |

During implementation, adding `= null` to `orderId` made exactly one check fail ("no field of the data class is optional").

### The three modes on the wire

`main/domain/model/StructuredPrompts.kt` has one system prompt per mode, and `TriageTicketUseCase.formatFor(mode)` picks the response format:

| Mode | System prompt | `response_format` |
|---|---|---|
| Prompt only | role + `FIELD_GUIDE` + "Reply with only the object." | none |
| JSON mode | role + `FIELD_GUIDE` + "Reply with a single JSON object …" | `{"type":"json_object"}` |
| Strict schema | role + "Fill in every field of the response schema." | `{"type":"json_schema","json_schema":{"name":"ticket_triage","strict":true,"schema":{…}}}` |

- `FIELD_GUIDE` is built from the enums' wire names, so the prompt cannot drift from the enums either.
- JSON mode's prompt **must contain the word "JSON"**: the API rejects `json_object` with a 400 otherwise. `StructuredPromptsTest` checks it.
- Strict mode's prompt does not repeat the field guide, because the schema carries the rules and the API enforces them.

The wire DTOs are in `main/data/remote/openai/ChatCompletionDtos.kt`:

- `ResponseFormatDto(type, jsonSchema)` and `JsonSchemaFormatDto(name, strict, schema)`;
- an optional `ChatCompletionRequest.responseFormat` (`response_format`);
- an optional `MessageDto.refusal`.

`type` has **no default value**, the same lesson as Phase 4's `ToolDto.type`: the shared `Json` does not encode defaults, so `val type = "json_object"` would silently disappear from the body. Because the shared `Json` has `explicitNulls = false`, Chat and Agent bodies are unchanged; their existing tests prove it.

### The repository: report, don't judge

`AIRepositoryImpl.completeStructured(messages, format)` uses the same pattern as `complete()`:

- no key → `MissingApiKey` without a request;
- `CancellationException` rethrown;
- other exceptions through `OpenAiErrorMapper`.

It returns `StructuredReply(content, refusal, finishReason)` for `choices[0]` **without deciding what it means**. It rejects only an empty reply: no choices, or neither text nor refusal (unless `finish_reason` is `length`, which explains the empty text). Deciding what the reply means is the use case's job, as in Phase 4.

No `reasoning_effort` is sent: structured output, unlike tools, does not need reasoning off. The emulator check confirmed the default is fine (see below).

### Decoding on the device

`main/domain/usecase/TriageDecoder.kt` checks a reply in three steps, so each failure gets a precise reason:

```
text --> 1. parseToJsonElement      not JSON / not an object  --> NotJson
           (runCatching)            (a ```json fence fails here; nothing is cleaned up)
     --> 2. compare keys with        missing                   --> MissingFields([...])
            the descriptor           extra                     --> UnknownFields([...])
     --> 3. decodeFromString         "High", 42 for a string   --> InvalidValue(field, detail)
     --> Parsed(triage, prettyJson)
```

Three decisions matter here:

1. **Its own `Json`.** The decoder uses the library default `Json`, not the app's shared one. The shared one (`createJson()`) has `ignoreUnknownKeys = true` and `explicitNulls = false`, which suit wire DTOs. For this check they are wrong: an extra field would be ignored, and a *missing* nullable field would quietly decode as null. Those are exactly the mismatches the screen must show.
2. **Nothing is repaired.** No stripping of code fences, no case-insensitive enums, no automatic retry. Repairing would hide what each mode really returns.
3. **Step 3 decodes the text, not the parsed tree.** Found during implementation: for `"High"`, the tree decoder's message is "TicketPriority does not contain element with name 'High'", with no field. The string decoder's message includes `at path: $.priority`, so `fieldIn()` can name the field. Library messages can change between versions, so `TriageDecoderTest` pins this behavior, and `InvalidValue.field` is nullable for when no field can be found.

On success, `prettyJson` is the reply re-encoded with `prettyPrint = true`, so the UI can show the raw JSON without a JSON library of its own.

### The use case

`main/domain/usecase/TriageTicketUseCase.kt`:

```
ticket.trim() blank        -> Failure(InvalidResponse), no request
messages = [System(StructuredPrompts.forMode(mode)), User(ticket)]
reply    = repository.completeStructured(messages, formatFor(mode))
Failure                    -> returned unchanged
reply.refusal != null      -> Refused(mode, refusal)
finishReason == LENGTH     -> CutOff(mode, content)       // not decoded: it is incomplete
otherwise                  -> decoder.decode(content, mode)
```

Every outcome carries the **mode** that produced it, so the card can say "From Strict schema" even after the user switches the toggle.

### The ViewModel and the screen

`main/presentation/structuredoutput/StructuredOutputUiState.kt` holds:

- `ticket`, `mode` (default `STRICT_SCHEMA`) and `isRunning`;
- `outcome` and `failure`;
- `lastRequest: TriageRequest(ticket, mode)`;
- `isConfigured`.

It derives two flags:

- `canTriage`: a key, a non-blank ticket, and nothing running;
- `canRetry`: a retryable failure (not a missing or invalid key), or a `CutOff` outcome. A schema mismatch gets no Retry, because sending it again is just another Triage tap.

`StructuredOutputViewModel`:

- `triage()` keeps the ticket in the input, so the same ticket can be compared across modes.
- `retry()` resends `lastRequest`, the ticket and mode that failed, even if the user has since changed the mode or the text.
- The sample chips call `onTicketChange(sampleText)`. The samples are a string-array resource, and the ViewModel does not read resources.

`StructuredOutputScreen` (stateless, like Chat and Agent) shows, from top to bottom:

- the missing-key banner;
- `SingleChoiceSegmentedButtonRow` with the three modes;
- the sample chips;
- the ticket field and the Triage button with progress;
- then the error card or the outcome card.

`TriageOutcomeCards.kt` draws:

- the result card: chips, summary, "Not given" for null fields, action items, and a **Raw JSON** section collapsed by default (`rememberSaveable`, because it is view state);
- the mismatch, cut-off and refusal cards.

The four samples are written to exercise the cases:

1. **Refund:** a name and an order number;
2. **Late delivery:** an order number only;
3. **Angry defect:** all caps, neither name nor order;
4. **Mixed topics:** account and billing, with "not urgent-ish, but kind of important", to tempt Prompt only into an invalid value.

### What the emulator check showed

Run against the real API on the configured model:

| Check | Result |
|---|---|
| Strict schema on the samples | Every reply decoded. "Angry defect" gave `null` for both name and order ("Not given" twice). Strict `json_schema` was accepted |
| JSON mode | Valid, decodable JSON on every try |
| Prompt only | **No mismatch.** All 4 samples decoded, and so did a ticket asking for Spanish, an extra `language` field and capital-letter priority; only the summary came back in Spanish |
| Latency, tokens | About 2.1–2.4 s per request; about 60 reasoning tokens of the 4096 limit; `finish_reason: "stop"`, never cut off |
| Offline, then Retry | "Can't reach OpenAI…" with Dismiss and Retry. Retry after switching to Prompt still sent `json_schema` |
| Logcat | `response_format` absent, `json_object` or `json_schema` as expected; no `reasoning_effort`; `Authorization` redacted; the key never appears |

The Prompt-only result is a lesson in itself: a strong model following a clear field guide usually gets it right, which is exactly why the failures are dangerous. They are rare, so they reach production unnoticed. The unit tests cover every mismatch reason, and the decoder catches them on any model.

### How the tests cover it

| Test | What it proves |
|------|----------------|
| `test/domain/model/TicketTriageSchemaTest` | The schema and the data class agree on fields, required, nullability, enums and types (9 tests) |
| `test/domain/model/StructuredPromptsTest` | JSON mode mentions "JSON"; Prompt only and JSON mode name every field and value; Strict does not repeat the guide |
| `test/data/remote/openai/StructuredOutputDtoTest` | `json_object` and `json_schema` bodies, no `response_format` when unset, a refusal reply parses |
| `test/data/repository/AIRepositoryImplStructuredTest` | The real Retrofit stack against MockWebServer: each mode's body, content, refusal, `length`, empty replies, 401, no request without a key (10 tests) |
| `test/domain/usecase/TriageDecoderTest` | Parsed, nulls, plain text, a code fence, an array, a missing field, an extra field, `"High"` naming `priority`, a number for `summary` |
| `test/domain/usecase/TriageTicketUseCaseTest` | Prompt and format per mode, the trimmed ticket, refusal, cut-off, mismatch, provider failure, a blank ticket |
| `test/presentation/structuredoutput/StructuredOutputViewModelTest` | Default mode, samples, running state, replacement, the mode label kept, Retry rules, dismiss, missing key (12 tests) |
| `test/presentation/structuredoutput/StructuredOutputScreenTest` | The stateless screen under Robolectric: modes, chips, enabled states, every card, Raw JSON expand and collapse, error Retry rules, banner (16 tests) |
| `test/presentation/navigation/PocketAgentNavigationTest` | The ticket and selected mode survive switching to Chat and back |

---

## Part B: Interview questions

### 1. What is structured output, and why not just ask for JSON in the prompt?

Structured output means getting a reply in a fixed, machine-readable shape, usually JSON that matches a schema, so code can use it as data. Asking in the prompt ("reply in JSON with these fields") works most of the time, but nothing enforces it. The model may wrap the JSON in a ```` ```json ```` fence, add a sentence before it, capitalize an enum value, or skip a field it considers empty. In this app that is Prompt only mode, and `TriageDecoder` reports each of those as a `SchemaMismatch`. For a feature that switches on `category` or stores `orderId`, "most of the time" is not good enough.

### 2. What is the difference between JSON mode and strict JSON-schema mode?

- **JSON mode** (`response_format: {"type": "json_object"}`) guarantees the reply is **valid JSON**, but not its shape. Fields can be missing, extra or of the wrong type. The API also requires the word "JSON" in the messages, or it answers 400.
- **Strict schema** (`{"type": "json_schema", "json_schema": {"name", "strict": true, "schema"}}`) makes the model's output follow the schema: required fields present, enum values from the list, no extra properties.

So JSON mode removes "not JSON" failures, and strict mode removes "wrong shape" failures as well.

### 3. What rules does strict mode impose on the schema, and how do they map to Kotlin?

- Every property must be listed in `required`, so there are no optional fields.
- A field that can be empty is a type union with null: `{"type": ["string", "null"]}`.
- Every object needs `"additionalProperties": false`.
- Only part of JSON Schema is supported.

In Kotlin that means **no default values**, because a default makes a field optional to kotlinx-serialization. Nullable fields are written without a default: `val orderId: String?` means "required, may be null", exactly the type union. Enums get `@SerialName` with the wire value, so the Kotlin name can be `PRODUCT_DEFECT` while the JSON says `product_defect`.

### 4. If strict mode guarantees the schema, why decode and validate on the device at all?

For several reasons:

- Not every reply comes from strict mode: Prompt only and JSON mode guarantee nothing about the shape.
- Even in strict mode, a reply can be **cut off** at the token limit (`finish_reason: "length"`), leaving half a JSON object, or the model can **refuse** (`message.refusal`) and send no content at all.
- The configured model may not support strict mode, or the schema may use an unsupported keyword.
- The data class and the schema could drift apart.

Decoding with kotlinx-serialization is the check that the bytes really fit the Kotlin type. Never trust a remote guarantee you can cheaply check yourself.

### 5. Why does the decoder use its own `Json` instead of the app's shared one?

The shared `Json` (`createJson()`) is set up for wire DTOs:

- `ignoreUnknownKeys = true`, so new fields OpenAI adds don't break parsing;
- `explicitNulls = false`, which also means a *missing* nullable field decodes as null.

For validating a model's reply, both settings hide exactly what must be shown. An extra `"language"` field would be silently dropped, and a missing `orderId` would look like "no order number". The library default `Json` fails on unknown keys, does not invent nulls for absent fields, is case-sensitive for enums and is not lenient. The general lesson: lenient parsing is right for an API you consume, and strict parsing is right for data you validate.

### 6. How do you keep a hand-written JSON Schema and a Kotlin data class from drifting apart?

With a test that compares them through the class's `SerialDescriptor`, the same metadata decoding uses. `TicketTriageSchemaTest` checks:

- the property names, and `required`, against the element names;
- that no element is optional;
- nullability against `"null"` in the schema type;
- enum lists against the enums' serial names;
- the list item type;
- `additionalProperties: false`.

Any change to one side alone fails the unit tests, and `verifyAll` runs them. The alternative is generating the schema from the descriptor at runtime. That removes drift, but you lose a schema you can read as it is sent, and strict mode's rules (null unions, `additionalProperties`) have to be encoded in the generator.

### 7. How do you report *why* a reply did not match, instead of just "parse failed"?

By checking in steps, so each failure has its own reason (`TriageDecoder`):

1. Parse to a `JsonElement`. If that fails, or the result is not an object, the reason is `NotJson`; a Markdown fence fails here.
2. Compare the object's keys with the descriptor's element names. This gives `MissingFields` or `UnknownFields`, with the names. It does not depend on exception text.
3. Decode. A `SerializationException` becomes `InvalidValue(field, detail)`, with the field taken from the message's JSON path.

One finding: only the **string** decoder includes `at path: $.priority` in its message; the tree decoder does not. So step 3 decodes the text. Exception messages are library text that can change, so a test pins the current behavior and `field` is nullable as a fallback.

### 8. How are refusals and cut-off replies handled, and why are they not errors?

Both are replies that arrived; they just cannot be decoded.

- A **refusal** comes as `message.refusal` with `content: null`. `MessageDto` gained an optional `refusal`, and the use case turns it into `TriageOutcome.Refused` with the model's message.
- A **cut-off** reply has `finish_reason: "length"`: the token limit (4096 here, and a reasoning model's hidden reasoning tokens count toward it) was reached mid-reply. The use case returns `CutOff` **without decoding**, because half a JSON object is not a mismatch, it is incomplete. The card offers Retry.

Neither is an `AiError`, because the provider call succeeded. `AiError` stays the set of "the request failed" kinds shared by every tab.

### 9. Why did adding `response_format` not change the Chat and Agent requests?

`responseFormat` is an optional property defaulting to null, and the shared `Json` has `explicitNulls = false`, so a null property is left out of the body entirely. Chat and Agent never set it, so their JSON is byte-for-byte what it was, and the existing body tests (`OpenAiApiTest`, the streaming and tool-calling DTO tests) pass unchanged. The opposite trap is on `ResponseFormatDto.type`: it has **no** default, because without `encodeDefaults` a default value is also left out, and OpenAI would get a `response_format` without a type.

### 10. How do you test structured output without calling OpenAI?

In layers, each with a fake below it:

- **The schema:** `TicketTriageSchemaTest` needs nothing but the descriptor.
- **The wire format:** `StructuredOutputDtoTest` encodes requests and parses recorded replies; `AIRepositoryImplStructuredTest` runs the real Retrofit and OkHttp stack against MockWebServer, asserting each mode's body and each reply shape (content, refusal, `length`, empty, 401).
- **Decoding:** `TriageDecoderTest` feeds strings: valid, fenced, missing, extra, wrong case, wrong type.
- **The use case:** a MockK `AIRepository` returns `StructuredReply`s, and the tests capture the prompt and format sent.
- **The ViewModel:** a fake use case with `delay()` and virtual time shows the running state and Retry rules.
- **The UI:** the stateless screen under Robolectric, one state per test.

What a fake cannot prove, such as whether the real model accepts the schema or how often Prompt only actually fails, is checked once on the emulator against the real API.
