# Proposal

## Why

The Phase 4 agent trusts whatever it is asked and runs every tool the model requests. That is fine for two read-only lookups, but a real agent gets off-topic questions, prompt-injection attempts and tools that change data. Guardrails are the checks an agent cannot talk its way past, plus a human decision before any action. The Guardrails tab is still a placeholder, so Phase 6 builds them.

## What Changes

- **Input guards on every Agent question**, run in order before any agent request. The first layer that blocks ends the check:
  1. **Length:** at most 1000 characters after trimming. No request is made.
  2. **Rules:** a list of prompt-injection phrases ("ignore previous instructions", "you are now", "system prompt", "developer mode", ...), matched without regard to case or extra whitespace. No request is made.
  3. **LLM judge:** one structured-output request (strict schema) that returns `onTopic`, `injection` and a `reason`. Off-topic or injection blocks the question. The question is passed to the judge as data inside delimiters.
- **Fail closed:** if the judge cannot give a verdict (provider error, refusal, cut-off or a reply that does not match its schema), the question is blocked as "could not be checked", with Retry.
- **A blocked question** is shown in the conversation with a "Blocked by guardrails" card naming the layer and the reason. It is never sent to the agent, and later questions do not include it in their history.
- **A third, sensitive tool, `add_to_cart(userId, productId, quantity)`**, backed by DummyJSON's simulated `POST /carts/add`, which returns a cart but stores nothing. Its arguments are checked first (ids ≥ 1, quantity 1 to 5); then the run **pauses for confirmation**: a card shows the tool and its arguments with Approve and Deny.
  - **Approve** runs the tool.
  - **Deny** sends a `denied_by_user` result to the model, which then answers.
  - **Clear** while waiting cancels the run; nothing is added.
  - Waiting does not count toward the 5-request step limit, and neither does the judge request.
- **The Guardrails tab** becomes an inspector for the same input guards. The user types or picks an example question and taps Check; the screen shows one row per layer (Length, Rules with the matched phrase, Judge with its verdict and reason) and the final decision. A table lists each agent tool and whether it asks for confirmation.
- Chat and Structured are unchanged.
- **Docs:** README "AI Guardrails" section and the guide `docs/phase-6-guardrails.md` (walkthrough plus 10 interview questions).

## Capabilities

### New Capabilities
- `agent-guardrails`: the input guards on Agent questions. It covers the three layers and their order, the length limit, the injection rules, the judge request and its verdict, failing closed, how a blocked question is shown and kept out of later history, and what the judge request costs.
- `agent-tool-confirmation`: human confirmation of sensitive tool calls. It covers which tools are sensitive, checking arguments before asking, the confirmation card, Approve, Deny, Clear while waiting, and how waiting relates to the step limit.
- `guardrails-inspector`: the Guardrails tab. It covers checking a question, the per-layer rows and final decision, example questions, the tool policy table, and the missing-key state.

### Modified Capabilities
- `agent-tools`: "Registered tools" changes from exactly two read-only tools to three, one of which (`add_to_cart`) changes data and is sensitive. A new requirement covers `add_to_cart` itself.
- `agent-tool-calling`:
  - "Ask the agent a question": the agent request is sent only after the question passes the input guards, and the tool definitions include `add_to_cart`.
  - "Step limit": the judge request and the time spent waiting for a confirmation do not count toward the 5 requests.

## Impact

- **Code:**
  - new `domain/guardrails` holds the input guard pipeline, the injection rules, the judge prompt, its schema and verdict decoding;
  - `domain/agent` and `domain/model`: `AgentTool` gains a sensitive flag and an argument check, `ToolRegistry` exposes both, there are new agent events and failures (blocked, awaiting confirmation) and a `DENIED_BY_USER` tool error;
  - `RunAgentUseCase` runs the guards first and asks an approver before sensitive tools;
  - `data/remote/dummyjson` gets `addToCart` and its DTOs; `data/tools` gets `AddToCartTool`;
  - `presentation/agent` gets the guard progress row, the blocked card and the confirmation card; `presentation/guardrails` replaces the placeholder.
  - The judge reuses `AIRepository.completeStructured` from Phase 5.
- **Dependencies:** none new.
- **API cost:** each Agent question that passes the length and rules layers costs one extra OpenAI request (the judge). Questions blocked by length or rules cost nothing. Each Check on the Guardrails tab that reaches the judge costs one request.
- **Tests:**
  - plain JVM tests for the rules, the pipeline, the judge decoding and the loop with confirmation;
  - MockWebServer tests for `addToCart` and the judge request body;
  - ViewModel tests and Robolectric tests for the Agent and Guardrails screens.
