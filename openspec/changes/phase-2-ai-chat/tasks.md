# Tasks

## 1. Network core

- [x] 1.1 Add `core/network/NetworkModule` with the shared `Json`, the base `OkHttpClient` (connect 15 s, write 30 s, read 60 s, call 90 s), and plain factory functions for the OpenAI client and Retrofit (design D4); verify that `./gradlew :app:assembleDebug` succeeds and Hilt builds the graph
- [x] 1.2 Add `OpenAiAuthInterceptor` (Bearer header from `AppConfig`) on an `@OpenAi`-qualified client; verify with a MockWebServer test that requests carry `Authorization: Bearer <key>` and that a client built from the base client alone does not
- [x] 1.3 Add the debug-only `HttpLoggingInterceptor` that writes through `AppLogger` at `Level.BODY` and redacts `Authorization` (design D5); verify with a test that a capturing logger sees the request but never the key value

## 2. OpenAI Chat Completions client

- [x] 2.1 Add the `@Serializable` request, response and error DTOs and the `OpenAiApi` Retrofit interface for `POST chat/completions` (design D1); verify with a MockWebServer test that the request path, method and JSON body (model, ordered messages, `max_completion_tokens`, no `temperature`) are as specified and that a sample success body parses
- [x] 2.2 Add `OpenAiErrorMapper` (design D6); verify with unit tests for 401, 429 `insufficient_quota`, 429 other, 500, 503, 400 with message, `SocketTimeoutException`, `UnknownHostException`, `SerializationException`

## 3. Domain

- [x] 3.1 Add `ChatRole`, `ChatMessage`, `AiError`, `AiResult` and `ChatPrompts.SYSTEM` in `domain/model`, and `AIRepository` in `domain/repository` (design D2); verify that it compiles and the Konsist "domain is framework-independent" rule passes
- [x] 3.2 Add `SendChatMessageUseCase` and `IsAiConfiguredUseCase` (design D3); verify with unit tests that the system message is sent first followed by the history in order, and that a blank or missing last user message returns `InvalidResponse` without calling the repository

## 4. Data repository

- [x] 4.1 Add `AIRepositoryImpl` (domain-to-DTO mapping, missing-key short-circuit, error mapping, `CancellationException` rethrown) and bind it in `DataModule`; verify with MockWebServer integration tests for success, every error kind from specs/ai-error-handling (including malformed JSON and empty `choices`, and a timeout using a 1-second client), and with a MockK test that a blank key makes no API call

## 5. Chat ViewModel

- [x] 5.1 Add a `MainDispatcherRule` test utility, then rewrite `ChatUiState` and `ChatViewModel` (send, retry, clear with job cancellation, dismiss error, `canSend`, `isConfigured`) as in design D7; verify with ViewModel tests: successful exchange, input cleared on send, failure sets the error, retry does not duplicate the user message, clear during a pending request drops the late reply, blank input does not call the use case, and the missing-key state is reflected

## 6. Chat UI

- [x] 6.1 Rewrite `ChatScreen` with the top bar and Clear action, missing-key banner, message bubbles with auto-scroll, "Thinking..." row, error card with Retry/Dismiss (Retry hidden for key errors), and the input row with Send (design D8); add the error-message string resources and the `AiError` to `@StringRes` mapping; verify with Robolectric Compose tests of the stateless screen covering each of those states
- [x] 6.2 Make the NavHost consume the outer Scaffold insets so the input row sits just above the keyboard; verify that the Phase 1 navigation tests still pass (including the Chat input surviving tab switches) and update the Phase 1 placeholder tests for Chat

## 7. Rules and documentation

- [x] 7.1 Add the Konsist rules from design D10 (Retrofit and OkHttp only in `data` and `core.network`; ViewModels do not import `core.network`); verify that they pass and fail on a temporary violation
- [x] 7.2 Add a README "AI Chat" section: request flow diagram, message roles and resent history, `max_completion_tokens` and no `temperature` for reasoning models, `finish_reason` and `usage`, the error table with what each means, debug-only redacted logging, the `model_not_found` hint, and the known history and context-window limit; verify that each statement matches the code
- [x] 7.3 Run `./gradlew verifyAll` and fix any findings; verify that it ends with "verifyAll: all verification checks passed."

## 8. Manual check (needs the user's OK: uses real API credit)

- [x] 8.1 With the user's approval and their key in `local.properties`, run the app on an emulator: one question and a follow-up that depends on the first answer, Clear while a reply is pending, a deliberately wrong key (401 message, no Retry), airplane mode (no-network message, then Retry succeeds), and the input staying above the keyboard; verify by reporting what each step showed

## 9. Phase guide

- [x] 9.1 Create `docs/phase-2-ai-chat.md`, a guide for this phase only: (a) an explanation of the implementation, meaning the request flow diagram, each layer and its key classes with file paths, how history, cancellation, error mapping and redacted logging work, and how the tests cover them; (b) 10 interview questions with answers on what this phase uses (for example Chat Completions roles and stateless history, reasoning-model parameters, 429 rate limit vs quota, sealed results vs exceptions, coroutine cancellation, interceptors and key safety, testing with MockWebServer and test dispatchers), each answer tied to this project's code; verify that every file path and class named in the guide exists, the file is not git-ignored, and the README links to it

## Workflow follow-up

- Stop after Phase 2: explain the implementation, the Kotlin concepts (suspend functions and cancellation, sealed results, Retrofit with kotlinx-serialization, interceptors, MockWebServer, test dispatchers), and the AI concepts (roles, stateless history, tokens and `finish_reason`, reasoning-model parameters, AI-specific errors), then wait for approval before Phase 3.
- Archive the change once it has been reviewed and approved.
