# Proposal

## Why

In Phase 2 the whole reply arrives at once, so a reasoning model leaves the user watching "Thinking…" for many seconds. Streaming shows the reply token by token as the model writes it. That is how most chat products feel, and it teaches the next core idea of LLM integration: server-sent events (SSE) turned into a Kotlin `Flow`, with cancellation and errors that can happen halfway through a reply.

## What Changes

- Add an `okhttp-sse` based streaming client for `POST /v1/chat/completions` with `stream: true`. Its events become a cold `Flow` of typed stream events: text deltas, then a final event with `finish_reason` and token `usage`.
- Add streaming chunk DTOs (`delta`, `finish_reason`, `usage`) and reuse the Phase 2 error mapping for failures, both before the first event (HTTP status) and during the stream (dropped connection, idle timeout, unreadable chunk).
- Add a domain stream contract and use case next to the Phase 2 one-shot path. No exception leaves the repository except coroutine cancellation.
- Chat gets a **Stream replies** toggle in the top bar, on by default. Off uses the Phase 2 one-shot reply, so both modes can be compared. The choice lasts for the app session.
- While streaming, the reply bubble grows as text arrives. A **Stop** button replaces Send and ends generation while keeping the text so far, marked as stopped. If the stream fails midway, the partial text stays visible with the error card, and Retry replaces it with a fresh reply.
- Update the README and add a phase guide `docs/phase-3-streaming.md` with an implementation walkthrough and 10 interview questions with answers.
- **Out of scope:** tool calling (Phase 4), structured output (Phase 5), saving the toggle or history across app restarts, Markdown rendering of replies, showing token usage in the UI.

## Capabilities

### New Capabilities
- `ai-chat-streaming`: streaming replies in the Chat tab, meaning the streaming/one-shot toggle, incremental reply text, Stop with the partial reply kept, interruption and retry during a stream, and cancellation by Clear.

### Modified Capabilities
- None. The Phase 2 capabilities `ai-chat` and `ai-error-handling` (defined in the not-yet-archived change `phase-2-ai-chat`) keep their requirements: one-shot mode still behaves exactly as they describe, and streaming failures use the same error kinds and messages.

## Impact

- **Code:** new streaming classes in `data/remote/openai` and `data/repository`; a new domain stream model and use case; `ChatUiState`, `ChatViewModel` and `ChatScreen` gain streaming state, the toggle and Stop.
- **Dependencies:** `com.squareup.okhttp3:okhttp-sse`, version from the existing OkHttp BOM (5.5.1).
- **Networking:** the streaming request uses the OpenAI client without the 90 s whole-call timeout, because a stream can legitimately run longer. The 60 s read timeout then acts as the limit on silence between events.
- **Tests:** MockWebServer SSE tests (incremental events, `[DONE]`, HTTP errors, a dropped stream, a malformed chunk, cancellation), use case and ViewModel tests, and Compose tests for the toggle, the growing bubble and Stop.
- **Runtime:** streaming costs the same tokens as a one-shot reply; asking for `usage` in the stream adds no cost.
- **Docs:** `README.md`, and a new `docs/phase-3-streaming.md`.
