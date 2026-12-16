# Proposal

## Why

Phase 1 gave PocketAgent its shell, configuration and an empty Chat tab. Phase 2 makes Chat the first real AI feature. A user asks a question, the app sends it to OpenAI's Chat Completions API, and the reply is shown in a conversation. This is the basic LLM integration that every later phase (streaming, tool calling, structured output, guardrails, evaluation) builds on, and it teaches the core ideas: message roles, a stateless API that is resent the whole history, tokens, and AI-specific error handling.

## What Changes

- Add a shared networking setup in `core/network`: a configured JSON parser, an OkHttp client with timeouts suited to slow LLM replies, an interceptor that adds the OpenAI key as a Bearer token from `AppConfig`, and debug-only HTTP logging that redacts the `Authorization` header and writes through `AppLogger`.
- Add a Retrofit client for `POST /v1/chat/completions` with request and response models for only the fields the app uses.
- Add domain types for chat (messages and roles), a closed set of AI error types, the `AIRepository` contract and a send-message use case.
- Add `AIRepositoryImpl`, which sends the system prompt plus the full session history on every call and converts HTTP, network and parsing failures into the domain error types.
- Replace the Chat placeholder with a working chat screen: a message list, an input bar with Send, a loading indicator, an error card with Retry, a banner when no API key is configured, and a Clear conversation action. History lasts for the current app session only.
- Extend the Konsist rules: Retrofit and OkHttp only in `data` and `core/network`.
- Document the chat flow and error handling in the README, and add a phase guide `docs/phase-2-ai-chat.md` with an implementation walkthrough and 10 interview questions with answers.
- **Out of scope:** streaming (Phase 3); tool calling (Phase 4); prompt-length limits, keeping the assistant on topic and prompt-injection defense (Phase 6); saving history across app restarts.

## Capabilities

### New Capabilities
- `ai-chat`: the user-facing conversation, meaning sending a prompt, showing the reply, keeping session history, the loading state, empty-input handling, clearing the conversation, and the missing-key state.
- `ai-error-handling`: how failures of an AI provider call (missing key, invalid key, rate limit, exhausted quota, timeout, no network, server error, unreadable reply) are classified, shown to the user and retried, without exposing secrets.

### Modified Capabilities
- None. (`app-configuration` from phase-1-foundation already requires that the key never appears in logs; this change implements that requirement for HTTP traffic without changing it.)

## Impact

- **Code:** new `core/network`, `data/remote/openai`, `data/repository`, `domain/model`, `domain/repository`, `domain/usecase`; a rewritten `presentation/chat`.
- **DI:** a new `NetworkModule`; `DataModule` binds `AIRepository`.
- **Tests:** MockWebServer adapter tests, repository, use case and ViewModel unit tests, a Compose test of the chat screen, and new Konsist rules.
- **Runtime:** the app makes real HTTPS calls to `api.openai.com` when a key is configured. Each message costs a small amount of API credit on the developer's account.
- **Docs:** `README.md`, and a new phase guide `docs/phase-2-ai-chat.md` (implementation walkthrough + 10 interview questions with answers).
