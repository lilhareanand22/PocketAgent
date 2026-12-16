# Design

## Context

Phase 2 (change `phase-2-ai-chat`) built a one-shot path: `ChatViewModel` → `SendChatMessageUseCase` → `AIRepository.complete()` → Retrofit `OpenAiApi` → `AiResult`. Failures are mapped once in `OpenAiErrorMapper`; only `CancellationException` escapes the repository. The `@OpenAi` OkHttp client adds the Bearer key and, in debug builds, a `Level.BODY` logging interceptor; it has a 60 s read and a 90 s call timeout. `ChatUiState.messages` is a plain `List<ChatMessage>`. See proposal.md for motivation and specs/ai-chat-streaming for the required behavior. The user chose to keep both modes behind a toggle, to use the `okhttp-sse` library, and to keep partial text on Stop and on interruption.

## Goals / Non-Goals

**Goals:**
- One cold `Flow` per streamed reply: collecting starts the HTTP request; cancelling the collector closes the connection.
- The streaming path reuses the one-shot path's pieces (auth, logging, JSON, error mapping, system prompt, validation) instead of duplicating them.
- Every streaming behavior can be tested deterministically against MockWebServer, including "text arrives before the stream ends".

**Non-Goals:**
- Changing one-shot behavior: with the toggle off, Chat behaves exactly as in Phase 2.
- Throttling or batching UI updates per token; chat replies are short enough for one state update per delta.
- Streaming for Phases 4-7 (tools, structured output); they keep using `complete()` until they need more.

## Decisions

### D1. Wire format: `stream: true` with usage
`ChatCompletionRequest` gains two optional fields, `stream: Boolean? = null` and `stream_options: StreamOptionsDto(include_usage = true)? = null`. Because the shared `Json` has `explicitNulls = false`, the one-shot body is unchanged (Phase 2's `OpenAiApiTest` keeps passing). The response is `text/event-stream`: each event is a `data:` line with one JSON chunk, and the stream ends with `data: [DONE]`. New DTOs:
- `ChatCompletionChunk(id, choices: List<ChunkChoiceDto> = emptyList(), usage: UsageDto? = null)`;
- `ChunkChoiceDto(index, delta: DeltaDto, finish_reason)`;
- `DeltaDto(role: String? = null, content: String? = null)`.

The first chunk usually carries only `role`; text chunks carry `content`; the last text chunk carries `finish_reason`; with `include_usage` a final chunk has empty `choices` and the `usage`. The existing `UsageDto` is reused.

### D2. SSE with `okhttp-sse`, bridged with `callbackFlow`
`data/remote/openai/OpenAiStreamingClient` builds an OkHttp `Request` for `POST {openAiBaseUrl}chat/completions` with the JSON body and `Accept: text/event-stream`, and opens it with an injected `EventSource.Factory` (`EventSources.createFactory(client)`). `fun stream(request): Flow<ChatCompletionChunk>` is a `callbackFlow`:
- `onEvent`: `[DONE]` closes the channel normally; any other `data` is decoded and sent with `trySendBlocking`, which waits instead of dropping when the collector is slow;
- `onFailure(throwable, response)`: closes the channel with the cause (an HTTP status becomes `OpenAiHttpException(code, errorBody)`, the body read inside the callback);
- `onClosed`: closes normally (a stream that ends without `[DONE]`);
- `awaitClose { eventSource.cancel() }`: cancelling the collector cancels the HTTP call.

Callbacks that arrive after the channel is closed (for example `onFailure(IOException("Canceled"))` after Stop) are ignored, because `close()` on a closed channel does nothing.
- *Alternative:* a hand-written `data:` line parser over a Retrofit `@Streaming` body. The user chose the library: less parsing code, and the lesson becomes bridging callbacks into a `Flow`.

### D3. A streaming OkHttp client without the call timeout
`NetworkModule` provides an `@OpenAiStreaming` `OkHttpClient` built by a plain function `createOpenAiStreamingOkHttpClient(openAiClient) = openAiClient.newBuilder().callTimeout(0).build()`, plus the `EventSource.Factory` from it. It keeps the auth and logging interceptors and the connection pool. Without the 90 s whole-call limit a long reply can keep streaming; the 60 s read timeout now means "no data for 60 s", which maps to `Timeout` (spec: "Provider stops sending").

### D4. One error mapper for both paths
`OpenAiErrorMapper` gains a public `mapHttp(code, errorBody)` used by the `HttpException` branch and by `OpenAiHttpException`, so status rules (401, 429 quota vs rate limit, 5xx, other 4xx) live in one place. `map(throwable)` also covers stream causes: `SocketTimeoutException` (idle) → `Timeout`; any other `IOException` (dropped connection) → `NoNetwork`; `SerializationException` (bad chunk) and the library's "Invalid content-type" `IllegalStateException` → `InvalidResponse`. A chunk that is an `{"error": {...}}` object instead of a completion chunk maps to `InvalidResponse(error.message)`.

### D5. Domain: a stream of typed events, never an exception
`domain/model/ChatStreamEvent`: `TextDelta(text)`, `Finished(reason: FinishReason, usage: TokenUsage?)` and `Failed(error: AiError)`, with `FinishReason { STOP, LENGTH, OTHER }` and `TokenUsage(prompt, completion, total)`. `AIRepository` gains `fun streamCompletion(messages): Flow<ChatStreamEvent>`. The flow emits zero or more `TextDelta`s and then exactly one `Finished` or `Failed`, and it never throws except `CancellationException`, the same rule as `AiResult`.
- `AIRepositoryImpl.streamCompletion` emits `Failed(MissingApiKey)` without any I/O when the key is blank; maps chunks to deltas (skipping empty `content`); remembers `finish_reason` and `usage`; emits `Finished` when the source completes; and turns a source failure into `Failed(errorMapper.map(cause))` with `catch`. A stream that finishes with no text at all becomes `Failed(InvalidResponse("The reply had no text (...)"))`, as in one-shot mode.
- *Why events instead of a throwing Flow:* the ViewModel handles every outcome with an exhaustive `when`, as with `AiResult`, and cannot forget a `catch`.

### D6. Use cases share the conversation rules
`StreamChatMessageUseCase(history): Flow<ChatStreamEvent>` adds the system message and validates the last message exactly like `SendChatMessageUseCase`; an invalid history yields `flowOf(Failed(InvalidResponse))` without calling the repository. The prepend-and-validate logic moves into one shared function in `domain/usecase` that both use cases call.

### D7. Presentation state: items with a reply status
`ChatUiState.messages` becomes `List<ChatItem>`, where `ChatItem(message: ChatMessage, status: ReplyStatus = COMPLETE)` and `ReplyStatus { COMPLETE, STREAMING, STOPPED, INCOMPLETE, INTERRUPTED }`. New fields: `isStreamingEnabled = true`; derived `isStreamingReply` (a `STREAMING` item is last) and `canStop = isSending && isStreamingEnabled`. The request history is every item's `message`, so stopped, incomplete and interrupted partial text is sent as an earlier assistant message (spec: "Follow-up after stopping"); Retry removes an `INTERRUPTED` last item first.
- *Alternative:* keep `List<ChatMessage>` plus a separate `streamingText` and a map of marks. Rejected: three fields that must stay in sync, versus one list.

### D8. ViewModel streaming flow
`sendMessage()` and `retry()` branch on `isStreamingEnabled`. The streaming branch launches `useCase(history).collect { event -> ... }` in the same `requestJob` as one-shot mode:
- `TextDelta`: append to the last item if it is `STREAMING`, otherwise add a new `STREAMING` assistant item;
- `Finished`: the `STREAMING` item becomes `COMPLETE`, or `INCOMPLETE` for `LENGTH`; `isSending = false`;
- `Failed`: a `STREAMING` item becomes `INTERRUPTED`; `error` is set; `isSending = false`.

`stopReply()` cancels the job, turns a `STREAMING` item into `STOPPED`, and clears `isSending` (no error). `clearConversation()` is unchanged: cancelling the job stops the collection, so no later delta lands. `setStreamingEnabled(enabled)` is ignored while `isSending`. The ViewModel's scope keeps the toggle for the session (spec: "Toggle lasts for the session"), with no `SavedStateHandle` or DataStore.

### D9. Chat UI
- Top bar: a "Stream" label and a `Switch` (test tag `chat_stream_toggle`), disabled while sending, next to Clear.
- Input row: Send becomes a Stop `IconButton` (content description "Stop") when `canStop`.
- "Thinking…" row: shown while `isSending` and no `STREAMING` item exists yet.
- Bubble marks: a small label under the text for `STOPPED` ("Stopped"), `INCOMPLETE` ("Incomplete: length limit reached") and `INTERRUPTED` ("Interrupted").
- Auto-scroll: keyed on the item count and on the length of the last item's text, using `scrollToItem` (not animated) so a growing reply stays in view without fighting animations.

### D10. Debug logging keeps streaming
`HttpLoggingInterceptor` does not buffer `text/event-stream` response bodies (it logs that the body is streaming), so debug builds still receive deltas as they arrive, and the `Authorization` header stays redacted. A test runs the streaming client with the debug logging interceptor and checks that the first delta arrives before the server sends the rest.

### D11. Tests
- **MockWebServer SSE:** events parse in order, `[DONE]` completes, usage is read, and `stream`/`stream_options` are in the request body. Also 401 and 429 bodies before the stream, a malformed chunk, an in-stream `error` object, a body cut off midway (`NoNetwork`), and an idle stream with a 1-second read timeout (`Timeout`).
- **Incremental and cancellation:** a custom `MockResponseBody` writes one event, then waits on a latch that the test releases only after it has collected the first delta. This proves deltas arrive before the stream ends, with no timing guesses. Cancelling the collector makes the server's next write fail, which proves the connection was closed.
- **Repository and use case:** missing key emits `Failed(MissingApiKey)` with no call; event mapping; no-text stream; history validation.
- **ViewModel (fake flows with `MainDispatcherRule`):** growing reply; Finished → complete or incomplete; Stop with and without text; interruption keeps the partial text; Retry removes it and does not duplicate the user message; Clear while streaming; the toggle locked while sending; one-shot mode unchanged.
- **Compose (Robolectric):** toggle state and lock, Stop shown instead of Send, Thinking row before the first text, the marks.
- **Konsist:** no new rule. The existing "Retrofit and OkHttp only in data and core network" rule already covers `okhttp3.sse.*`.

## Risks / Trade-offs

- [A reasoning model may think for more than 60 s before its first event] → That surfaces as `Timeout`, the same limit as the one-shot read timeout. The README documents it, and Retry is available.
- [One state update and recomposition per token] → Fine for chat-length replies; batching is a non-goal and can be added later without changing the specs.
- [`trySendBlocking` blocks an OkHttp thread while the collector is busy] → The collector only appends text to state, so waits are short; this is preferred over silently dropping deltas from a full buffer.
- [Late library callbacks after cancellation] → Ignored by closing the channel once; covered by the cancellation test.
- [Changing `ChatUiState.messages` to `ChatItem` touches Phase 2 code and tests] → Mechanical; the Phase 2 ViewModel and screen tests are updated in the same task so one-shot behavior stays covered.
- [Logging a streamed request in debug builds] → The prompt is logged as in Phase 2, the key is redacted, and release builds log nothing.

## Migration Plan

`ChatUiState.messages` changes from `List<ChatMessage>` to `List<ChatItem>`. `ChatScreen`, `ChatViewModel` and their Phase 2 tests are updated together. The one-shot request body, the error kinds and the error strings are unchanged. Nothing is persisted, so there is no data migration. To roll back, turn the toggle off (one-shot mode is untouched), or revert the change.
