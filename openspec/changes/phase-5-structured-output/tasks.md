# Tasks

## 1. Domain model and schema

- [x] 1.1 Add `StructuredModels.kt` in `domain/model`: `TicketTriage` with its three `@SerialName` enums and no default values, `OutputMode`, `ResponseFormat`, `StructuredReply`, `TriageOutcome` and `MismatchReason` (design D2). Verify that it compiles and the Konsist "domain is framework-independent" rule passes.
- [x] 1.2 Add `TicketTriageSchema.kt` with `TICKET_TRIAGE_SCHEMA_NAME` and the hand-written `TICKET_TRIAGE_SCHEMA` (design D3). Verify with `TicketTriageSchemaTest` against `TicketTriage.serializer().descriptor`:
  - property names and `required` equal the descriptor's element names;
  - no element is optional;
  - nullability matches `"null"` in the schema type;
  - each enum list equals the enum's serial names;
  - `actionItems` is an array of strings;
  - `additionalProperties` is false.

  Then temporarily add a field with a default value to `TicketTriage`, confirm the test fails, and revert.
- [x] 1.3 Add `StructuredPrompts.kt` with `FIELD_GUIDE` and the system prompt for each mode (design D4). Verify with a test that the JSON-mode prompt contains "JSON", that the Prompt-only and JSON-mode prompts name every field and every allowed enum value, and that the Strict prompt does not repeat the field guide.

## 2. OpenAI wire format and repository

- [x] 2.1 Add `ResponseFormatDto`, `JsonSchemaFormatDto`, the optional `response_format` on `ChatCompletionRequest` and the optional `refusal` on `MessageDto` (design D1). Verify that:
  - every existing body test (`OpenAiApiTest`, the streaming body tests, `ToolCallingDtoTest`) passes unchanged;
  - a new `StructuredOutputDtoTest` shows a `json_object` body contains `"response_format":{"type":"json_object"}`;
  - a `json_schema` body contains `type`, `json_schema.name`, `"strict":true` and the schema;
  - a sample reply with `refusal` and null `content` parses.
- [x] 2.2 Add `AIRepository.completeStructured` and implement it in `AIRepositoryImpl` (design D5). Verify with MockWebServer tests in `AIRepositoryImplStructuredTest`:
  - for each of the three formats (null, JSON object, JSON schema), the outgoing body has the expected `response_format` or none, and no `reasoning_effort`;
  - a content reply returns its text and finish reason `stop`;
  - a refusal reply returns the refusal;
  - a `finish_reason: "length"` reply returns the partial text;
  - a reply with no choices, and one with neither content nor refusal, are `InvalidResponse`;
  - one error kind from `ai-error-handling` (401);
  - a MockK test that a blank key makes no request.

## 3. Decoding and use case

- [x] 3.1 Add `TriageDecoder` with its own default `Json {}` (design D6). Verify with JVM tests:
  - a valid reply gives `Parsed` with the expected values and pretty-printed JSON;
  - null `customerName` and `orderId` decode as null;
  - plain text, a fenced JSON reply and a JSON array each give `NotJson`;
  - a missing `orderId` gives `MissingFields(["orderId"])`;
  - an extra `language` gives `UnknownFields(["language"])`;
  - `"priority":"High"` gives `InvalidValue` with field `priority`;
  - a number for `summary` gives `InvalidValue`.
- [x] 3.2 Add `TriageTicketUseCase` (design D6). Verify with JVM tests using a fake repository:
  - each mode sends the right system prompt, the trimmed ticket as the user message, and the right `ResponseFormat` (Strict with the schema, its name and `strict = true`);
  - a refusal gives `Refused`, `finishReason` `LENGTH` gives `CutOff` without decoding, and content goes through the decoder;
  - a provider failure is returned unchanged;
  - a blank ticket returns `InvalidResponse` with no request;
  - every outcome carries the mode it was requested with.

## 4. Structured ViewModel

- [x] 4.1 Replace the placeholder `StructuredOutputUiState` and `StructuredOutputViewModel` with the state and actions of design D7, and update `PlaceholderViewModelsTest` so it no longer expects Structured to be a placeholder. Verify with ViewModel tests using a fake use case:
  - Strict schema is the default mode;
  - picking a sample replaces the ticket and sends nothing;
  - Triage keeps the ticket, shows running, and is not possible while running or for a blank ticket;
  - a new outcome replaces the old one;
  - changing mode keeps the shown outcome and its mode;
  - Retry after a timeout resends the failed request's ticket and mode even after the mode was changed;
  - Retry is offered after a `CutOff`;
  - Retry is not offered for a missing or invalid key;
  - dismissing the error clears it;
  - a missing key shows the banner state and sends nothing.

## 5. Structured UI

- [x] 5.1 Build the stateless `StructuredOutputScreen` (banner, mode buttons, sample chips, ticket field, Triage with progress, error card) and the outcome cards in `TriageOutcomeCards.kt` (result card with chips, "Not given", action items, mode label and collapsible Raw JSON; mismatch, cut-off and refusal cards). Add the string resources and the four-sample string array (design D7). Verify with Robolectric Compose tests:
  - the default mode is selected;
  - a sample tap fills the field;
  - Triage is disabled for a blank ticket and while running;
  - a parsed result shows its labels and "Not given";
  - Raw JSON is collapsed, then expands to the pretty JSON and collapses again;
  - each mismatch reason, the cut-off card with Retry, and the refusal card show their text;
  - the error card shows Retry only when retryable;
  - the missing-key banner is shown.
- [x] 5.2 Verify that the navigation tests still pass, and add one showing that the Structured screen's ticket text and selected mode survive switching to Chat and back. A real outcome needs the network and the app has no Hilt test setup to fake it, so task 7.1 checks on the emulator that an outcome survives a tab switch.

## 6. Documentation and verification

- [ ] 6.1 Add a README "Structured Output" section and update the tests table. The section covers:
  - the three modes and the `response_format` each sends;
  - strict mode's schema rules (all required, `["string","null"]`, `additionalProperties: false`);
  - why the app decodes with its own strict `Json` and not the shared one;
  - the schema-versus-data-class test;
  - refusals and `finish_reason: "length"`.

  Update `docs/roadmap.md` (Phase 5 in progress). Verify that each statement matches the code.
- [ ] 6.2 Write `docs/phase-5-structured-output.md`: an implementation walkthrough plus 10 interview questions with answers. Verify that every file and class it names exists.
- [ ] 6.3 Run `./gradlew verifyAll`. Verify that it ends with "verifyAll: all verification checks passed."

## 7. Manual check (needs the user's OK: uses real API credit)

- [ ] 7.1 With the user's approval, run the app on `emulator-5554` against the real API and check:
  1. Strict schema on each sample gives a result card, and the "neither name nor order" sample shows "Not given" twice;
  2. JSON mode on the same samples gives valid JSON; note any mismatch and its reason;
  3. Prompt only on the mixed-topic sample; note whether it gives a mismatch (code fence, wrong enum, extra field) or a clean result;
  4. Raw JSON expands and shows pretty-printed JSON;
  5. after switching to Chat and back, the ticket, mode and outcome are still shown;
  6. debug logcat shows `response_format` in the OpenAI request for JSON and Strict modes, none for Prompt only, and no API key;
  7. latency and any cut-off replies, to settle the `reasoning_effort` open question in design.md.

  Verify by reporting what each step showed.

## Workflow follow-up

- After review, archive `phase-5-structured-output` and sync its spec to `openspec/specs/`.
- Update `docs/roadmap.md` to mark Phase 5 done once archived.
