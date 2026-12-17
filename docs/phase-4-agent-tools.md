# Phase 4: An agent that calls tools

This guide covers Phase 4 only: the Agent tab becomes an **agent**. The model can ask the app to run two Kotlin functions, `search_products` and `get_user`, which fetch data from DummyJSON. It reads their results and then answers. Part A explains the implementation; Part B has 10 interview questions with answers tied to this code.

Source paths below start at `app/src/main/java/com/example/pocketagent/` (written `main/…`) and tests at `app/src/test/java/com/example/pocketagent/` (written `test/…`).

---

## Part A: How it works

### What makes it an "agent"

A chat model can only produce text. Tool calling adds one capability: the model may reply "please run `get_user` with `{"id":5}`" instead of answering. The app runs that function, sends the result back as a new message, and asks again. Repeating that until the model answers in text is the **agent loop**.

The split of responsibilities is the important part:

- **The model** decides *which* tool to call and *with what arguments*, based only on each tool's name, description and JSON Schema.
- **The app** decides *whether to continue*. It validates the arguments, runs the tools, decides what a failure looks like, and stops after 5 requests.

### The flow through the layers

```
AgentScreen ──send()──> AgentViewModel                                   presentation
                           │ history: earlier questions + final answers + new question
                           v
                    RunAgentUseCase (the loop, a cold Flow<AgentEvent>)  domain
                           │                       │
                           │ completeWithTools     │ ToolRegistry.run(call)
                           v                       v
                    AIRepositoryImpl          AgentTool (Set from Hilt @IntoSet)   data
                    AgentMessageMapping       SearchProductsTool, GetUserTool
                           │                       │
                           v                       v
                    api.openai.com            dummyjson.com (no Authorization header)
```

The loop emits events that the ViewModel folds into the last turn:

```
Thinking → ToolStarted(get_user) → ToolFinished(step) → Thinking → Answered("Emma Miller is 31 ...")
```

### The wire format

The request is a normal one-shot Chat Completions request plus `tools` (`main/data/remote/openai/ChatCompletionDtos.kt`: `ToolDto`, `FunctionDefinitionDto`):

```json
{"model": "...", "max_completion_tokens": 4096,
 "messages": [{"role": "system", "content": "You are PocketAgent, ..."},
              {"role": "user", "content": "Who is user 5?"}],
 "tools": [{"type": "function", "function": {"name": "get_user", "description": "...",
            "parameters": {"type": "object", "properties": {"id": {"type": "integer"}},
                           "required": ["id"], "additionalProperties": false},
            "strict": true}}, ...]}
```

A reply that asks for a tool (`ToolCallDto`, `FunctionCallDto`):

```json
{"finish_reason": "tool_calls",
 "message": {"role": "assistant", "content": null,
             "tool_calls": [{"id": "call_1", "type": "function",
                             "function": {"name": "get_user", "arguments": "{\"id\":5}"}}]}}
```

The next request contains everything so far, plus the assistant's tool-call message (unchanged) and one result per call:

```json
{"role": "tool", "tool_call_id": "call_1", "content": "{\"id\":5,\"firstName\":\"Emma\",...}"}
```

Three details matter:

1. **`arguments` is a string.** It is JSON text the model wrote, and it may be invalid, so `ToolCall.arguments` stays a `String` and the registry parses it. A bad value becomes a tool error, not a failure to parse the whole reply.
2. **`type` has no default value.** The shared `Json` (`main/core/network/NetworkFactory.kt`, `createJson`) does not encode defaults. With `val type: String = "function"`, the field would silently disappear from the body. `ToolCallingDtoTest` checks it is sent. The same trap hit the search result: `ProductSearchResponseDto` has defaults, so an empty search encoded as `{}`. That is why `SearchProductsTool` sends its own `SearchProductsResult`, which has no defaults.
3. **Agent requests turn reasoning off.** The emulator check against the real API failed at first with HTTP 400: "Function tools with reasoning_effort are not supported for gpt-6-luna in /v1/chat/completions … set reasoning_effort to 'none'". So `completeWithTools` sends `"reasoning_effort": "none"` (`AIRepositoryImpl.TOOL_REASONING_EFFORT`), and `AIRepositoryImplToolsTest` checks it. Chat doesn't send it. The alternative was the Responses API, which allows tools with reasoning but uses a different request format.
4. **Chat's requests did not change.** All new fields are nullable and default to null, and `explicitNulls = false` leaves them out. `OpenAiApiTest` and `ToolCallingDtoTest` ("a request without tools has no tool fields") prove it.

### The layers and their key classes

| Layer | File | Role |
|-------|------|------|
| domain | `main/domain/model/AgentModels.kt` | `AgentMessage` (System, User, Assistant with tool calls, ToolResult), `ToolCall`, `ToolDefinition`, `ToolOutcome`, `ToolErrorKind`, `ToolStep`, `AgentEvent`, `AgentFailure` |
| domain | `main/domain/model/AgentPrompts.kt` | The agent's system prompt: use the tools, never invent ids or prices |
| domain | `main/domain/agent/AgentTool.kt` | The tool contract: a `definition` and `suspend fun run(arguments: JsonObject): ToolOutcome` |
| domain | `main/domain/agent/ToolRegistry.kt` | All tools from Hilt, sorted definitions, and `run(call)`, which never throws |
| domain | `main/domain/usecase/RunAgentUseCase.kt` | The loop, the 5-request limit, `toModelContent()` for tool errors |
| domain | `main/domain/repository/AIRepository.kt` | `completeWithTools(messages, tools)` |
| data | `main/data/repository/AgentMessageMapping.kt` | `AgentMessage` ↔ `MessageDto`, `ToolDefinition` → `ToolDto` (with `strict = true`), reply → `AgentMessage.Assistant` |
| data | `main/data/repository/AIRepositoryImpl.kt` | `completeWithTools`: missing-key short-circuit, `OpenAiErrorMapper` |
| data | `main/data/remote/dummyjson/DummyJsonApi.kt`, `DummyJsonDtos.kt` | `products/search` and `users/{id}` with `select` |
| data | `main/data/tools/SearchProductsTool.kt`, `GetUserTool.kt`, `DummyJsonFailures.kt` | The tools, validation, 404 / unavailable mapping, the shared schema builder |
| data | `main/data/di/ToolModule.kt` | `@Binds @IntoSet` for each tool |
| core | `main/core/network/NetworkFactory.kt`, `NetworkModule.kt` | `createDummyJsonOkHttpClient` (no auth), `@DummyJson` client, Retrofit, `DummyJsonApi` |
| presentation | `main/presentation/agent/AgentUiState.kt`, `AgentViewModel.kt` | Turns, progress, failure, `history`; `send`, `retry`, `dismissError`, `clear` |
| presentation | `main/presentation/agent/AgentScreen.kt`, `ToolStepCard.kt` | The screen and the collapsible step card |
| presentation | `main/presentation/components/AiCards.kt`, `AiErrorMessages.kt` | Missing-key banner and error cards, moved here from Chat so both tabs share them |

### The loop in detail

`RunAgentUseCase.invoke(history)` first checks that the history ends with a non-blank question. If not, it returns `Failed` without any request. Otherwise it prepends the system message and runs:

```kotlin
repeat(MAX_MODEL_REQUESTS) { index ->
    emit(AgentEvent.Thinking)
    val reply = when (val result = repository.completeWithTools(messages.toList(), registry.definitions)) {
        is AiResult.Failure -> return emit(AgentEvent.Failed(AgentFailure.Provider(result.error)))
        is AiResult.Success -> result.value
    }
    if (reply.toolCalls.isEmpty()) return emit(AgentEvent.Answered(reply.text.orEmpty()))
    if (index == MAX_MODEL_REQUESTS - 1) return@repeat      // last request: don't run tools
    messages += reply
    for (call in reply.toolCalls) { ToolStarted → registry.run(call) → ToolFinished → ToolResult message }
}
emit(AgentEvent.Failed(AgentFailure.StepLimitReached(MAX_MODEL_REQUESTS)))
```

- **The limit counts model requests, not tool calls.** One reply may ask for several tools; they run one after another, in order.
- **On the 5th reply the tools are not run.** Their results could never be sent to the model, so running them would only spend a DummyJSON request for nothing.
- **`messages.toList()`** sends a snapshot, because the list keeps growing after the request. Without it, a test that captures the argument would see the later messages too.

### Tool errors are data, provider errors end the run

`ToolRegistry.run` turns every tool problem into a `ToolOutcome.Failure`:

| Problem | Kind | What the model reads |
|---------|------|----------------------|
| Name not registered (`delete_user`) | `UNKNOWN_TOOL` | `{"error":"unknown_tool","message":"There is no tool named 'delete_user'."}` |
| Arguments are not a JSON object | `INVALID_ARGUMENTS` | `{"error":"invalid_arguments",...}` |
| `query` blank, or `id` not a whole number ≥ 1 (checked by the tool) | `INVALID_ARGUMENTS` | `"A positive integer 'id' is required."` |
| DummyJSON 404 | `NOT_FOUND` | `"User 999 was not found."` |
| DummyJSON 5xx, offline, timeout, unreadable body | `UNAVAILABLE` | `"The data service is unavailable right now."` |
| An unexpected exception (a bug) | `UNAVAILABLE` | `"The tool 'x' failed unexpectedly."` |

The run continues, so the model can say "there is no user 999" or retry with other arguments. Only a failure of the **OpenAI** request (`AiError`) ends the run; it shows the same messages and Retry rules as Chat.

`CancellationException` is rethrown everywhere (`ToolRegistry.run`, `AIRepositoryImpl`, and it is never caught in `dummyJsonCall`), so **Clear** really stops a run.

### Keeping secrets and noise away from the model

- **No key to DummyJSON.** `createDummyJsonOkHttpClient` adds no auth interceptor. `NetworkFactoryTest` and `DummyJsonApiTest` check the request has no `Authorization` header.
- **No sensitive fields.** DummyJSON's sample users include `password`, `ssn`, `bank`, `ip`, `macAddress` and `token`. `UserDto` and `CompanyDto` model only the public profile, so those fields are dropped when the response is parsed. `DummyJsonToolsTest` feeds a full user body and checks the result. `select` only makes the response smaller: for nested objects it keeps the whole `company`, including the address.
- **Small results.** At most 5 products, a fixed field list, and no product descriptions. Descriptions would cost tokens and are untrusted text the model would read (prompt injection is Phase 6).

### The ViewModel and the screen

`AgentUiState` holds `turns: List<AgentTurn(question, steps, answer)>`, `input`, `progress` (`Thinking` or `RunningTool(name)`), `failure` and `isConfigured`. `AgentViewModel` collects the use case's flow and folds each event into the last turn (`AgentUiState.on(event)`):

| Event | State change |
|-------|--------------|
| `Thinking` | progress = Thinking |
| `ToolStarted(call)` | progress = RunningTool(call.name) |
| `ToolFinished(step)` | the last turn's steps + step: the card appears now, before the answer |
| `Answered(text)` | the last turn's answer = text, progress = null |
| `Failed(failure)` | failure shown, progress = null, steps stay |

- `history` contains only questions and answers. Retry clears the last turn's steps and runs it again; it is not offered for a missing or invalid key.
- `ToolStepCard` keeps its expanded state in `rememberSaveable(call.id)`. It is view state, not conversation state, so it does not belong in the ViewModel.

### How the tests cover it

| Test | What it proves |
|------|----------------|
| `test/data/remote/openai/ToolCallingDtoTest` | `"type":"function"` is sent, the schema and `strict` are sent, Chat bodies have no tool fields, `tool` messages carry `tool_call_id`, two-call replies parse |
| `test/data/repository/AIRepositoryImplToolsTest` | The real Retrofit stack against MockWebServer: text and tool-call replies, the replayed tool-call and tool-result messages, 401 |
| `test/data/remote/dummyjson/DummyJsonApiTest` | Paths, query parameters, no `Authorization`, recorded bodies parse |
| `test/data/tools/DummyJsonToolsTest` | Each tool's result and summary, validation with no request, sensitive fields gone, 404, 500, a dropped connection |
| `test/domain/agent/ToolRegistryTest` | Unknown tools, invalid JSON, exceptions as failures, cancellation rethrown |
| `test/domain/usecase/RunAgentUseCaseTest` | The loop with a MockK repository and `FakeTool`s, including exactly 5 requests at the limit |
| `test/presentation/agent/AgentViewModelTest` | Live progress with fake flows and virtual time, history, Retry, Clear |
| `test/presentation/agent/AgentScreenTest` | The stateless screen under Robolectric: cards, expansion, failures, progress, banner |
| `test/konsist/ArchitectureRulesTest` | The new rule: every `AgentTool` lives in `data.tools` and ends in `Tool` |

---

## Part B: Interview questions

### 1. What is function (tool) calling, and who actually runs the function?

The app describes functions to the model in the request (`tools`: name, description, JSON Schema). The model can then reply with `tool_calls` instead of text: a function name and arguments as JSON text. **The model never runs anything.** The app parses the arguments, runs its own code (here a DummyJSON request), and sends the result back as a `tool` message linked by `tool_call_id`. The model uses that result in its next reply. In this app, `RunAgentUseCase` and `ToolRegistry` are the part that "runs the function".

### 2. What is an agent loop, and why does it need a limit?

It is "ask the model; if it asks for tools, run them, add the results, ask again; stop when it answers". A model can keep asking for tools: it may be confused, the results may not help, or it may be repeating the same call. Each round resends the whole growing conversation, so cost grows quickly. `RunAgentUseCase.MAX_MODEL_REQUESTS = 5` bounds the cost and the waiting time. Reaching it is a typed failure (`AgentFailure.StepLimitReached`) with its own message, not a crash or a silent stop.

### 3. Why are tool arguments a string, and how do you handle bad arguments?

The API sends `function.arguments` as JSON *text* generated by the model, and nothing guarantees it is valid. Modelling it as a `String` means one bad call cannot make the whole reply unparseable. Validation happens in two places:

- `ToolRegistry.parseArguments`: is it a JSON object at all?
- each tool: is `query` a non-blank string, is `id` a whole number ≥ 1?

Bad input is a `ToolOutcome.Failure(INVALID_ARGUMENTS)` sent back to the model, which usually corrects itself on the next round. `strict: true` makes bad arguments rare, but code that trusts model output without checking it is a bug waiting to happen.

### 4. Why send tool errors back to the model instead of failing the run?

Because the model can do something useful with them. "User 999 was not found" lets it answer honestly. An invalid-arguments error lets it retry with valid ones. "Data service unavailable" lets it tell the user to try later. Failing the run would throw that away and show a generic error. Failures of the **OpenAI** request itself are different: there is no model to tell, so they end the run with the same `AiError` handling as Chat.

### 5. How do you add a new tool, and what keeps that easy?

Write a class in `data/tools` that implements `AgentTool` (a `ToolDefinition` plus `run`), and add one `@Binds @IntoSet` function to `ToolModule`. Hilt collects every binding into `Set<AgentTool>`, which `ToolRegistry` receives, so the loop, the request building and the UI need no change. A Konsist rule keeps every tool in `data.tools` with a `Tool` suffix, so the list of what the model can run is always in one place. The alternative, a `when (name)` inside the loop, would force an edit to the loop for every new tool.

### 6. Why does the agent have its own message type instead of reusing `ChatMessage`?

An agent conversation has messages Chat never has: an assistant message that may have no text but has tool calls, and a tool result tied to a call id. Squeezing those into `ChatMessage(role, content)` would mean nullable fields and impossible combinations that every Chat path would have to handle. A separate sealed `AgentMessage` lets the compiler check that the mapper (`AgentMessage.toDto()`) handles each case, and Chat stays untouched. The same reasoning keeps `StepLimitReached` out of `AiError`. It goes in `AgentFailure`, which wraps `AiError`, because Chat can never produce it.

### 7. What did the `encodeDefaults` trap teach you?

kotlinx-serialization, by default, does **not** write properties that still hold their default value. The project's `Json` has `explicitNulls = false` on purpose, so optional fields disappear from Chat requests. But this means `val type: String = "function"` is never sent, and OpenAI rejects the tool. So `type` is a required constructor parameter. The same thing turned an empty search result (`total = 0`, `products = []`, both defaults) into `{}`. A test caught it, and the tool now encodes `SearchProductsResult`, which has no defaults. The lesson: in JSON you *send*, make the fields that must always be present non-default, and test the encoded body.

### 8. How do you keep sensitive or useless data from reaching the model?

Tool results go into the model's context, which costs tokens and may be logged or misused. So:

- **Parse into your own narrow types.** `UserDto` models only the public profile, so DummyJSON's sample password, SSN and bank card are dropped during parsing. A test proves it with a full user body.
- **Ask for less.** `select` and `limit = 5` shrink the response.
- **Leave out free text you don't need.** Product descriptions are untrusted input that could carry instructions (prompt injection).

Separately, the DummyJSON client has no auth interceptor, so the OpenAI key is never sent to another host.

### 9. How does the UI show what the agent is doing while it works?

The loop is a `Flow<AgentEvent>`, not a suspend function that returns only the answer. The ViewModel folds each event into state as it arrives:

- `ToolStarted` sets "Running get_user…";
- `ToolFinished` adds a step card immediately;
- `Answered` adds the answer and ends the progress state.

Because the flow is cold and collected in `viewModelScope`, **Clear** cancels the collecting coroutine. That cancels the pending Retrofit call or tool, and no late event updates the cleared screen. A suspend function would have shown nothing until the very end, and the step cards are the point of this tab.

### 10. How do you test an agent without calling OpenAI?

Test each layer with the cheapest fake that still checks something real:

- **Wire format:** MockWebServer with recorded OpenAI and DummyJSON bodies and the app's own factory functions (`AIRepositoryImplToolsTest`, `DummyJsonToolsTest`), asserting the exact JSON sent.
- **The loop:** plain JVM tests with a MockK `AIRepository` that returns scripted replies (`returnsMany`) and `FakeTool`s that record their arguments (`RunAgentUseCaseTest`). These check event order, the messages sent each round, and exactly 5 requests at the limit.
- **The ViewModel:** fake flows with `delay`s and virtual time.
- **The screen:** Robolectric on the stateless composable.

Only the final emulator check uses the real API, because what the model *chooses* to do can't be unit-tested. Phase 7 (Eval Lab) will measure that. This phase also showed why that check matters: every unit test passed, and the real API still rejected the first request because of `reasoning_effort` (see "The wire format").
