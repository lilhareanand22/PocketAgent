# Proposal

## Why

Phases 2 to 4 return free text, which a person can read but code cannot rely on. Real apps need the model's answer as data: fields, enums and lists that can be shown, stored or acted on. Structured output is how an LLM reply becomes a Kotlin object, and the Structured tab is still a placeholder, so Phase 5 builds it.

## What Changes

- The Structured tab becomes a working **support-ticket triage** screen. The user types or picks a customer ticket, taps Triage, and the model's reply is decoded into a `TicketTriage` Kotlin data class:
  - `category`: `billing`, `shipping`, `product_defect`, `account` or `other`;
  - `priority`: `low`, `medium`, `high` or `urgent`;
  - `sentiment`: `positive`, `neutral` or `negative`;
  - `summary`: one sentence;
  - `customerName` and `orderId`: text, or null when the ticket does not say;
  - `actionItems`: a list of short next steps.
- A **mode toggle** with three ways of asking for JSON, so the difference is visible on the device:
  - **Prompt only:** the system prompt describes the fields; no `response_format`;
  - **JSON mode:** `response_format: {"type":"json_object"}`, which guarantees valid JSON of any shape;
  - **Strict schema** (the default): `response_format: {"type":"json_schema", "json_schema": {"name", "strict": true, "schema"}}`, which makes the reply follow the schema.
- Every reply is decoded on the device with kotlinx-serialization, whatever the mode. A reply that is not JSON, has a wrong enum value, misses a field or has an extra one is shown as a **schema mismatch** with the raw text and the reason. In this demo that is an expected outcome, not an error.
- A model **refusal** (`message.refusal`) and a reply **cut off** by the token limit (`finish_reason: "length"`) are shown as their own outcomes.
- The result is shown as a typed card (category, priority and sentiment chips, summary, name, order id, action items), with an expandable **raw JSON** panel and the mode it came from.
- Sample-ticket chips fill the input. One sample is written so that prompt-only mode tends to fail.
- The JSON Schema is written by hand, next to the data class. A unit test fails if the schema and the data class's serial descriptor disagree on field names, required fields, nullability or enum values.
- OpenAI failures (timeout, 401, rate limit, ...) use the existing typed errors, messages and Retry. The missing-key banner is reused.
- Docs: README "Structured Output" section and the guide `docs/phase-5-structured-output.md` (walkthrough plus 10 interview questions).

## Capabilities

### New Capabilities
- `structured-output`: the Structured tab's ticket triage. It covers the triage result's fields and allowed values, the three output modes and the request each sends, decoding the reply into the typed result, schema mismatches, refusals, cut-off replies, the result card and raw JSON view, sample tickets, provider errors with Retry, and the missing-key state.

### Modified Capabilities
- None. Chat, streaming and the Agent are unchanged. The `ai-error-handling` error kinds and messages are reused as they are; their use on the Structured tab is specified in `structured-output`. The `app-navigation` placeholder requirement still holds for the tabs that remain placeholders.

## Impact

- **Code:**
  - `data/remote/openai`: `ResponseFormatDto` / `JsonSchemaFormatDto`, an optional `response_format` on `ChatCompletionRequest`, and an optional `refusal` on `MessageDto`; existing request bodies are unchanged;
  - `AIRepository` gets a structured-reply call;
  - `domain/model` gets `TicketTriage`, its enums and schema, the output mode and outcome types, and the triage prompts; `domain/usecase` gets `TriageTicketUseCase`;
  - `presentation/structuredoutput` replaces the placeholder.
- **Dependencies:** none new. kotlinx-serialization is already present.
- **API cost:** one OpenAI request per Triage tap.
- **Tests:**
  - DTO and MockWebServer tests for the three request bodies, refusals and `finish_reason: "length"`;
  - the schema-versus-data-class test;
  - plain JVM tests for decoding and the use case;
  - ViewModel tests;
  - Robolectric Compose tests for the Structured screen.
