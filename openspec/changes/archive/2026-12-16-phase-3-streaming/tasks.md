# Tasks

## 1. Streaming network setup

- [x] 1.1 Add `okhttp-sse` (version from the OkHttp BOM) to the version catalog and `app/build.gradle.kts`; add `createOpenAiStreamingOkHttpClient(openAiClient)` (call timeout 0) and provide the `@OpenAiStreaming` client and its `EventSource.Factory` in `NetworkModule` (design D3); verify that `./gradlew :app:assembleDebug` succeeds and a `NetworkFactoryTest` case shows the streaming client has no call timeout, a 60 s read timeout, and the same interceptors as the OpenAI client

## 2. Domain stream types

- [x] 2.1 Add `ChatStreamEvent` (`TextDelta`, `Finished`, `Failed`), `FinishReason` and `TokenUsage` in `domain/model` (design D5); verify that it compiles and the Konsist "domain is framework-independent" rule passes

## 3. OpenAI streaming client

- [x] 3.1 Add the optional `stream` and `stream_options` request fields and the chunk DTOs (`ChatCompletionChunk`, `ChunkChoiceDto`, `DeltaDto`) (design D1); verify that Phase 2's `OpenAiApiTest` still passes (the one-shot body is unchanged) and that a new test shows a streaming request body has `"stream":true` and `"include_usage":true` and that sample role, text, finish and usage chunks parse
- [x] 3.2 Add `OpenAiHttpException`, the public `OpenAiErrorMapper.mapHttp(code, errorBody)`, the stream causes and the in-stream `error` object (design D4); verify with `OpenAiErrorMapperTest` cases that the Phase 2 cases still pass and that `OpenAiHttpException` 401 and 429 (both codes), an idle `SocketTimeoutException`, a dropped-connection `IOException`, an "Invalid content-type" `IllegalStateException` and an error chunk map as specified
- [x] 3.3 Add `OpenAiStreamingClient` with `callbackFlow`, `trySendBlocking`, `[DONE]` handling and `awaitClose { cancel() }` (design D2); verify with MockWebServer tests:
  - events in order, `[DONE]` completes the flow, and the request has `Accept: text/event-stream` and the Bearer header;
  - a 401 body before the stream, a malformed chunk, a body cut off midway, and an idle stream with a 1-second read timeout fail with the right causes;
  - a latch-controlled `MockResponseBody` shows the first chunk is collected before the server writes the rest, also with the debug logging interceptor installed (design D10);
  - cancelling the collector makes the server's next write fail

## 4. Repository and use case

- [x] 4.1 Add `AIRepository.streamCompletion` and implement it in `AIRepositoryImpl`: missing-key short-circuit, chunk-to-event mapping, `finish_reason` and `usage` in `Finished`, a no-text stream as `InvalidResponse`, failures through `catch` as `Failed`, cancellation not caught (design D5); verify with MockWebServer integration tests for a streamed success, each error kind from specs/ai-error-handling before the stream starts, a mid-stream drop after text, a `length` finish, and a MockK test that a blank key makes no request
- [x] 4.2 Move the prepend-system-message-and-validate logic into a shared function used by `SendChatMessageUseCase` and a new `StreamChatMessageUseCase` (design D6); verify that Phase 2's `SendChatMessageUseCaseTest` still passes and new tests show the streamed request has the system message first and the history in order, and an invalid history emits `Failed(InvalidResponse)` without calling the repository

## 5. Chat ViewModel

- [x] 5.1 Change `ChatUiState.messages` to `List<ChatItem>` with `ReplyStatus` (design D7), keeping one-shot behavior; update `ChatViewModel`, the stateless `ChatScreen` signature and the Phase 2 `ChatViewModelTest` and `ChatScreenTest`; verify that all Phase 2 ViewModel and screen tests pass unchanged in meaning
- [x] 5.2 Add the streaming branch, `stopReply()`, `setStreamingEnabled()`, `canStop` and the streaming Retry (design D8); verify with ViewModel tests using fake flows:
  - a growing reply in one item; `Finished` makes it complete, or incomplete for `LENGTH`;
  - Stop after text keeps it as stopped, and Stop before text adds nothing and shows no error;
  - an interruption keeps the partial text with the error; Retry removes it and the user message appears once;
  - Clear while streaming drops later deltas;
  - a follow-up sends the stopped text as history;
  - the toggle defaults on and is ignored while sending;
  - one-shot mode with the toggle off still uses `SendChatMessageUseCase`

## 6. Chat UI

- [x] 6.1 Add the "Stream" toggle to the top bar, Stop in place of Send, the Thinking-until-first-text rule, the Stopped / Incomplete / Interrupted marks, auto-scroll that follows a growing reply, and the new string resources (design D9); verify with Robolectric Compose tests of the stateless screen for each of those states
- [x] 6.2 Verify that the Phase 1 and Phase 2 navigation tests still pass, and add a navigation test showing that the toggle turned off survives switching tabs

## 7. Documentation and verification

- [x] 7.1 Add a README "Streaming" subsection under AI Chat: the SSE format (`data:` lines, `[DONE]`, delta chunks, final usage chunk), the `callbackFlow` bridge and cancellation, the toggle, Stop and the marks, the timeouts while streaming, and the debug-logging note; update the Konsist and tests tables; verify that each statement matches the code
- [x] 7.2 Run `./gradlew verifyAll`; verify that it ends with "verifyAll: all verification checks passed."

## 8. Manual check (needs the user's OK: uses real API credit)

- [x] 8.1 With the user's approval and their key in `local.properties`, run the app on an emulator and check:
  1. a long reply visibly streams in;
  2. Stop midway keeps the text marked as stopped;
  3. a follow-up uses the stopped text;
  4. the toggle turned off gives a one-shot reply;
  5. airplane mode midway shows the partial text with "no network", and Retry replaces it;
  6. Clear while streaming;
  7. debug logcat shows the request with the key redacted.

  Verify by reporting what each step showed.

## 9. Phase guide

- [x] 9.1 Create `docs/phase-3-streaming.md`, a guide for this phase only. It has two parts:
  - (a) an explanation of the implementation: the streaming flow diagram, each layer and its key classes with file paths, how SSE events become a `Flow`, cancellation, Stop and partial text, errors during a stream, and how the tests cover them;
  - (b) 10 interview questions with answers on what this phase uses, each answer tied to this project's code. Examples: SSE format and `[DONE]`; `callbackFlow` and `awaitClose`; cold flows and cancellation; `trySendBlocking` vs `trySend`; timeouts for long-lived responses; deltas and `finish_reason`; `stream_options.include_usage`; partial output and retry UX; testing streams with MockWebServer; testing flows with test dispatchers.

  Verify that every file path and class named in the guide exists, the file is not git-ignored, and the README links to it.

## Workflow follow-up

- Stop after Phase 3: explain the implementation, the Kotlin concepts (Flow, callbackFlow, cancellation, back-pressure) and the AI concepts (token streaming, deltas, finish reasons, usage, partial output), then wait for approval before Phase 4.
- Archive `phase-2-ai-chat` before or together with this change, then archive this change once it has been reviewed and approved.
