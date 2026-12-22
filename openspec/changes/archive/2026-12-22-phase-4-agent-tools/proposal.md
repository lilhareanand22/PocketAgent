# Proposal

## Why

Phases 2 and 3 taught how to send a conversation to a model and read its reply. An *agent* goes one step further: the model decides that it needs data it does not have, asks the app to run a function, reads the result and only then answers. Function (tool) calling is the core mechanism behind every LLM agent, and the Agent tab is still a placeholder, so Phase 4 builds it.

## What Changes

- The Agent tab becomes a working screen. The user asks a question; the model may call registered Kotlin tools; the app runs them, sends the results back, and shows the final answer.
- Two read-only tools are backed by DummyJSON:
  - `search_products(query)`: searches the product catalog;
  - `get_user(id)`: fetches one user's public profile.
- An agent loop in the domain layer: request → tool calls → tool results → request again, until the model answers in text. One question may use at most **5 model requests**. Past that the run stops with a "step limit reached" error, so a model stuck in a loop cannot use up credit.
- Under each answer, collapsible step cards show what the agent did: the tool name, the JSON arguments the model chose, and a short summary of the result. While the agent runs, the current step is shown live.
- A failing tool (unknown tool name, invalid arguments, DummyJSON 404, network failure) does not end the run. The error is sent back to the model as the tool result, so the model can recover or explain. OpenAI failures end the run and use the same typed errors, messages and Retry as Chat.
- Every round is a one-shot request; the Agent tab does not stream. Chat is unchanged.
- A DummyJSON networking stack: its own OkHttp client (no OpenAI key), Retrofit and API interface. Requests use DummyJSON's `select` and `limit` parameters, which keeps tool results small and leaves out DummyJSON's fake personal fields (password, SSN, bank card).
- Follow-up questions in the same session see earlier questions and final answers, but not earlier tool messages.
- Docs: README "AI Agent" section and the guide `docs/phase-4-agent-tools.md` (walkthrough plus 10 interview questions).

## Capabilities

### New Capabilities
- `agent-tool-calling`: the Agent conversation. It covers sending a question with the tool definitions, running requested tools and returning their results, the step limit, how tool and provider failures are handled, the step cards, follow-up context, Clear, Retry and the missing-key state.
- `agent-tools`: the registered tools. It covers each tool's name, description, parameter schema, which DummyJSON request it makes, what its result contains and leaves out, and how invalid arguments and remote failures are reported.

### Modified Capabilities
- None. Chat and its streaming are unchanged. The `ai-error-handling` error kinds and messages are reused as they are; the Agent screen's use of them is specified in `agent-tool-calling`.

## Impact

- **Code:**
  - `data/remote/openai` gets tool DTOs (`tools`, `tool_calls`, `tool` role, `tool_call_id`) and keeps the existing request bodies unchanged;
  - new `data/remote/dummyjson` (API and DTOs) and `data/tools` (tool implementations);
  - `AIRepository` gets a tool-aware call;
  - `domain/model` and `domain/agent` get the agent types, the tool contract, the registry and the loop use case;
  - `presentation/agent` replaces the placeholder;
  - `core/network` gets a `@DummyJson` client and Retrofit.
- **Dependencies:** none new. Retrofit, OkHttp, kotlinx-serialization and Hilt (including `@IntoSet` multibinding) are already present.
- **API cost:** each question costs 1 to 5 OpenAI requests instead of 1. DummyJSON is free and needs no key.
- **Tests:**
  - MockWebServer tests for the tool wire format and the DummyJSON API;
  - plain JVM tests for the loop, the registry and argument validation;
  - ViewModel tests;
  - Robolectric Compose tests for the Agent screen;
  - a new Konsist rule for where tools live.
