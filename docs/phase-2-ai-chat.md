# Phase 2: AI Chat

This guide covers Phase 2 only: the Chat tab sends your prompt to OpenAI's **Chat Completions API** and shows the reply. Part A explains the implementation; Part B has 10 interview questions with answers tied to this code.

Source paths below start at `app/src/main/java/com/example/pocketagent/` (written `main/…`) and tests at `app/src/test/java/com/example/pocketagent/` (written `test/…`).

---

## Part A: How it works

### Request flow

```
ChatScreen ──sendMessage()──> ChatViewModel                       presentation
                                 │ messages (user + assistant, no system message)
                                 v
                          SendChatMessageUseCase                  domain
                                 │ [system] + messages
                                 v
                          AIRepository ──> AIRepositoryImpl       data
                                 │ ChatMessage -> MessageDto, model, max_completion_tokens
                                 v
                          OpenAiApi (Retrofit, suspend)
                                 │ OkHttp: OpenAiAuthInterceptor adds the Bearer key,
                                 │         debug builds log (key redacted)
                                 v
                          api.openai.com  POST /v1/chat/completions
                                 │ ChatCompletionResponse, or an exception
                                 v
       AiResult.Success(reply)  or  AiResult.Failure(AiError)  ──> ChatUiState
```

### The layers and their key classes

**Networking (`core/network`)**

| File | What it does |
|------|--------------|
| `main/core/network/NetworkFactory.kt` | Plain functions that build the stack: `createJson()` (`ignoreUnknownKeys`, `explicitNulls = false`), `createBaseOkHttpClient()`, `createOpenAiOkHttpClient()`, `createRetrofit()`. Tests call the same functions with a MockWebServer URL. |
| `main/core/network/NetworkTimeouts.kt` | Connect 15 s, write 30 s, read 60 s, whole call 90 s. LLM replies are slow, especially from reasoning models. |
| `main/core/network/OpenAiAuthInterceptor.kt` | Adds `Authorization: Bearer <key>` from `AppConfig`. Only the OpenAI client has it, so the key never goes to another host. |
| `main/core/network/HttpLogging.kt` | `createHttpLoggingInterceptor()`: `Level.BODY` through `AppLogger`, tag `OpenAI-HTTP`, `Authorization` redacted. |
| `main/core/network/NetworkModule.kt` | Hilt providers: `Json`, the base client, the `@OpenAi` client (logging only when `BuildConfig.DEBUG`), the `@OpenAi` Retrofit and `OpenAiApi`. |

**Data (`data`)**

| File | What it does |
|------|--------------|
| `main/data/remote/openai/ChatCompletionDtos.kt` | `@Serializable` wire models: `ChatCompletionRequest`, `MessageDto`, `ChatCompletionResponse`, `ChoiceDto`, `UsageDto`, `OpenAiErrorResponse`, `OpenAiErrorDto`. `@SerialName` maps snake_case. |
| `main/data/remote/openai/OpenAiApi.kt` | Retrofit interface: `@POST("chat/completions") suspend fun createChatCompletion(...)`. |
| `main/data/remote/openai/OpenAiErrorMapper.kt` | `map(throwable): AiError`, the single place that classifies failures. |
| `main/data/repository/AIRepositoryImpl.kt` | Implements `AIRepository`: missing-key short-circuit, domain → DTO mapping, the call, `toResult()`, error mapping, cancellation rethrown. |
| `main/data/di/DataModule.kt` | Binds `AIRepositoryImpl` to `AIRepository`. |

**Domain (`domain`, pure Kotlin)**

| File | What it does |
|------|--------------|
| `main/domain/model/ChatMessage.kt` | `ChatRole { SYSTEM, USER, ASSISTANT }` and `ChatMessage(role, content)`. |
| `main/domain/model/AiError.kt` | Sealed interface: `MissingApiKey`, `InvalidApiKey`, `RateLimited`, `QuotaExceeded`, `Timeout`, `NoNetwork`, `Server(code)`, `InvalidResponse(detail)`. |
| `main/domain/model/AiResult.kt` | Sealed `AiResult<out T>`: `Success(value)` or `Failure(error)`. |
| `main/domain/model/ChatPrompts.kt` | `ChatPrompts.SYSTEM`, the system prompt. |
| `main/domain/repository/AIRepository.kt` | `suspend fun complete(messages): AiResult<ChatMessage>`, `fun isConfigured()`. |
| `main/domain/usecase/SendChatMessageUseCase.kt` | Puts the system message in front of the history; rejects a history that does not end with a non-blank user message without calling the repository. |
| `main/domain/usecase/IsAiConfiguredUseCase.kt` | Drives the missing-key banner. |

**Presentation (`presentation/chat`)**

| File | What it does |
|------|--------------|
| `main/presentation/chat/ChatUiState.kt` | `messages`, `input`, `isSending`, `error`, `isConfigured`, and derived `canSend`. |
| `main/presentation/chat/ChatViewModel.kt` | `sendMessage()`, `retry()`, `clearConversation()`, `dismissError()`; keeps the request `Job`. |
| `main/presentation/chat/ChatScreen.kt` | Stateful and stateless `ChatScreen`: top bar with Clear, missing-key banner, bubbles with auto-scroll, "Thinking…" row, error card, input row. |
| `main/presentation/chat/AiErrorMessages.kt` | `AiError.messageRes()` (to `@StringRes`) and `AiError.canRetry`. |
| `main/presentation/navigation/PocketAgentApp.kt` | `consumeWindowInsets(innerPadding)` on the NavHost, so the input row sits just above the keyboard. |

### History

The API is stateless, so the app resends the conversation every time. `ChatViewModel` keeps only the visible user and assistant messages in `ChatUiState.messages`. `SendChatMessageUseCase` prepends `ChatMessage(SYSTEM, ChatPrompts.SYSTEM)` on each call, so the system prompt is never stored or shown. The ViewModel is scoped to the Chat back-stack entry: history survives tab switches and rotation, but not process death, and nothing is written to storage.

### Cancellation

`ChatViewModel.request()` launches the call in `viewModelScope` and keeps the `Job`. `clearConversation()` cancels that job before emptying the state. Cancelling resumes the suspended Retrofit call with a `CancellationException`, and OkHttp cancels the HTTP call (logcat shows `<-- HTTP FAILED: java.io.IOException: Canceled`). Because the coroutine ends with that exception, neither branch of `when (result)` runs, so the late reply is dropped. `AIRepositoryImpl` catches `CancellationException` first and rethrows it; otherwise its `catch (e: Exception)` would turn cancellation into an error.

### Error mapping

`OpenAiErrorMapper.map()` checks, in order:

1. `HttpException`: 401 → `InvalidApiKey`; 429 → `QuotaExceeded` if the body's `error.code` is `insufficient_quota`, else `RateLimited`; 5xx → `Server(code)`; other 4xx → `InvalidResponse(error.message)`.
2. `InterruptedIOException` → `Timeout` (covers `SocketTimeoutException` and OkHttp's call timeout). Checked before `IOException` because it is a subclass.
3. Any other `IOException` → `NoNetwork`.
4. `SerializationException` or anything else → `InvalidResponse(null)`.

`AIRepositoryImpl` adds two cases that are not exceptions: a blank key gives `MissingApiKey` before any I/O, and a 200 reply with no `choices[0].message.content` gives `InvalidResponse("The reply had no text (<finish_reason or 'no choices'>).")`. The screen maps each kind to a string resource; Retry is hidden for `MissingApiKey` and `InvalidApiKey`.

### Redacted logging

In debug builds `NetworkModule` adds `createHttpLoggingInterceptor(appLogger)` after the auth interceptor. Application interceptors run in the order added, so the logger sees the request with the header and prints `Authorization: ██`. Release builds pass `null` and get no logging interceptor. Konsist also fails the build if any file outside `core/config` mentions the key's property name.

### How the tests cover it

| Test | Covers |
|------|--------|
| `test/core/network/NetworkFactoryTest.kt` | Timeouts; JSON ignores unknown keys and omits nulls |
| `test/core/network/OpenAiAuthInterceptorTest.kt` | Bearer header only on the OpenAI client (MockWebServer) |
| `test/core/network/HttpLoggingTest.kt` | A capturing `AppLogger` sees the request but never the key |
| `test/data/remote/openai/OpenAiApiTest.kt` | Path, method, JSON body (ordered messages, `max_completion_tokens`, no `temperature`); success and error bodies parse |
| `test/data/remote/openai/OpenAiErrorMapperTest.kt` | Every status and exception to its `AiError` |
| `test/data/repository/AIRepositoryImplTest.kt` | End to end against MockWebServer: success, each error kind, malformed JSON, empty `choices`, a timeout with a 1-second client, a refused connection |
| `test/data/repository/AIRepositoryImplUnitTest.kt` | No API call with a blank key; `CancellationException` propagates (MockK) |
| `test/domain/usecase/SendChatMessageUseCaseTest.kt` | System message first, history in order; invalid history rejected without a call |
| `test/presentation/chat/ChatViewModelTest.kt` | Send, input cleared, failure, retry without duplicates, Clear dropping a late reply, blank input, missing key; uses `MainDispatcherRule` |
| `test/presentation/chat/ChatScreenTest.kt` | Robolectric Compose tests of the stateless screen |
| `test/konsist/ArchitectureRulesTest.kt` | Retrofit/OkHttp only in `data` and `core.network`; ViewModels never import `core.network` |
| `test/testutil/MainDispatcherRule.kt` | Swaps `Dispatchers.Main` for a `StandardTestDispatcher` |

---

## Part B: Interview questions

### 1. The Chat Completions API is stateless. How does the model remember earlier messages?

It does not: every request carries the whole conversation. Each message has a role: `system` (the app's instructions), `user` and `assistant`. In this app `ChatViewModel` keeps the user and assistant messages, and `SendChatMessageUseCase` builds `listOf(system) + history` for every call, so a follow-up such as "repeat your previous answer in capital letters" works because the earlier answer is in the request. `SendChatMessageUseCaseTest` checks the order. The cost is that every turn resends all earlier tokens, which is why the README lists unbounded history as a known limit with Clear as the workaround.

### 2. Why does the request send no `temperature`, and why `max_completion_tokens` instead of `max_tokens`?

The default model is a reasoning model, which only accepts the default temperature and returns HTTP 400 for any other value. Reasoning models also produce hidden reasoning tokens before the visible answer, and `max_completion_tokens` limits both together; `max_tokens` is the older parameter. `ChatCompletionRequest` therefore has no `temperature` field at all, and `AIRepositoryImpl` sets `maxCompletionTokens = MAX_COMPLETION_TOKENS` (4096). `OpenAiApiTest` asserts that neither `temperature` nor `max_tokens` appears in the JSON body.

### 3. What do `finish_reason` and `usage` tell you?

`finish_reason` says why generation stopped: `stop` means the model finished, `length` means it hit `max_completion_tokens`. With reasoning models a `length` reply can have no visible text at all, because the reasoning used the budget. `AIRepositoryImpl.toResult()` turns a reply without text into `InvalidResponse("The reply had no text (length).")`, so the cause is visible. `usage` gives prompt, completion and total tokens, which is what you are billed for. It is parsed into `UsageDto` but not shown yet.

### 4. Both a rate limit and an exhausted quota return HTTP 429. How does the app tell them apart, and why does it matter?

Only the error body differs: `{"error": {"code": "insufficient_quota", ...}}` means the account has no credit. `OpenAiErrorMapper.mapHttp()` parses the body with the shared `Json` and returns `QuotaExceeded` for that code, and `RateLimited` for anything else, including an unreadable body. It matters because the advice is opposite: a rate limit goes away if you wait and retry, while a quota problem needs credit added first. The two have different strings (`ai_error_rate_limited`, `ai_error_quota_exceeded`), and `OpenAiErrorMapperTest` covers both codes and the unreadable body.

### 5. Why a sealed `AiResult` with a sealed `AiError` instead of throwing exceptions or using `kotlin.Result`?

A sealed type is a closed set, so `when (result)` and `when (error)` must handle every case and the compiler checks it. `AiError.messageRes()` has no `else` branch, so adding a new error kind will not compile until it has a message. `kotlin.Result` only carries an untyped `Throwable`, so every caller would have to guess what it might be. Exceptions also leak details (stack traces, bodies) upward; here everything stops at `AIRepositoryImpl`, and the ViewModel only sees `AiResult`.

### 6. How does Clear cancel a request that is already on the network, and what would break it?

`ChatViewModel` stores the `Job` from `viewModelScope.launch` and `clearConversation()` calls `requestJob?.cancel()`. Retrofit's suspend adapter cancels the OkHttp call when the coroutine is cancelled, and the coroutine ends with `CancellationException`, so the code that would append the reply never runs. On the emulator, logcat showed `IOException: Canceled` after Clear. Cancellation breaks if any layer swallows `CancellationException`: `AIRepositoryImpl` has `catch (e: Exception)`, which would catch it too, so it has a `catch (e: CancellationException) { throw e }` before it. `AIRepositoryImplUnitTest` and the "clear during a pending request" test in `ChatViewModelTest` cover this.

### 7. Why is there no `withContext(Dispatchers.IO)` around the network call?

Retrofit's `suspend` functions do not block the calling thread. Retrofit enqueues the call on OkHttp's own dispatcher threads and suspends the coroutine until the response arrives. So `api.createChatCompletion(request)` is main-safe and can be called from `viewModelScope` (which runs on `Dispatchers.Main`). Adding `withContext(Dispatchers.IO)` would only add a thread switch. You would still need it for blocking work, such as `Call.execute()` or reading a file.

### 8. How do interceptors attach the key, and how does the app make sure the key never leaks?

`OpenAiAuthInterceptor` rewrites each request with `header("Authorization", "Bearer …")`. It is added only to the `@OpenAi` client built by `createOpenAiOkHttpClient()`, so the base client (and DummyJSON in Phase 4) never sends it; `OpenAiAuthInterceptorTest` checks both. Logging is added after auth, so it sees the real header, but `redactHeader("Authorization")` prints `██`, and `HttpLoggingTest` asserts the key never reaches the captured log. Release builds get no logging interceptor. `AppConfig.toString()` prints the key only as present or missing, and Konsist fails the build if any file outside `core/config` mentions the key's property name. The key is still compiled into the APK, so a production app should call OpenAI through its own backend.

### 9. How do you test the HTTP layer without calling OpenAI?

With MockWebServer: a real local HTTP server that returns queued responses and records requests. `AIRepositoryImplTest` builds the client with the same factory functions as the app (`createOpenAiOkHttpClient`, `createRetrofit`) and only changes the base URL, so the test runs the real Retrofit, OkHttp, kotlinx-serialization and `OpenAiErrorMapper`. It enqueues 401, 429, 500, 400 and malformed JSON responses, delays the headers by 3 s against a 1-second timeout to produce `Timeout`, and uses an unused port for `NoNetwork`. `server.takeRequest()` lets `OpenAiApiTest` check the path, method and JSON body.

### 10. How do you test a ViewModel that launches coroutines in `viewModelScope`?

`viewModelScope` uses `Dispatchers.Main`, which does not exist on the JVM. `MainDispatcherRule` replaces it with a `StandardTestDispatcher` for each test, and `runTest` shares its scheduler. A `StandardTestDispatcher` queues coroutines, so `ChatViewModelTest` can assert the state while a request is pending (input empty, `isSending` true, `canSend` false) and then call `advanceUntilIdle()` to let it finish. For Clear, the mocked use case calls `delay(10_000)`. The test calls `runCurrent()` so the request starts, then `clearConversation()`, then `advanceUntilIdle()`, and checks that the reply never appears. Virtual time means the 10 seconds take no real time.
