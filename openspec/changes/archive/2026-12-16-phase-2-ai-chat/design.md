# Design

## Context

Phase 1 (phase-1-foundation) set up Hilt, `AppConfig` (key, model `gpt-5-mini` by default, base URLs), plain-MVVM screens, Retrofit 3, OkHttp 5, kotlinx-serialization 1.13, MockK and MockWebServer, and Konsist layer rules. The Chat tab is a placeholder whose `ChatUiState` holds only `input`. The user chose the **Chat Completions API** over the Responses API. See proposal.md for motivation and specs/ for the required behavior.

## Goals / Non-Goals

**Goals:**
- One request path that Phase 3 (streaming) and Phase 4 (tools) can extend without changing the layers above the repository.
- Every failure ends up as a typed domain error. No exception reaches the ViewModel except coroutine cancellation.
- Every networking piece can be tested against MockWebServer with the same factory code the app uses.

**Non-Goals:**
- The official OpenAI SDK: the brief requires Retrofit, OkHttp and kotlinx-serialization, and hand-written DTOs teach the wire format.
- Automatic retries or backoff: retrying is a user action, so it stays visible for learning.
- Token counting or trimming history to fit the context window: a session chat stays well under the limit. This is documented as a known limit.

## Decisions

### D1. Chat Completions request and response models
`data/remote/openai/` contains `OpenAiApi` (`@POST("chat/completions") suspend fun createChatCompletion(@Body ChatCompletionRequest): ChatCompletionResponse`) and `@Serializable` DTOs with snake_case names mapped through `@SerialName`:
- Request: `model`, `messages: List<MessageDto(role, content)>`, `max_completion_tokens`.
- Response: `id`, `choices: List<ChoiceDto(index, message, finish_reason)>`, `usage(prompt_tokens, completion_tokens, total_tokens)`.
- Error body: `{"error": {"message", "type", "code"}}`.

No `temperature` is sent: `gpt-5-mini` is a reasoning model, which rejects any value except the default, and it uses `max_completion_tokens` rather than the older `max_tokens`. The README explains this as a learning point. The DTOs model only these fields. `Json { ignoreUnknownKeys = true }` keeps parsing stable when OpenAI adds fields.
- *Alternative:* the Responses API. Rejected by the user; Chat Completions keeps the history visible and is the format other providers use too.

### D2. Domain types and a typed result
`domain/model/`: `ChatRole { SYSTEM, USER, ASSISTANT }`, `ChatMessage(role, content)`, `sealed interface AiError` (`MissingApiKey`, `InvalidApiKey`, `RateLimited`, `QuotaExceeded`, `Timeout`, `NoNetwork`, `Server(code)`, `InvalidResponse(detail: String?)`), and `sealed interface AiResult<out T> { Success(value); Failure(error) }`.
`domain/repository/AIRepository`: `suspend fun complete(messages: List<ChatMessage>): AiResult<ChatMessage>` and `fun isConfigured(): Boolean`.
- *Why a sealed result rather than exceptions or `kotlin.Result`:* `when (result)` must handle every case, and the compiler checks that, which makes error handling explicit for learning. `kotlin.Result` only carries an untyped `Throwable`.
- **Rule:** `CancellationException` is never caught or converted. It is rethrown so that Clear really cancels the request (spec ai-chat, "Clear conversation").

### D3. Use cases own the prompt
`SendChatMessageUseCase(history)` puts the fixed system message (`domain/model/ChatPrompts.SYSTEM`) in front of the session history and calls `AIRepository.complete`. It returns `Failure(InvalidResponse)` without calling the repository if the last message is not a non-blank user message. `IsAiConfiguredUseCase` wraps `isConfigured()` for the missing-key banner.
- *Why in domain:* the system prompt is product behavior, not transport. Phase 6 adds the scope rules here, and Phase 7 can check them without Android.

### D4. Networking in `core/network`
`NetworkModule` (Hilt) provides:
- a `Json` instance (`ignoreUnknownKeys = true`, `explicitNulls = false`);
- a base `OkHttpClient` with connect 15 s, write 30 s, read 60 s and call 90 s timeouts. LLM replies, especially from reasoning models, are much slower than typical REST calls;
- an OpenAI `OkHttpClient` (`@OpenAi` qualifier) built from the base with `newBuilder()`, plus `OpenAiAuthInterceptor`, which adds `Authorization: Bearer <AppConfig.openAiApiKey>`. The DummyJSON client in Phase 4 reuses the base client and never receives the key;
- an OpenAI `Retrofit` and the `OpenAiApi` service.

Building is done in plain functions (`createOpenAiRetrofit(baseUrl, client, json)`), so tests pass a MockWebServer URL and use the same code.

### D5. Debug-only, redacted HTTP logging
`HttpLoggingInterceptor { message -> appLogger.debug("OpenAI-HTTP", message) }` with `redactHeader("Authorization")` is added only when `BuildConfig.DEBUG` is true, at `Level.BODY` so a learner can see the real JSON. Release builds get no logging interceptor at all. The redaction is covered by a test that captures the logger output (spec ai-error-handling, "Secrets never leave").

### D6. Error mapping in one pure function
`data/remote/openai/OpenAiErrorMapper.map(throwable): AiError` maps:
- `HttpException` 401 to `InvalidApiKey`;
- 429 to `QuotaExceeded` when the error body's `code` is `insufficient_quota`, otherwise `RateLimited`;
- 5xx to `Server(code)`;
- other 4xx to `InvalidResponse(error.message)`;
- `SocketTimeoutException`, or an `InterruptedIOException` caused by the call timeout, to `Timeout`;
- any other `IOException` (including `UnknownHostException`) to `NoNetwork`;
- `SerializationException`, or a reply with no `choices[0].message.content`, to `InvalidResponse`.

`AIRepositoryImpl` returns `Failure(MissingApiKey)` before any I/O when the key is blank. It uses `try/catch` for `Exception` while rethrowing `CancellationException`. Retrofit's suspend functions already run the call off the main thread, so no `withContext(Dispatchers.IO)` is needed (the README explains why).

### D7. ViewModel owns session history
`ChatUiState(messages: List<ChatMessage>, input, isSending, error: AiError?, isConfigured)` with derived `canSend = input.isNotBlank() && !isSending`. `ChatViewModel` keeps the request `Job`:
- `sendMessage()`: append the user message, clear the input, set `isSending`, launch the use case; on success append the reply, on failure set `error`.
- `retry()`: resend the current `messages` (the last one is the unanswered user message) without appending.
- `clearConversation()`: cancel the job, then reset `messages`, `error` and `isSending`.
- `dismissError()`.

The system message is never stored in `messages`; the use case adds it. The ViewModel is scoped to the Chat back-stack entry, so history survives tab switches and rotation but not process death (spec ai-chat, "Session-only history"). `SavedStateHandle` is deliberately not used.
- *Alternative:* a singleton `ConversationRepository`. That adds a layer with no behavior the spec needs yet.

### D8. Chat UI
`ChatScreen` (stateful and stateless overloads, as in Phase 1):
- a `TopAppBar` with a Clear action (an icon, disabled when the list is empty);
- a missing-key banner card;
- a `LazyColumn` of message bubbles (user on the right in `primaryContainer`, assistant on the left in `surfaceVariant`) that auto-scrolls to the newest item;
- a "Thinking..." row with a small progress indicator while `isSending`;
- an error card with a message per `AiError` kind, Retry (hidden for `MissingApiKey` and `InvalidApiKey`) and Dismiss;
- an input row with an `OutlinedTextField` and a Send `IconButton` enabled by `canSend`.

Messages per error kind come from string resources through a `@StringRes` mapping function in `presentation/chat`. The NavHost consumes the outer Scaffold's insets (`consumeWindowInsets`) so `imePadding()` on the input row does not double-count the bottom bar.

### D9. Tests
- **MockWebServer** (`mockwebserver3` with JUnit 4): request path, method, `Authorization` header, JSON body (model, ordered messages, no `temperature`); success parsing; 401, 429 (both codes), 500, 400 with message; malformed JSON; empty `choices`; timeout through a short client timeout and a delayed response.
- **Unit:** the error mapper (pure), the repository missing-key short-circuit (MockK API, verify no call), the use case (system message first, blank input rejected), and the ViewModel (MockK use cases plus a `MainDispatcherRule` that sets `Dispatchers.Main` to a `StandardTestDispatcher`: send, failure, retry without duplication, clear cancelling an in-flight request, the blank-input guard).
- **Logging:** a debug interceptor with a capturing `AppLogger` proves the key is redacted.
- **Compose (Robolectric):** the stateless `ChatScreen` with bubbles, loading row, error card and Retry, the missing-key banner, and Send disabled for blank input.

### D10. Konsist additions
- `retrofit2.*` and `okhttp3.*` imports only in `data..` and `core.network..` (this also covers `domain` and `presentation`).
- `ChatViewModel` and future ViewModels do not import `core.network`.

## Risks / Trade-offs

- [The default `gpt-5-mini` may be unavailable on a given account, which returns 404 `model_not_found`] → This maps to `InvalidResponse` with the provider message ("The model ... does not exist"), so the fix (set `OPENAI_MODEL`) is visible. The README mentions it.
- [Reasoning models can take tens of seconds, so users see a long spinner] → 60 s read and 90 s call timeouts, a "Thinking..." indicator, and Phase 3 streaming improves this. Clear can cancel at any time.
- [`Level.BODY` logging shows prompts and replies in debug logcat] → Acceptable for a local learning build. The key is redacted and release builds never log. The README notes it.
- [Unlimited history eventually exceeds the context window or gets expensive] → Out of scope; documented as a known limit with the Clear action as the workaround.
- [Nested Scaffolds and edge-to-edge insets can misplace the input above the keyboard] → Handled with `consumeWindowInsets` and covered by a manual emulator check (task 8).
- [Tests that rely on real timing (timeouts) can be flaky] → Use 1-second client timeouts against MockWebServer delays, not real OpenAI.

## Migration Plan

The Chat placeholder (`PlaceholderContent` use in `ChatScreen`, and the `titleRes`/`descriptionRes`/`phase` fields in `ChatUiState`) is replaced. Phase 1's navigation test that types into the Chat input keeps working, because the input field and its test tag are kept. Tests that check the Phase 1 placeholder state for Chat are updated. Nothing is persisted, so nothing needs migrating.
