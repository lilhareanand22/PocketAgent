# structured-output Specification

## Purpose

Defines the Structured tab's support-ticket triage: how a customer ticket is sent to the model in one of three output modes, how the reply is decoded into a typed triage result, and how mismatches, refusals, cut-off replies and provider failures are shown.

## Requirements

### Requirement: Triage a ticket
When the user taps Triage with non-blank ticket text, the app SHALL send one request to the configured OpenAI model in the selected output mode and show the outcome. The ticket text SHALL stay in the input after sending, so the same ticket can be triaged again in another mode. Each new outcome SHALL replace the previous one.

#### Scenario: Ticket sent
- **GIVEN** an API key is configured
- **WHEN** the user enters "My order #4512 arrived broken, I want a refund" and taps Triage
- **THEN** one request is sent, a progress indicator is shown until the reply arrives, and the ticket text is still in the input

#### Scenario: Blank ticket
- **WHEN** the input is empty or only whitespace
- **THEN** Triage is disabled and no request is sent

#### Scenario: Triage while a request runs
- **WHEN** a triage request is in progress
- **THEN** Triage is disabled until it finishes

#### Scenario: New outcome replaces the old one
- **GIVEN** an outcome is shown
- **WHEN** the user taps Triage again
- **THEN** the previous outcome is replaced by the new one

### Requirement: Triage result fields
A triage result SHALL have exactly these fields: `category` (one of `billing`, `shipping`, `product_defect`, `account`, `other`), `priority` (one of `low`, `medium`, `high`, `urgent`), `sentiment` (one of `positive`, `neutral`, `negative`), `summary` (text), `customerName` (text or null), `orderId` (text or null) and `actionItems` (a list of text, possibly empty). Every field SHALL be present in the reply, including those whose value is null.

#### Scenario: Ticket without a name or order
- **WHEN** a ticket that mentions no name and no order number is triaged successfully
- **THEN** the result has `customerName` and `orderId` set to null, and both fields are present in the raw JSON

### Requirement: Output mode selection
The screen SHALL offer three output modes: Prompt only, JSON mode and Strict schema. Strict schema SHALL be selected when the screen first opens. The selected mode SHALL apply to the next Triage tap and SHALL NOT change an outcome already shown.

#### Scenario: Default mode
- **WHEN** the Structured tab is opened for the first time in a session
- **THEN** Strict schema is selected

#### Scenario: Changing mode after a result
- **GIVEN** an outcome from Strict schema is shown
- **WHEN** the user selects Prompt only
- **THEN** the shown outcome stays, still labelled with Strict schema, until the next Triage

### Requirement: Prompt-only request
In Prompt only mode, the request SHALL describe the result fields and their allowed values in the system message and SHALL NOT ask the API for any response format.

#### Scenario: Prompt-only body
- **WHEN** a ticket is triaged in Prompt only mode
- **THEN** the request has a system message describing the fields, the user message with the ticket, and no `response_format`

### Requirement: JSON-mode request
In JSON mode, the request SHALL ask the API for a JSON object response and SHALL describe the result fields in the system message, which SHALL contain the word "JSON" as the API requires for this mode.

#### Scenario: JSON-mode body
- **WHEN** a ticket is triaged in JSON mode
- **THEN** the request has `response_format` `{"type":"json_object"}` and a system message that contains "JSON" and describes the fields

### Requirement: Strict-schema request
In Strict schema mode, the request SHALL send the triage result's JSON Schema as a strict JSON-schema response format. The schema SHALL list every field as required, mark `customerName` and `orderId` as text-or-null, restrict the enum fields to their allowed values and reject additional properties.

#### Scenario: Strict-schema body
- **WHEN** a ticket is triaged in Strict schema mode
- **THEN** the request has `response_format` of type `json_schema` with a name, `strict` true, and a schema whose `required` lists all seven fields and whose `additionalProperties` is false

### Requirement: Reply decoded into a typed result
Whatever the mode, the reply text SHALL be decoded on the device into the triage result. A reply that decodes SHALL be shown as a result card with the category, priority and sentiment, the summary, the customer name and order id (or "Not given" when null) and the action items, labelled with the mode that produced it.

#### Scenario: Successful triage
- **WHEN** the reply is `{"category":"product_defect","priority":"high","sentiment":"negative","summary":"Order arrived broken; customer wants a refund.","customerName":null,"orderId":"4512","actionItems":["Issue a refund"]}`
- **THEN** the card shows Product defect, High, Negative, the summary, Not given for the name, 4512 for the order and one action item

### Requirement: Replies that do not match the schema
A reply that cannot be decoded into the triage result SHALL be shown as a schema mismatch, not as an error. This SHALL include text that is not JSON (also JSON inside a Markdown code fence), an enum value outside the allowed set, a missing field, an extra field and a field of the wrong type. The mismatch SHALL show the mode, a short reason and the model's reply text unchanged.

#### Scenario: JSON wrapped in a code fence
- **WHEN** a Prompt only reply is the JSON object inside a ```` ```json ```` fence
- **THEN** a schema mismatch is shown with a "not valid JSON" reason and the fenced reply text

#### Scenario: Enum value with the wrong case
- **WHEN** the reply has `"priority":"High"`
- **THEN** a schema mismatch is shown whose reason names the `priority` field

#### Scenario: Missing field
- **WHEN** the reply has no `orderId` field
- **THEN** a schema mismatch is shown whose reason names the `orderId` field

#### Scenario: Extra field
- **WHEN** the reply has every field plus `"language":"en"`
- **THEN** a schema mismatch is shown whose reason names the `language` field

### Requirement: Cut-off reply
A reply that stopped because it reached the token limit SHALL be shown as cut off, with the partial reply text, and SHALL NOT be decoded. The user SHALL be able to retry it.

#### Scenario: Token limit reached
- **WHEN** the reply's finish reason is `length`
- **THEN** a "reply was cut off" outcome is shown with the partial text and a Retry action

### Requirement: Model refusal
When the model refuses to produce the result, the refusal message SHALL be shown as a refusal outcome, and nothing SHALL be decoded.

#### Scenario: Refusal returned
- **WHEN** the reply has a refusal message "I can't help with that." and no content
- **THEN** a refusal outcome is shown with "I can't help with that."

### Requirement: Raw JSON view
A result card and a schema mismatch SHALL offer an expandable view of the model's reply text, collapsed by default. For a result, the text SHALL be pretty-printed.

#### Scenario: Expanding the raw view
- **GIVEN** a result card is shown
- **WHEN** the user expands "Raw JSON"
- **THEN** the reply is shown as pretty-printed JSON, and collapsing hides it again

### Requirement: Sample tickets
The screen SHALL offer at least four sample tickets. Tapping one SHALL replace the input with its text without sending a request. At least one sample SHALL mention a customer name and an order number, and at least one SHALL mention neither.

#### Scenario: Picking a sample
- **WHEN** the user taps a sample ticket
- **THEN** the input contains that sample's text and no request is sent

### Requirement: Provider failures and retry
A failed request SHALL be shown with the error kinds and messages of `ai-error-handling`. Except for a missing or invalid key, the user SHALL be able to retry, which SHALL resend the same ticket in the same mode as the failed request. The user SHALL be able to dismiss the error.

#### Scenario: Retry after a timeout
- **GIVEN** a Strict schema triage failed with a timeout
- **WHEN** the user selects Prompt only and taps Retry
- **THEN** the same ticket is sent again in Strict schema mode

#### Scenario: Invalid key
- **WHEN** a triage fails because the API key is invalid
- **THEN** the invalid-key message is shown and no Retry is offered

### Requirement: Reply text shown without secrets
Raw reply views SHALL show only the model's message text. They SHALL NOT show HTTP response bodies, headers or the API key.

#### Scenario: Mismatch view content
- **WHEN** a schema mismatch is shown
- **THEN** its raw view contains only the message text from the reply, not the response envelope, headers or key

### Requirement: Missing API key on the Structured tab
When no API key is configured, the Structured tab SHALL show the missing-key banner and Triage SHALL send no request.

#### Scenario: No key
- **GIVEN** no API key is configured
- **WHEN** the user opens the Structured tab and taps Triage with a ticket
- **THEN** the missing-key banner is shown and no request is made

### Requirement: Session-only state
The ticket text, selected mode and shown outcome SHALL survive switching to another tab and back during the session. They SHALL NOT be saved after the app process ends.

#### Scenario: Switching tabs
- **GIVEN** a result is shown in JSON mode
- **WHEN** the user switches to Chat and back
- **THEN** the ticket text, JSON mode and the result are still shown
