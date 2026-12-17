# Tasks

## 1. Domain agent model and tool contract

- [x] 1.1 Add `AgentModels.kt` (`AgentMessage`, `ToolCall`, `ToolDefinition`, `ToolOutcome`, `ToolErrorKind`, `ToolStep`, `AgentEvent`, `AgentFailure`) and `AgentPrompts.SYSTEM` in `domain/model`, and the `AgentTool` interface in `domain/agent` (design D2, D4). Verify that it compiles and the Konsist "domain is framework-independent" rule passes.
- [x] 1.2 Add `ToolRegistry`: definitions sorted by name; `run(call)` returns `UNKNOWN_TOOL` for an unregistered name, `INVALID_ARGUMENTS` for arguments that are not a JSON object, the tool's outcome otherwise, `UNAVAILABLE` for an unexpected exception, and rethrows `CancellationException` (design D4). Verify with plain JVM tests using fake tools for each of those cases.

## 2. OpenAI tool wire format

- [x] 2.1 Add `ToolDto`, `FunctionDefinitionDto`, `ToolCallDto` and `FunctionCallDto`, and the optional `tools`, `tool_calls` and `tool_call_id` fields (design D1). Verify that:
  - Phase 2's `OpenAiApiTest` and Phase 3's streaming body tests still pass unchanged;
  - a new test shows a tool request body contains `"type":"function"`, the parameters schema and `"strict":true`;
  - a tool-result message serializes as role `tool` with `tool_call_id`;
  - a sample `finish_reason: "tool_calls"` reply with two calls parses, with `arguments` kept as text.
- [x] 2.2 Add `AIRepository.completeWithTools` and implement it in `AIRepositoryImpl`: `AgentMessage` ↔ DTO mapping, the missing-key short-circuit, error mapping, and a reply with no text and no calls as `InvalidResponse` (design D3). Verify with MockWebServer tests:
  - a text reply;
  - a two-call reply;
  - the outgoing body for a history with an assistant tool-call message and two tool results;
  - one error kind from `ai-error-handling` (401);
  - a MockK test that a blank key makes no request.

## 3. DummyJSON networking and tools

- [x] 3.1 Add `createDummyJsonOkHttpClient`, the `@DummyJson` qualifier, client, Retrofit and `DummyJsonApi` (`searchProducts`, `getUser`) with their DTOs (design D7). Verify with:
  - a `NetworkFactoryTest` case that a DummyJSON request has no `Authorization` header;
  - MockWebServer tests that the request paths and query parameters (`q`, `limit=5`, `select`) are as designed, and that the recorded sample responses parse.
- [x] 3.2 Add `SearchProductsTool`, `GetUserTool`, the shared `dummyJsonFailure` mapping and `data/di/ToolModule` (`@Binds @IntoSet`) (design D5). Verify with MockWebServer tests:
  - a search with matches (at most 5, total kept, summary);
  - no matches (empty list, total 0, "No products found");
  - a blank query and the invalid ids `0`, `"5"`, `5.5` and `{}`, each with no request made;
  - a user found, with a full DummyJSON user body containing `password`, `ssn`, `bank`, `ip`, `macAddress` and `token`, whose result has none of them and only `company.name` and `company.title`;
  - 404 → `NOT_FOUND` naming the id;
  - 500 and a dropped connection → `UNAVAILABLE`.
- [x] 3.3 Add the Konsist rule that `AgentTool` implementations live in `data.tools` and end in `Tool` (design D9). Verify that the rule passes, and that it would fail by temporarily naming a tool class without the suffix, then reverting.

## 4. Agent loop

- [x] 4.1 Add `RunAgentUseCase` (design D6). Verify with JVM tests using a fake repository and fake tools:
  - a text-only answer (Thinking, Answered);
  - one tool call then an answer (event order, and the second request contains the assistant tool-call message and the result with the call's id);
  - two calls in one reply, run in order;
  - a chained call;
  - an answer on the 5th request;
  - tool calls on the 5th reply → `StepLimitReached`, no tool run, exactly 5 requests;
  - an unknown tool and a tool failure, each sent to the model as `{"error",…}` while the run continues;
  - a provider failure on the 2nd request after one step;
  - a non-user last message → `Failed` with no request;
  - the system message comes first and the tool definitions are sent each round.

## 5. Agent ViewModel

- [x] 5.1 Replace the placeholder `AgentUiState` and `AgentViewModel` with the turn-based state and `send`, `retry`, `dismissError` and `clear` (design D8). Update `PlaceholderViewModelsTest` so it no longer expects Agent to be a placeholder. Verify with ViewModel tests using a fake use case:
  - the input is cleared on send, and blank input is ignored;
  - steps are added as they finish and progress shows the running tool;
  - the answer ends the run;
  - a follow-up's history has earlier questions and answers but no tool messages;
  - a provider failure keeps the steps and shows the error;
  - Retry removes the steps, keeps one question and reruns, and is not offered for a missing or invalid key;
  - `StepLimitReached` is shown and can be retried;
  - Clear during a run empties the state, which stays empty;
  - a missing key shows the banner state.

## 6. Agent UI

- [x] 6.1 Move `AiError.messageRes()`, `MissingKeyBanner` and `ErrorCard` to `presentation/components` with no behavior change (design D8). Verify that every existing `ChatScreenTest` passes unchanged.
- [x] 6.2 Build the stateless `AgentScreen`: turns with question, step cards and answer; the progress row; the error card with the step-limit message; the missing-key banner; the input row with Send disabled while running; Clear. Build `ToolStepCard` (collapsed name plus summary, expanded arguments and error, failed style). Add the new string resources. Verify with Robolectric Compose tests for each of those states, including expanding a card to show its arguments.
- [x] 6.3 Verify that the navigation tests still pass, and add one showing that the Agent screen's state (its typed question) survives switching to Chat and back. A run with real step cards needs the network, and the app has no Hilt test setup to fake it, so task 8.1 checks on the emulator that step cards survive a tab switch.

## 7. Documentation and verification

- [x] 7.1 Add a README "AI Agent" section and update the Konsist and tests tables. The section covers:
  - the tool-calling wire format (`tools`, `tool_calls`, `finish_reason: "tool_calls"`, `tool` messages with `tool_call_id`);
  - the loop and its 5-request limit;
  - how tool errors are returned to the model;
  - the two tools and what they leave out;
  - the step cards;
  - the DummyJSON client without auth.

  Update `docs/roadmap.md` (Phase 4 in progress, and clear the stale "not committed yet" housekeeping line). Verify that each statement matches the code.
- [x] 7.2 Write `docs/phase-4-agent-tools.md`: an implementation walkthrough plus 10 interview questions with answers. Verify that every file and class it names exists.
- [x] 7.3 Run `./gradlew verifyAll`. Verify that it ends with "verifyAll: all verification checks passed."

## 8. Manual check (needs the user's OK: uses real API credit)

- [x] 8.1 With the user's approval, run the app on `emulator-5554` against the real API and check:
  1. "What can you do?" is answered with no step cards;
  2. "Find me a laptop under $1000" shows a `search_products` card whose expanded arguments contain a query, and the answer uses its results;
  3. "Who is user 5 and where do they work?" shows a `get_user` card and names Emma Miller;
  4. "Tell me about user 999" shows a failed card and an answer that says the user was not found;
  5. a follow-up "How old are they?" after step 3 is answered, and after switching to Chat and back the answers and step cards are still shown;
  6. Clear during a run leaves the conversation empty;
  7. debug logcat shows `tools` in the OpenAI request, the `DummyJSON-HTTP` request without an `Authorization` header, and no API key.

  Verify by reporting what each step showed.

## Workflow follow-up

- After review, archive `phase-4-agent-tools` and sync its specs to `openspec/specs/`.
