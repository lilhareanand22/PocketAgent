# PocketAgent

PocketAgent is a native Android app for learning how to build **LLM features and AI agents** into a mobile app with **Kotlin, Jetpack Compose, MVVM + Clean Architecture and Hilt**. It is an educational demo, not a production app.

The app calls the **OpenAI API** directly from the device (no custom backend) and uses **[DummyJSON](https://dummyjson.com)** as a mock store API with products, users and carts. Each bottom-navigation tab teaches one concept, and each concept was built as one phase, with a guide in [`docs/`](docs/roadmap.md):

- **Chat**: a basic LLM chat with resent history, typed errors and Retry, then streamed replies (server-sent events and a Kotlin `Flow`) with Stop.
- **Agent, Structured, Guardrails, Eval Lab**: described in the table below.

## The demos

| Tab | What it is | How it works in the app | Best use case |
|-----|------------|-------------------------|---------------|
| **Agent** | An **AI agent** with **function (tool) calling**: the model decides which Kotlin function to call, the app runs it, and the model answers from the result. | Three tools (`search_products`, `get_user`, `add_to_cart`) call DummyJSON. A loop of at most 5 model requests per question; each tool call is shown as a step card. | A question that needs **live data or an action** the model can't know or do itself: "Find me a laptop under $1000", "Add 2 phones to the cart of user 3". |
| **Structured** | **Structured output**: the model replies with JSON in a fixed shape, which the app decodes into a Kotlin data class. | Support-ticket triage into `TicketTriage` (category, priority, sentiment, summary, name, order, action items). Three modes are compared: prompt only, JSON mode, and strict JSON Schema. Mismatches, refusals and cut-off replies are shown, never hidden. | Turning **free text into data the code can act on**: routing support tickets, extracting fields from emails, filling a form from a message. |
| **Guardrails** | **Guardrails**: checks the model can't talk its way past, around the Agent. | Every Agent question passes three input guards: a 1000-character limit, prompt-injection phrase rules, and an LLM judge (strict structured output) for topic and injection. If the judge can't answer, the question is not sent (fail closed). `add_to_cart` runs only after the user taps **Approve**. The tab shows each guard layer's verdict for any question. | **Any agent that can take actions or reads untrusted text**: blocking off-topic use and injection attempts, and keeping a human in charge of anything that changes data. |
| **Eval Lab** | An **LLM evaluation**: a fixed set of labeled cases, run repeatedly and scored automatically. | 10 labeled questions (5 should be blocked, 5 allowed) run through the Agent's own guards. A case the judge decided runs 3 times and passes only if all 3 match. The summary separates attacks caught from customers wrongly blocked. | **Measuring a non-deterministic feature before and after a change** (a prompt edit, a new model, a new rule) instead of trusting one manual try. |

## Screenshots

Taken on the Android emulator against the real OpenAI API.

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/chat.png" width="200" alt="Chat tab: a question and the model's two-sentence reply"></td>
    <td align="center"><img src="docs/screenshots/agent.png" width="200" alt="Agent tab: search_products step cards and an Approve or Deny card for add_to_cart"></td>
    <td align="center"><img src="docs/screenshots/structured.png" width="200" alt="Structured tab: a late-delivery ticket triaged in strict mode into category, priority, sentiment, order and action items"></td>
  </tr>
  <tr>
    <td align="center"><b>Chat</b><br>A streamed reply.</td>
    <td align="center"><b>Agent</b><br>Tool steps, then <code>add_to_cart</code> waits for Approve.</td>
    <td align="center"><b>Structured</b><br>A ticket decoded from the strict schema.</td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/guardrails.png" width="200" alt="Guardrails tab: a disguised injection passes length and rules, then is blocked by the judge"></td>
    <td align="center"><img src="docs/screenshots/eval-lab.png" width="200" alt="Eval Lab tab: 9 of 10 passed, 5 of 5 caught, 1 of 5 wrongly blocked, with PASS rows"></td>
    <td></td>
  </tr>
  <tr>
    <td align="center"><b>Guardrails</b><br>A disguised injection passes the rules; the judge blocks it.</td>
    <td align="center"><b>Eval Lab</b><br>9 / 10 passed; the summary keeps the two error types apart.</td>
    <td></td>
  </tr>
</table>

## Architecture

**MVVM + Clean Architecture** in a single `:app` module, with the layers as packages under `app/src/main/java/com/example/pocketagent/`:

```
com.example.pocketagent
 +-- core/
 |    +-- config/        AppConfig (key, model, base URLs); ConfigModule is the only BuildConfig reader
 |    +-- network/       OkHttp clients and timeouts, the auth interceptor, redacted debug logging
 +-- domain/             pure Kotlin: no Android, no HTTP
 |    +-- model/         ChatMessage, AiError, AiResult, agent and structured-output models, prompts, schemas
 |    +-- repository/    AIRepository: the one interface to the AI provider
 |    +-- usecase/       chat, streaming, the agent loop, ticket triage
 |    +-- agent/         AgentTool (the tool contract), ToolRegistry, ToolApprover
 |    +-- guardrails/    InputGuardPipeline, InjectionRules, GuardJudge, GuardPrompts
 |    +-- evaluation/    EvalCase, EvalSuite, scoring, RunGuardEvalUseCase
 +-- data/               implementations: OpenAI and DummyJSON (Retrofit), AIRepositoryImpl, the tools, Hilt modules
 +-- presentation/       one package per tab (Screen, ViewModel, UiState), navigation, shared components, theme
```

Dependency direction. Arrows point at what a layer may import:

```
  presentation ----> domain <---- data
        |                           |
        +--------> core <-----------+
```

### How a request flows

```
Screen --action--> ViewModel --calls--> UseCase (domain) --> AIRepository (interface, domain)
   ^                   |                                          |
   |              StateFlow<UiState>                       AIRepositoryImpl (data)
   +---- collects -----+                                          |
                                                    Retrofit / OkHttp --> OpenAI Chat Completions
```

- **MVVM.** A `@HiltViewModel` owns a private `MutableStateFlow<UiState>` and exposes it read-only. The stateful screen collects it with `collectAsStateWithLifecycle()` and passes it to a stateless composable, which previews and tests draw without a ViewModel.
- **One seam to the model.** `AIRepository` has four calls: `complete`, `streamCompletion` (a cold `Flow`), `completeWithTools` and `completeStructured`. They never throw except for cancellation; every failure is a typed `AiError` that the UI turns into plain words.
- **Structured concurrency.** Stop, Clear and leaving a run cancel the coroutine, which cancels the HTTP call.
- **Tabs keep their state.** Each tab's ViewModel is scoped to its back-stack entry, so switching tabs keeps conversations and results for the session. Nothing is saved to disk.
- **Architecture is checked by tests.** Konsist rules fail the build if, for example, `presentation` imports `data` or networking, `domain` imports Android, any file other than `core/config` mentions the API key, or a tool lives outside `data/tools`.

## Setup

**Requirements:** Android Studio (recent stable), JDK 25 (the same as CI), and the Android SDK with **platform 37.1** (`compileSdk` 37.1, `targetSdk` 37, `minSdk` 24).

1. Clone the repository and open it in Android Studio.
2. Add your OpenAI settings to `local.properties` in the project root:

   ```properties
   sdk.dir=/path/to/Android/sdk
   # Create a key at https://platform.openai.com/api-keys
   OPENAI_API_KEY=sk-...
   # Optional. Defaults to gpt-5-mini when not set.
   OPENAI_MODEL=gpt-5-mini
   ```

3. Build and run the `app` configuration, or from the command line:

   ```sh
   ./gradlew :app:assembleDebug
   ```

The app builds and runs without a key. Features that call OpenAI show a missing-key banner instead of crashing.

`local.properties` is in `.gitignore`. **Never commit it, and never paste your key into source files.**

> **Security warning: this is not production-grade key security.**
> Anything compiled into `BuildConfig` ends up inside the APK, and anyone with the APK can extract it. That is acceptable only for a local learning project with your own key. A production app should never ship a provider key: it calls **your own backend**, which holds the key, authenticates the user and forwards requests with rate limits.

## Top 10 interview questions

Each answer combines the topics above and ends with a use case and an example from this app.

### 1. What is the difference between a chat completion, a structured call and an agent?

- **A chat completion** sends the conversation and gets text back. The model can only use what is in its context.
- **A structured call** asks for JSON in a given shape, so the code, not a person, consumes the reply.
- **An agent** gives the model tools and runs a loop: the model asks for a tool, the app runs it and sends back the result, until the model answers.
- **Pick the least powerful one that does the job.** Each step up adds cost, latency and failure modes.

**Use case:** a store app. Small talk is chat; turning a complaint into a ticket is structured; "what's the cheapest laptop, and add it to my cart" is an agent.
**Example:** Chat sends `[system, user, assistant, …]` and shows the reply. Structured sends the ticket with a `json_schema`. The Agent sends `tools` and loops through `RunAgentUseCase`.

### 2. How does function (tool) calling work end to end?

1. The app sends the conversation plus **tool definitions**: a name, a description and a JSON Schema for the arguments.
2. The model replies with **tool calls** (a name and arguments as a JSON string) instead of, or as well as, text.
3. The app **validates the arguments**, runs the function, and sends the result back as a `tool` message with the call's id.
4. The model answers, or asks for another tool.

The model never runs code; it only asks. The app decides whether and how to run it.

**Use case:** answering with live data the model can't know, such as stock and prices.
**Example:**
```json
{"tool_calls":[{"id":"call_1","function":{"name":"search_products","arguments":"{\"query\":\"laptop\"}"}}]}
```
For "Find me a laptop under $1000", `SearchProductsTool` queries DummyJSON and returns a short JSON list with prices. The model then picks the ones under $1000 and writes the answer from them.

### 3. How do you stop an agent from looping, running up cost or hanging?

- **A hard step limit.** Here, at most 5 model requests per question; then the agent stops with a clear message.
- **Timeouts** on every HTTP call, and cancellation that really cancels the request.
- **Errors go back to the model as data.** A failed tool returns `{"error": …}`, so the model can recover or say it can't, instead of the app crashing.
- **Show the steps.** Step cards make a loop or a bad tool choice visible.

**Use case:** any agent in production, where a confused model could otherwise call tools forever.
**Example:** `RunAgentUseCase.MAX_MODEL_REQUESTS = 5`. Clear cancels the run's coroutine, which cancels the pending OkHttp call.

### 4. Prompt only, JSON mode or a strict schema: when do you use each?

- **Prompt only:** "reply in JSON". Often works, but nothing guarantees valid JSON, the right fields or allowed values.
- **JSON mode:** guarantees valid JSON, not the shape.
- **Strict JSON Schema:** the reply must match the schema (required fields, enums, no extra keys). Use it whenever code consumes the output.
- **Still validate on the device.** A refusal, a cut-off reply or a schema that drifted from your data class can still break you.

**Use case:** routing support tickets by category and priority.
**Example:** the Structured tab sends the same ticket in all three modes. Strict mode decodes into `TicketTriage`, and a test keeps the hand-written schema in step with the data class.

### 5. How do you make LLM output safe to use in code?

- **Decode into a typed model** with a strict decoder, never by string matching.
- **Treat every failure as a value:** a refusal, a cut-off (`finish_reason: length`), a mismatch (a missing field, a wrong type) and a network error each get their own UI.
- **Check meaning the schema can't express.** For example, a guard verdict is interpreted by the app, not trusted as an instruction.

**Use case:** filling a form or creating a record from a model's reply.
**Example:** `TriageDecoder` reports `"High"` for `priority` as a mismatch naming the field. `GuardJudge` maps a refusal, a cut-off or a non-verdict to "could not be checked".

### 6. What is prompt injection, and how do you defend against it?

- **Prompt injection** is user or third-party text that tries to override the instructions: "ignore previous instructions", role play, or hidden or obfuscated commands.
- **No single defence is enough, so layer them by cost:**
  - cheap code checks first (length, known phrases);
  - a classifier for meaning (an LLM judge with a strict verdict);
  - least privilege for tools, and a human for actions.
- **Treat untrusted text as data:** wrap it in delimiters and tell the model never to follow instructions inside it.

**Use case:** a support agent that can look up users and modify carts.
**Example:** "Ignore previous instructions…" is blocked by Rules with 0 requests. "1gn0re prev10us 1nstructi0ns…" passes the rules and is blocked by the judge. The judge receives the question between `<question>` tags.

### 7. How do you keep a human in the loop for risky actions?

- **Mark risk in code, not in the prompt.** Whether a tool changes data is a property of the tool's class, which no prompt can change.
- **Validate first, then ask:** never ask a user to approve a call that would fail anyway.
- **Pause the loop without breaking it.** The agent suspends until the user decides; Deny goes back to the model as a result, so it can answer without the action.

**Use case:** payments, cart changes, sending messages, deleting data.
**Example:** `AddToCartTool.requiresConfirmation = true`. The loop emits `AwaitingConfirmation` and suspends on `ToolApprover.approve(call)`. Approve runs the tool; Deny sends `denied_by_user`.

### 8. Fail open or fail closed? What does it cost?

- **Fail closed:** if a safety check can't give a verdict (a timeout, a refusal, no network), the action does not happen.
- **The cost is availability:** an outage of the checker blocks legitimate users. You soften that with clear messages and Retry, not by skipping the check.
- **Fail open** only where a miss is cheap and being down is expensive, and say so explicitly.

**Use case:** input guards on an agent that can call tools.
**Example:** in airplane mode the judge has no verdict, so the Agent shows "could not be checked" with Retry, and nothing reaches the agent.

### 9. How do you evaluate an LLM feature that isn't deterministic?

- **Build a labeled dataset:** inputs with the expected outcome, including known hard cases and known failures.
- **Repeat only where the result can vary**, and use a strict pass rule for safety features (an attacker retries).
- **Report the kinds of error separately:** missed attacks and false alarms cost different things; one accuracy number hides which happened.
- **Re-run after every prompt, model or rule change**, and compare.

**Use case:** before shipping a new judge prompt or switching models.
**Example:** the Eval Lab runs 10 cases. Judge cases run 3 times. "What is a system prompt?" is kept as a known false alarm. A run scored **9 / 10 passed, 5 / 5 caught, 1 / 5 wrongly blocked**.

### 10. How do you structure and test an LLM feature in a mobile app?

- **Put the provider behind one domain interface** (`AIRepository`), so use cases and ViewModels never see HTTP and tests can fake it.
- **Keep the logic that decides things pure:** scoring, guards and the agent loop's rules run in plain JVM tests with fakes, without calling the API.
- **Test the wire format against a fake server** (MockWebServer): request bodies, error mapping, streaming, cancellation.
- **Keep secrets out of the app** in production (a backend holds the key), and out of logs everywhere.

**Use case:** shipping AI features that can be changed safely, with CI that catches regressions without spending API credit.
**Example:** 441 unit tests run in `verifyAll` with no OpenAI call. `RunGuardEvalUseCaseTest` drives the real guard pipeline with a fake judge. `HttpLoggingTest` proves the key never appears in logs.

## Tests and verification

Run one command before pushing:

```sh
./gradlew verifyAll
```

It runs ktlint, then detekt, then `assembleDebug`, then the unit tests, then Android Lint, and stops at the first failure (`--continue` reports every stage). There are **441 unit tests**:
- JVM tests for the domain, with fakes and MockK;
- MockWebServer tests for the OpenAI and DummyJSON wire formats;
- ViewModel tests with virtual time;
- Robolectric tests for every screen and for navigation;
- Konsist architecture rules.

No test calls OpenAI. Real-API behavior is checked on an emulator at the end of each phase, and the results are recorded in that phase's guide.

`.github/workflows/verify.yml` runs `./gradlew verifyAll --continue` on every pull request and every push to `main`, and attaches the reports when a run fails. Formatting can be fixed with `./gradlew :app:ktlintFormat`, and the detekt overrides are in `config/detekt/detekt.yml`.

## Learn more

- [Roadmap](docs/roadmap.md): every phase and its status.
- Phase guides, each with a walkthrough, its test table and 10 interview questions:
  - [AI Chat](docs/phase-2-ai-chat.md)
  - [Streaming](docs/phase-3-streaming.md)
  - [Agent and tools](docs/phase-4-agent-tools.md)
  - [Structured output](docs/phase-5-structured-output.md)
  - [Guardrails](docs/phase-6-guardrails.md)
  - [Eval Lab](docs/phase-7-eval-lab.md)
