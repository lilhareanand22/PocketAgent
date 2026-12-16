# ai-error-handling Specification

## Purpose

Defines how failures of a call to the AI provider are classified, shown to the user and recovered from, so every AI feature fails in a predictable, understandable way without exposing secrets.

## Requirements

### Requirement: Failures are classified
Every failed AI request SHALL be reported as exactly one of these error kinds: missing API key, invalid API key, rate limited, quota exceeded, timeout, no network, server error, invalid response.

#### Scenario: Invalid key
- **WHEN** the provider answers with HTTP 401
- **THEN** the error kind is "invalid API key"

#### Scenario: Rate limit
- **WHEN** the provider answers with HTTP 429 and an error code other than `insufficient_quota`
- **THEN** the error kind is "rate limited"

#### Scenario: Quota exhausted
- **WHEN** the provider answers with HTTP 429 and the error code `insufficient_quota`
- **THEN** the error kind is "quota exceeded"

#### Scenario: Server failure
- **WHEN** the provider answers with any HTTP 5xx status
- **THEN** the error kind is "server error"

#### Scenario: Slow provider
- **WHEN** the provider does not finish answering within the configured timeout
- **THEN** the error kind is "timeout"

#### Scenario: Offline device
- **WHEN** the request cannot reach the provider because of a connection failure
- **THEN** the error kind is "no network"

#### Scenario: Unreadable reply
- **WHEN** the provider answers with HTTP 200 but a body that cannot be parsed, or with no reply text
- **THEN** the error kind is "invalid response"

#### Scenario: Other client error
- **WHEN** the provider answers with another HTTP 4xx status (for example 400 for an unsupported parameter)
- **THEN** the error kind is "invalid response", and the provider's error message is kept for display

### Requirement: Errors are shown in plain language
The Chat screen SHALL show each error kind with a short, user-readable message that says what to do next. It SHALL NOT show stack traces, raw response bodies or request headers.

#### Scenario: Invalid key message
- **WHEN** an "invalid API key" error occurs
- **THEN** the screen says the key was rejected and to check `OPENAI_API_KEY` in `local.properties`

#### Scenario: Quota message
- **WHEN** a "quota exceeded" error occurs
- **THEN** the screen says the account has no remaining credit, which is different from the "rate limited" message to wait and retry

### Requirement: Retry a failed message
After a failure other than a missing or invalid key, the user SHALL be able to retry. Retrying SHALL resend the same conversation without adding the user's message a second time.

#### Scenario: Retry after a timeout
- **GIVEN** the last request failed with "timeout" and the user's message is shown in the conversation
- **WHEN** the user taps Retry
- **THEN** the same history is sent again, the user's message appears once, and on success the assistant reply is added

#### Scenario: Dismiss an error
- **GIVEN** an error is shown
- **WHEN** the user dismisses it
- **THEN** the error disappears and the conversation is unchanged

### Requirement: Secrets never leave through errors or logs
No error message, log line or UI text SHALL contain the API key or the `Authorization` header value. HTTP logging SHALL be active only in debug builds and SHALL redact the `Authorization` header.

#### Scenario: Logged request
- **GIVEN** a debug build with HTTP logging enabled and the key `sk-secret-123`
- **WHEN** a chat request is logged
- **THEN** the log output does not contain `sk-secret-123`

#### Scenario: Release build
- **WHEN** the app runs as a release build
- **THEN** no HTTP request or response is logged
