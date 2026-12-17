# Design

## Context

See proposal.md for why. The relevant current state:

- **OpenAI client.** `AIRepositoryImpl` sends `ChatCompletionRequest` through Retrofit's `OpenAiApi` (one-shot) and `OpenAiStreamingClient` (SSE). `MessageDto` has only `role` and nullable `content`. The shared `Json` uses `ignoreUnknownKeys = true` and `explicitNulls = false`. It does **not** set `encodeDefaults`, so properties left at their default value are not written.
- **Domain chat types.** `ChatMessage(role, content)` with `ChatRole { SYSTEM, USER, ASSISTANT }`. `AiError` is the sealed error set, and `OpenAiErrorMapper` maps every throwable to it.
- **Network stack.** `NetworkModule` builds a base `OkHttpClient` and derives the `@OpenAi` client (auth plus debug logging) from it. `AppConfig.dummyJsonBaseUrl` is already `https://dummyjson.com/`, and a comment in `NetworkModule` already expects a DummyJSON client in Phase 4.
- **Agent tab.** It is a placeholder (`AgentScreen`, `AgentUiState`, `AgentViewModel`).
- **Chat UI.** The missing-key banner and error card are private composables in `ChatScreen.kt`. `AiError.messageRes()` is in `presentation/chat/AiErrorMessages.kt`.
- **Konsist rules:**
  - domain imports nothing from Android, Retrofit, OkHttp, data or presentation;
  - presentation does not import data or networking;
  - Retrofit and OkHttp only in `data` and `core.network`.
- **DummyJSON, checked against the live API:**
  - `GET products/search?q=&limit=&select=` returns `{products:[…], total, skip, limit}`, and `{products:[], total:0}` when nothing matches;
  - `GET users/{id}?select=` returns the selected fields plus `id`, with nested objects such as `company` kept whole;
  - an unknown id gives HTTP 404 with `{"message":"User with id '999' not found"}`.
- **User decisions:**
  - 2 tools;
  - collapsible step cards;
  - one-shot (no streaming) on the Agent tab;
  - at most 5 model requests per question.

## Goals / Non-Goals

**Goals:**
- Make the agent loop explicit enough to read: one place where "ask, run tools, ask again" happens, in plain JVM-testable domain code.
- Adding a tool later means writing one class and one Hilt binding. The loop, the request and the UI do not change.
- Keep tool results small and free of DummyJSON's fake sensitive fields.

**Non-Goals:**
- Write or side-effecting tools, and confirmation before running a tool. Those come in Phase 6 (Guardrails).
- Running tool calls in parallel. They run one after another, in the order requested.
- Streaming, also for tool-call deltas.
- Persisting the agent conversation, and sharing it with the Chat tab.
- Structured output (`response_format`), which is Phase 5.

## Decisions

### D1. Tool wire format: optional DTO fields, no change to existing bodies
New DTOs in `ChatCompletionDtos.kt`:

- **Tool definition:** `ToolDto(type, function: FunctionDefinitionDto(name, description, parameters: JsonObject, strict))`.
- **Tool call:** `ToolCallDto(id, type, function: FunctionCallDto(name, arguments: String))`.

New optional fields, all defaulting to null:

- `ChatCompletionRequest.tools: List<ToolDto>?`;
- `MessageDto.toolCalls` (`tool_calls`) and `MessageDto.toolCallId` (`tool_call_id`).

Because of `explicitNulls = false`, the Chat request bodies serialize exactly as before, and Phase 2's `OpenAiApiTest` proves it.

- `type` is a **required constructor parameter with no default**. With `encodeDefaults = false`, `val type: String = "function"` would silently be left out of the JSON, and OpenAI would reject the request. A test asserts `"type":"function"` is in the body.
- `arguments` stays a `String`. OpenAI sends it as JSON *text*, and it may be invalid JSON. Parsing it is the registry's job (D4), so a bad value becomes a tool error, not a deserialization failure of the whole reply.
- `strict: true` is sent with each schema. The schemas already meet strict mode's rules: every property is required, and `additionalProperties: false`. Strict mode makes valid arguments far more likely, but validation (D5) stays, because the spec requires invalid arguments to be handled.

**`reasoning_effort: "none"` on agent requests.** This was found during the manual check (task 8.1). The configured reasoning model answered the first agent request with 400 "Function tools with reasoning_effort are not supported for gpt-6-luna in /v1/chat/completions. To use function tools, use /v1/responses or set reasoning_effort to 'none'." So `ChatCompletionRequest` gets an optional `reasoning_effort`, and only `completeWithTools` sets it to `none`. Chat leaves it out, so its requests and replies are unchanged.

- *Trade-off:* the agent's model does no hidden reasoning. It picks tools from their descriptions and answers from the results, which the manual check showed is enough for these two tools.
- *Alternative:* the Responses API (`/v1/responses`), which allows tools with reasoning. Rejected for this phase: it is a different request and response format and would mean a second client, which is too large for a phase about the loop itself. It is a candidate for a later phase.

*Alternative:* a separate request DTO for agent calls. Rejected: it duplicates `model`, `messages` and `max_completion_tokens` for no gain.

### D2. Domain agent model, separate from `ChatMessage`
A new file `domain/model/AgentModels.kt` holds:

- `AgentMessage`, a sealed interface: `System(text)`, `User(text)`, `Assistant(text: String?, toolCalls: List<ToolCall>)` and `ToolResult(callId, content)`;
- `ToolCall(id, name, arguments: String)`;
- `ToolDefinition(name, description, parameters: JsonObject)`;
- `ToolOutcome`, a sealed interface:
  - `Success(content: String, summary: String)`, where `content` is the JSON text sent to the model;
  - `Failure(kind: ToolErrorKind, message: String)`, with `ToolErrorKind { UNKNOWN_TOOL, INVALID_ARGUMENTS, NOT_FOUND, UNAVAILABLE }`;
- `ToolStep(call, outcome)`;
- `AgentEvent`: `Thinking`, `ToolStarted(call)`, `ToolFinished(step)`, `Answered(text)`, `Failed(failure)`;
- `AgentFailure`: `Provider(AiError)` or `StepLimitReached(maxRequests)`.

*Why not extend `ChatMessage`?* A tool-result message has a call id and no role choice, and an assistant message may have no text. Forcing those into `ChatMessage` would make every Chat path handle cases it can never see. A separate sealed type lets the compiler check the agent's cases and leaves Chat untouched.

*Why not add `StepLimitReached` to `AiError`?* `AiError` means "the provider call failed" (spec `ai-error-handling`), and Chat's exhaustive `when` would have to handle a case Chat cannot produce. `AgentFailure` wraps `AiError` instead.

`kotlinx.serialization.json.JsonObject` is used in the domain for schemas and parsed arguments. It is pure Kotlin, and the Konsist domain rule allows it.

### D3. Repository: one more provider call
`AIRepository.completeWithTools(messages: List<AgentMessage>, tools: List<ToolDefinition>): AiResult<AgentMessage.Assistant>`:

- the same missing-key short-circuit, `CancellationException` rethrow and `OpenAiErrorMapper` as `complete()`;
- it maps `AgentMessage` to `MessageDto` (`ToolResult` becomes role `tool` with `tool_call_id`, and `Assistant` carries `tool_calls`), and the reply back again;
- a reply with neither text nor tool calls is `InvalidResponse`, as in Chat.

It lives on `AIRepository` because it is the same provider, key and error mapping. The agent loop is not in the repository: the repository translates and the use case decides (D6).

### D4. Tool contract and registry
In `domain/agent`:

- `interface AgentTool { val definition: ToolDefinition; suspend fun run(arguments: JsonObject): ToolOutcome }`.
- `ToolRegistry @Inject constructor(tools: Set<@JvmSuppressWildcards AgentTool>)` exposes `definitions`, sorted by name so the request is stable, and `suspend fun run(call: ToolCall): ToolOutcome`. `run`:
  1. finds the tool by name, or returns `UNKNOWN_TOOL`;
  2. parses `call.arguments` into a `JsonObject`, or returns `INVALID_ARGUMENTS`;
  3. calls the tool;
  4. catches any unexpected exception as `UNAVAILABLE`, after rethrowing `CancellationException`.

  So no tool can crash a run.
- The tools themselves live in `data/tools` because they need `DummyJsonApi`. They are bound with `@Binds @IntoSet` in a new `data/di/ToolModule`.
  - *Adding a tool* means one class plus one binding.
  - *Alternative:* a hand-written `when(name)` in the use case. Rejected: every new tool would have to edit the loop.
- What the model receives for a failure is the JSON text `{"error":"<kind>","message":"<message>"}`, built by the use case from `ToolOutcome.Failure`.

### D5. The two tools
- **`SearchProductsTool`** (`search_products`):
  - schema `{query: string}`, required, `additionalProperties: false`;
  - a blank or missing `query` gives `INVALID_ARGUMENTS`;
  - calls `searchProducts(q, limit = 5, select = "title,price,category,brand,rating,stock")`;
  - returns `{"total":N,"products":[…]}` and the summary "Found N products" (or "No products found"), where N is the count shown, with the total if larger.
- **`GetUserTool`** (`get_user`):
  - schema `{id: integer}`;
  - accepts only a JSON number that is a whole number ≥ 1, so `"5"`, `5.5` and `0` give `INVALID_ARGUMENTS`;
  - calls `getUser(id, select = "firstName,lastName,age,email,company")`, then maps to a result DTO with `company.name` and `company.title` only, which drops the company address that `select` would keep;
  - summary: "User <first> <last>".
- **Failure mapping** (shared helper `dummyJsonFailure(throwable)` in `data/tools`):
  - `HttpException` 404 → `NOT_FOUND` ("User 999 was not found.");
  - other HTTP, `IOException` (including timeouts) and `SerializationException` → `UNAVAILABLE`.
- **Sensitive fields.** `select` keeps the response small, and mapping into our own result DTOs is the real guarantee: a field we do not model cannot be sent to the model. A test feeds a full DummyJSON user, password and SSN included, and checks the result.
- Summaries are short English strings produced by the tool. They describe tool output (like the JSON itself), so they are not string resources. The UI's own labels (failed, running, step limit) are resources.

### D6. The loop: `RunAgentUseCase`
`operator fun invoke(history: List<AgentMessage>): Flow<AgentEvent>`, a cold `flow {}`:

```
messages = [System(AgentPrompts.SYSTEM)] + history          // history ends with the new User question
repeat up to MAX_MODEL_REQUESTS (5):
    emit(Thinking)
    reply = repository.completeWithTools(messages, registry.definitions)
    Failure        → emit(Failed(Provider(error))); return
    no tool calls  → emit(Answered(reply.text)); return
    messages += reply
    for call in reply.toolCalls:            // in order, one at a time
        emit(ToolStarted(call))
        outcome = registry.run(call)
        emit(ToolFinished(ToolStep(call, outcome)))
        messages += ToolResult(call.id, outcome.toModelContent())
emit(Failed(StepLimitReached(5)))   // reached only when the 5th reply still asked for tools
```

- The tool calls of the 5th reply are not run. The check is "is this the last allowed request?", made before running tools, so no tool runs whose result could never be sent.
- `AgentPrompts.SYSTEM` (domain, next to `ChatPrompts`) says to use the tools for product and user facts, never to invent ids or prices, and to say so when a tool fails.
- A blank or non-user last message emits `Failed(Provider(InvalidResponse))` without a request, as `conversationFor` does in Chat.
- *Why a Flow and not a suspend function returning the final answer?* The spec requires live progress (the running tool, and cards before the answer). Events let the ViewModel draw each step as it happens, and cancelling the collector (Clear) cancels the pending Retrofit call or tool.

### D7. DummyJSON networking
In `NetworkFactory.kt`, `createDummyJsonOkHttpClient(baseClient, loggingInterceptor?)` is the base client plus debug logging, with **no** auth interceptor.

In `NetworkModule`:

- the `@DummyJson` client, logging with tag `DummyJSON-HTTP`;
- the `@DummyJson` Retrofit, using `appConfig.dummyJsonBaseUrl`;
- `DummyJsonApi`.

It shares the connection pool and the 60 s / 90 s timeouts. A `NetworkFactoryTest` case asserts that a DummyJSON request carries no `Authorization` header.

### D8. Presentation
- **`AgentUiState`:**
  - `turns: List<AgentTurn>`, where `AgentTurn(question, steps: List<ToolStep>, answer: String?)`;
  - `input`;
  - `progress: AgentProgress?`, which is `Thinking` or `RunningTool(name)`; non-null means a run is in progress;
  - `failure: AgentFailure?` and `isConfigured`;
  - derived `canSend` and `history`. `history` holds the answered turns' question and answer, plus the last question, and no tool messages (spec "Follow-up questions").
- **`AgentViewModel`** injects `RunAgentUseCase` and `IsAiConfiguredUseCase`, and keeps one `runJob`:
  - `send`;
  - `retry`, which clears the last turn's steps and reruns, and is allowed when the failure is retryable: everything except `MissingApiKey` and `InvalidApiKey`;
  - `dismissError`;
  - `clear`, which cancels `runJob` and empties the state.
  - Events are folded into the last turn.
- **Shared composables.** `AiError.messageRes()`, `MissingKeyBanner` and `ErrorCard` move to `presentation/components` so Chat and Agent share them. This is a move with no behavior change, and Chat's tests prove it.
- **`AgentScreen`** (stateless, like Chat):
  - top bar with Clear;
  - a `LazyColumn` of turns: question bubble, then `ToolStepCard`s, then the answer bubble;
  - a progress row ("Thinking…" / "Running get_user…");
  - the error card, which for `StepLimitReached` uses its own string;
  - an input row.
- **`ToolStepCard`** shows a tool icon, the name and the summary, and is red-tinted with "Failed" for `Failure`. Tapping toggles the arguments (pretty-printed JSON) and the error message. The expanded state is UI-only (`rememberSaveable` keyed by call id): it is view state, not conversation state.

### D9. Konsist
New rule: classes implementing `AgentTool` live in `$ROOT.data.tools` and have names ending in `Tool`. The existing rules already keep `RunAgentUseCase` and `ToolRegistry` free of Retrofit and Android.

## Risks / Trade-offs

- **[Credit]** A question can make up to 5 requests, and every request resends the growing message list. → The 5-request limit, small tool results (`limit = 5`, `select`), and dropping earlier tool messages from follow-ups.
- **[Model ignores the tools or invents data]** → The system prompt tells it to use the tools; the step cards make it visible when it did not. Phase 7 (Eval Lab) will measure this.
- **[Strict mode unsupported by the configured model]** OpenAI would answer 400, which shows as "invalid response" with the provider's message. → Remove `strict` (one line); validation in D5 still protects the tools. The manual check (task 8) catches this.
- **[Prompt injection through tool results]** DummyJSON text such as product descriptions is untrusted input that the model reads. → Descriptions are not selected; the tools are read-only, so a hijacked model can only read sample data. Proper handling is Phase 6.
- **[Moving shared composables]** could break Chat. → A pure move; Chat's Robolectric tests run unchanged.
- **[Reasoning tokens]** `max_completion_tokens = 4096` applies per request, not per run. → Accepted; the step limit bounds the total.

## Migration Plan

Nothing to migrate: the change adds a tab's behavior and optional request fields. To roll back, revert the change; Chat does not depend on it.
