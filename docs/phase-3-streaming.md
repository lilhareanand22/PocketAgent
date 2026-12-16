# Phase 3: Streaming chat replies

This guide covers Phase 3 only: the Chat tab can now show the reply **token by token** as the model writes it, using server-sent events (SSE) and a Kotlin `Flow`. A **Stream** switch keeps the Phase 2 one-shot mode available for comparison. Part A explains the implementation; Part B has 10 interview questions with answers tied to this code.

Source paths below start at `app/src/main/java/com/example/pocketagent/` (written `main/…`) and tests at `app/src/test/java/com/example/pocketagent/` (written `test/…`).

---

## Part A: How it works

### Streaming flow

```
ChatScreen ──sendMessage()──> ChatViewModel (isStreamingEnabled = true)         presentation
                                 │ history: every ChatItem's message
                                 v
                          StreamChatMessageUseCase                               domain
                                 │ conversationFor(history) = [system] + history
                                 v
                          AIRepository.streamCompletion ──> AIRepositoryImpl     data
                                 │ request with stream = true, stream_options.include_usage
                                 v
                          OpenAiStreamingClient.stream (callbackFlow)
                                 │ okhttp-sse EventSource over the streaming OkHttp client
                                 v
                          api.openai.com ── text/event-stream ──> data: {chunk} ... data: [DONE]
                                 │
   Flow<ChatCompletionChunk> ──> Flow<ChatStreamEvent>: TextDelta*, then Finished | Failed
                                 │
                                 v
   ChatViewModel.collect: TextDelta appends to one STREAMING ChatItem; Finished / Failed set its status
```

Every arrow going down is a function call that returns a **cold flow**: nothing touches the network until `ChatViewModel` calls `collect`. Every arrow going up is a value emitted into that flow.

### The wire format (SSE)

The request is the Phase 2 request plus two fields (`main/data/remote/openai/ChatCompletionDtos.kt`, `ChatCompletionRequest.stream` and `streamOptions`):

```json
{"model":"…","messages":[…],"max_completion_tokens":4096,"stream":true,"stream_options":{"include_usage":true}}
```

OpenAI answers `200` with `Content-Type: text/event-stream` and keeps the connection open. Each event is a `data:` line followed by a blank line:

```
data: {"choices":[{"index":0,"delta":{"role":"assistant","content":""}}]}

data: {"choices":[{"index":0,"delta":{"content":"Hel"}}]}

data: {"choices":[{"index":0,"delta":{"content":"lo"},"finish_reason":"stop"}]}

data: {"choices":[],"usage":{"prompt_tokens":9,"completion_tokens":3,"total_tokens":12}}

data: [DONE]
```

- The first chunk carries only the role.
- Each later chunk carries a **delta**: just the new text, not the reply so far.
- The last text chunk carries `finish_reason` (`stop`, `length`, …).
- Because of `include_usage`, a final chunk with **empty `choices`** carries the token usage.
- `[DONE]` is a sentinel, not JSON: it means "the stream is over".

These map to `ChatCompletionChunk`, `ChunkChoiceDto` and `DeltaDto`, where every field has a default because most chunks leave most fields out.

### The layers and their key classes

**Core network** (`main/core/network/`)
- `NetworkFactory.kt` → `createOpenAiStreamingOkHttpClient(openAiClient)`. It is the OpenAI client (same auth interceptor, debug logging, connection pool) with `callTimeout(0)`. The 90 s whole-call timeout would cut off a long reply that is streaming normally. The 60 s **read** timeout stays: it is the time allowed between two pieces of data, so a stream that goes silent still fails.
- `NetworkModule.kt` → the `@OpenAiStreaming` qualifier, `provideOpenAiStreamingOkHttpClient` and `provideOpenAiEventSourceFactory`, which is `EventSources.createFactory(client)` from **okhttp-sse**.

**Data** (`main/data/`)
- `remote/openai/OpenAiStreamingClient.kt` is the bridge from callbacks to a `Flow`; see the next section.
- `remote/openai/OpenAiErrorMapper.kt` now also understands two exceptions the streaming client throws: `OpenAiHttpException(code, errorBody)` for a non-2xx status before the stream, and `OpenAiStreamErrorException(error)` for an `{"error":…}` object sent inside the stream. Both go through the same `mapHttp` rules as Retrofit's `HttpException`, so 401, 429 (quota vs rate) and 5xx map exactly as in Phase 2.
- `repository/AIRepositoryImpl.kt` → `streamCompletion(messages)`:
  - no key → `flowOf(Failed(MissingApiKey))` with no request;
  - otherwise `flow { … }` collects the chunks. A private `StreamProgress` remembers `finish_reason`, `usage` and whether any text arrived; non-empty deltas are emitted as `TextDelta`;
  - when the source completes, it emits `Finished(reason, usage)`, or `Failed(InvalidResponse("The reply had no text (…)."))` if nothing arrived;
  - `.catch { emit(Failed(errorMapper.map(it))) }` turns any upstream failure into one typed event.

**Domain** (`main/domain/`)
- `model/ChatStreamEvent.kt` defines `TextDelta(text)`, `Finished(reason: FinishReason, usage: TokenUsage?)` and `Failed(error: AiError)`. The contract: zero or more `TextDelta`s, then exactly one `Finished` or `Failed`. Nothing above the repository sees a chunk, JSON or an exception.
- `repository/AIRepository.kt` → `fun streamCompletion(messages): Flow<ChatStreamEvent>`. It is **not** `suspend`: building a cold flow is instant, and the work happens on `collect`.
- `usecase/ConversationRequest.kt` → `conversationFor(history)`. The "system message first, then history; the last message must be a user prompt" rule was moved here from `SendChatMessageUseCase`, so both modes send exactly the same messages.
- `usecase/StreamChatMessageUseCase.kt` → an invalid history gives `flowOf(Failed(…))`; otherwise `repository.streamCompletion(conversationFor(history))`.

**Presentation** (`main/presentation/chat/`)
- `ChatItem.kt` → `ChatItem(message, status)` and `ReplyStatus { COMPLETE, STREAMING, STOPPED, INCOMPLETE, INTERRUPTED }`. The status is a screen concern; `ChatUiState.history` strips it before a request.
- `ChatUiState.kt` → `isStreamingEnabled` (default `true`), plus the derived `canStop` (`isSending && isStreamingEnabled`) and `isStreamingReply` (the last item is `STREAMING`).
- `ChatViewModel.kt`:
  - `request()` reads the mode once and launches `streamReply` or `completeReply` in `viewModelScope`;
  - `streamReply` collects events. `TextDelta` → `appendDelta` (the first delta creates the `STREAMING` item, later ones append to it); `Finished` → `COMPLETE` or `INCOMPLETE` for `LENGTH`; `Failed` → `INTERRUPTED` plus the error;
  - `stopReply()`, `setStreamingEnabled()` (ignored while sending) and `retry()` (drops an `INTERRUPTED` item first) complete the picture.
- `ChatScreen.kt`:
  - the top bar has the **Stream** `Switch` (tag `chat_stream_toggle`, disabled while sending);
  - a **Stop** button replaces Send while `canStop`;
  - "Thinking…" shows only until the first text arrives;
  - a small mark under a bubble shows "Stopped", "Incomplete: length limit reached" or "Interrupted";
  - `MessageList` scrolls on every new item, every change in the last item's text length **and** its status (a mark makes the bubble taller). `scrollToBottomOf(index)` (`main/presentation/chat/LazyListScrolling.kt`) calls `scrollToItem(index)`, then reads the fresh `layoutInfo` and `scrollBy`s exactly the hidden part of the item, so the bottom of a reply taller than the screen stays in view. It is not animated, so per-token updates do not fight a running animation. A first version passed `scrollOffset = Int.MAX_VALUE` to `scrollToItem` instead: it passed on Robolectric, but on the emulator the item's top stayed pinned while its new text grew out of view. The manual check caught that.

### How SSE callbacks become a `Flow`

okhttp-sse is callback-based. `EventSourceListener` has `onOpen`, `onEvent`, `onClosed` and `onFailure`, all called on OkHttp's reader thread. A `Flow` is pull-based and lives in a coroutine. `callbackFlow` is the adapter (`OpenAiStreamingClient.stream`):

```kotlin
callbackFlow {
    val listener = object : EventSourceListener() {
        override fun onEvent(…, data: String) {
            if (data.trim() == "[DONE]") { channel.close(); return }   // normal end
            val chunk = decode(data)                                   // bad JSON or {"error":…}: close(e) + cancel
            trySendBlocking(chunk).onFailure { eventSource.cancel() }  // back-pressure; stop if cancelled
        }
        override fun onFailure(…, t, response) { channel.close(failureCause(t, response)) }
        override fun onClosed(…) { channel.close() }
    }
    val eventSource = eventSourceFactory.newEventSource(httpRequest(request), listener)
    awaitClose { eventSource.cancel() }
}
```

- **`channel.close()`** completes the flow normally. **`channel.close(e)`** makes the collector's `collect` throw `e`, and the repository's `catch` maps it.
- **`trySendBlocking`** blocks the OkHttp thread until the channel has room. It never drops a chunk (`trySend` could, when the buffer is full), and it never suspends, which a plain callback can't do anyway. If the flow is already closed (cancelled), it fails, and the listener cancels the call.
- **`awaitClose { … }`** keeps the producer alive until the channel closes, then runs its block. It runs on normal completion, on failure **and** on cancellation of the collector. That makes it the one place that guarantees the HTTP connection is released.

### Cancellation, Stop and partial text

- **Stop** calls `requestJob.cancel()`. The collecting coroutine is cancelled, which cancels the flow chain, which runs `awaitClose`, which calls `eventSource.cancel()`, which closes the socket. `stopReply()` then marks the `STREAMING` item `STOPPED` and clears `isSending`. If no text had arrived, there is no item to mark: nothing is added and no error is shown.
- **The stopped text is real history.** `ChatUiState.history` includes it, so the next request sends it as an `assistant` message, and the model can "continue" from it.
- **Clear** cancels the same way and empties the list, so a late delta cannot land in a cleared chat.
- **`catch` vs cancellation:** `Flow.catch` does not catch the `CancellationException` from a cancelled collector, so Stop and Clear never turn into an error card. This is the streaming equivalent of Phase 2's "always rethrow `CancellationException`".
- **`OpenAiStreamingClientTest` proves the socket really closes:** after `first()` (which cancels once it has one item), the test server's write fails within 5 s.

### Errors during a stream

| When | What the user sees | Why |
|------|--------------------|-----|
| Before any text (401, 429, 5xx, no network, timeout, bad first chunk) | Error card, no reply bubble; Retry rules as in Phase 2 | `Failed` arrives with no `STREAMING` item to mark |
| After some text (network drop, read timeout) | The partial text marked "Interrupted", plus the error card | `withLastStreaming(INTERRUPTED)` keeps the text |
| Retry after an interruption | The partial text disappears and a new reply streams in | `retry()` filters out `INTERRUPTED` items, so the last message is the user prompt again |
| `finish_reason: length` | The text, marked "Incomplete: length limit reached", no error | It is a valid, cut-off reply, not a failure |
| No text at all (only role + finish) | "The reply could not be used. (The reply had no text (stop).)" | Same rule as one-shot mode |

### How the tests cover it

| Test | What it proves |
|------|----------------|
| `test/data/remote/openai/ChatCompletionChunkTest` | The streaming flags are sent (and omitted in one-shot); each chunk shape parses |
| `test/data/remote/openai/OpenAiStreamingClientTest` | Real SSE over MockWebServer: order and `[DONE]`, request headers and body, 401 before the stream, malformed chunk, error object, drop midway, silent-stream read timeout, **chunks arrive before the body ends** (a gated body holds the rest back), cancelling closes the socket, key absent from debug logs |
| `test/data/remote/openai/OpenAiErrorMapperTest` | The streaming exceptions map like their Retrofit equivalents |
| `test/data/repository/AIRepositoryImplStreamingTest` | The exact `ChatStreamEvent` list for success with usage, `length`, every error kind, malformed chunk, no text and a drop after text |
| `test/data/repository/AIRepositoryImplUnitTest` | No key → `Failed(MissingApiKey)` and `stream()` is never called (MockK) |
| `test/domain/usecase/StreamChatMessageUseCaseTest` | Same messages as one-shot; stopped text sent as history; invalid history rejected without a call |
| `test/presentation/chat/ChatViewModelStreamingTest` | Fake flows with `delay()` plus virtual time: growth in one item, Stop with and without text, follow-up after Stop, interruption and Retry, `length`, Clear while streaming, toggle locked while waiting, one-shot when off |
| `test/presentation/chat/ChatScreenTest` | Toggle state and lock, Stop replacing Send, Thinking only before the first text, the three marks (Robolectric) |
| `test/presentation/navigation/PocketAgentNavigationTest` | The toggle turned off survives switching tabs |

The test helpers live in `test/testutil/SseTestData.kt`: event builders (`textChunk`, `finishChunk`, `reply`), `droppedStreamResponse` (it declares more bytes than it sends, then closes the socket), and three custom `MockResponseBody`s: `GatedSseBody`, `UntilClosedSseBody` and `SilentAfterSseBody`.

---

## Part B: Interview questions

### 1. What does an SSE stream from the Chat Completions API look like, and how does the client know it has ended?

It is an HTTP `200` with `Content-Type: text/event-stream` that stays open. Each event is `data: <payload>` followed by a blank line. Here every payload is a JSON chunk, except the last one, `data: [DONE]`, which is a sentinel the client must check for before parsing (`OpenAiStreamingClient` compares `data.trim()` with `DONE` and calls `channel.close()`). Parsing `[DONE]` as JSON would fail. okhttp-sse does the line framing and hands each `data` string to `onEvent`; if the server just closes the connection, `onClosed` also completes the flow.

### 2. How do you turn a callback API like `EventSourceListener` into a `Flow`, and what is `awaitClose` for?

Use `callbackFlow { … }`. Inside it you register the callback, forward values with `trySend` or `trySendBlocking`, and end with `close()` or `close(cause)`. The block must end with `awaitClose { cleanup }`: it suspends the producer until the channel closes, then runs the cleanup. Without it the builder would return immediately, and `callbackFlow` throws an `IllegalStateException`. Here the cleanup is `eventSource.cancel()`. Because `awaitClose` runs for completion, failure and cancellation alike, it is the one guarantee that the HTTP connection is released.

### 3. Why are these flows cold, and what does that give you?

`streamCompletion()` and `StreamChatMessageUseCase()` only **build** a flow. The request starts when `ChatViewModel` calls `collect`, and each collection is its own request. So the domain can return a flow without suspending, a test can call the function and inspect calls before collecting, and **lifetime equals the collecting coroutine**: cancelling `requestJob` (Stop, Clear, or the ViewModel being cleared) cancels the flow, which runs `awaitClose` and closes the socket. A hot flow (`SharedFlow`) would keep running with no collector, which is wrong for a paid request.

### 4. `trySendBlocking` vs `trySend` vs `send`: which one fits here, and why?

`onEvent` is a plain callback on OkHttp's reader thread, so it cannot call the suspending `send`. `trySend` returns at once and **fails if the buffer is full**: under a slow collector, a chunk (part of the reply text) would be lost. `trySendBlocking` blocks the reader thread until there is room. That is back-pressure: OkHttp simply reads the socket more slowly. It is safe because the thread is OkHttp's, not the main thread. When it fails because the channel is closed (the flow was cancelled), `.onFailure { eventSource.cancel() }` stops reading.

### 5. Why does the streaming client turn off the call timeout but keep the read timeout?

`callTimeout` bounds the **whole** call. A long reply can stream normally for more than the 90 s used in one-shot mode, and would be cut off mid-sentence. `readTimeout` bounds the gap **between two reads**, which is exactly "the stream went silent". So `createOpenAiStreamingOkHttpClient` derives a client with `callTimeout(0)` and the same 60 s read timeout, auth and pool. `OpenAiStreamingClientTest` checks this with a stream that goes silent after one chunk and a 1 s read timeout: it fails with `SocketTimeoutException`, which the mapper turns into `AiError.Timeout`.

### 6. What is a delta, and what do `finish_reason` values mean for a streamed reply?

A delta is only the **new** text in a chunk (`choices[0].delta.content`), so the client appends: `appendDelta` in `ChatViewModel` grows one `STREAMING` item. The first delta usually has only `role`, and empty deltas are skipped in `StreamProgress.read`. `finish_reason` comes on the last text chunk. `stop` is a normal end (`COMPLETE`). `length` means `max_completion_tokens` ran out, which with a reasoning model includes hidden reasoning tokens, so the reply is kept but marked `INCOMPLETE`. Anything else maps to `FinishReason.OTHER`.

### 7. What does `stream_options.include_usage` change?

Without it, a streamed response carries **no** token usage, so you cannot see what a reply cost. With it, OpenAI adds one more chunk just before `[DONE]` with `"choices": []` and a `usage` object. Code that reads `choices[0]` without checking would crash on that chunk, which is why `ChatCompletionChunk.choices` defaults to empty and `StreamProgress.read` checks `firstOrNull()` after recording `usage`. The usage ends up in `ChatStreamEvent.Finished.usage` as a domain `TokenUsage`.

### 8. How should partial output behave when the user stops or the stream breaks?

Here they are deliberately different (`ChatViewModel`):
- **Stop** is the user's choice: keep the text, mark it `STOPPED`, show no error, and treat it as real history, so "continue" works.
- **Interruption** is a failure: keep the text so nothing visibly vanishes, mark it `INTERRUPTED` and show the error card. **Retry** then removes the partial text and regenerates the reply, so the conversation never holds half an answer followed by a full one, and the user message is never duplicated.

A failure before any text adds no bubble at all.

### 9. How do you test a streaming HTTP client without calling OpenAI?

Use MockWebServer with an SSE body (`SseTestData.streamResponse(...)`), then collect the real `OpenAiStreamingClient` flow and assert on the chunks. Harder cases need custom `MockResponseBody`s:
- **Streaming proof:** `GatedSseBody` writes the first event, then waits on a latch. The test receives the first chunk **before** releasing the rest, which proves nothing buffers the whole body (including the debug logging interceptor).
- **Mid-stream drop:** `droppedStreamResponse` declares a `contentLength` larger than what it writes, then closes the socket, so the client sees a truncated body (`IOException`) instead of a clean end.
- **Cancellation:** `UntilClosedSseBody` writes until its write fails. After `first()` cancels, that failure must happen within 5 s, which proves the socket was closed.

### 10. How do you test a ViewModel that collects a flow over time?

Stub the use case to return a fake flow with `delay`s (`ChatViewModelStreamingTest.story()`: "Once" at 100 ms, " upon" at 200 ms, then the end event). `MainDispatcherRule` installs a `StandardTestDispatcher` as `Dispatchers.Main`, so `viewModelScope` runs on virtual time. `advanceTimeBy(150)` then means "exactly one delta has arrived": the test checks the `STREAMING` item with "Once", calls `stopReply()`, and `advanceUntilIdle()` proves " upon" never lands. No real waiting and no flakiness, and the same technique covers Clear while streaming and the toggle lock.
