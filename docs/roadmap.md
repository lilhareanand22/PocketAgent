# PocketAgent Roadmap

PocketAgent is an educational native Android app (Kotlin, Jetpack Compose, MVVM + Clean Architecture, Hilt) for learning how to build **LLMs and AI agents** into a mobile app. It calls the **OpenAI API** directly from the device (no backend) and uses **[DummyJSON](https://dummyjson.com)** as a mock business API. Each of the five bottom-navigation tabs teaches one concept.

## Phases

| Phase | Tab | What it covers | Status |
|-------|-----|----------------|--------|
| 0 | – | Verification pipeline: one `./gradlew verifyAll` command (ktlint → detekt → assemble → unit tests → Android Lint) and GitHub Actions CI | Done |
| 1 | all | Foundation: dependencies, `AppConfig` with the key from `local.properties`, package layout, theme, five-tab navigation, placeholder screens, Konsist layer rules | Done (change archived as `2026-12-22-phase-1-foundation`; specs `app-configuration`, `app-navigation`) |
| 2 | Chat | Basic LLM chat with the Chat Completions API: message roles, resent history, typed errors with Retry, missing-key banner, Clear, redacted debug logging | Done (change archived as `2026-12-16-phase-2-ai-chat`; specs `ai-chat`, `ai-error-handling`); guide: [phase-2-ai-chat.md](phase-2-ai-chat.md) |
| 3 | Chat | Streaming replies with server-sent events (`okhttp-sse`) and a Kotlin `Flow`: streaming/one-shot toggle, Stop that keeps the partial reply, retry after an interruption | Done (change archived as `2026-12-16-phase-3-streaming`; spec `ai-chat-streaming`); guide: [phase-3-streaming.md](phase-3-streaming.md) |
| 4 | Agent | Function / tool calling: the model calls two registered Kotlin tools (`search_products`, `get_user`) that fetch from DummyJSON; at most 5 model requests per question; collapsible step cards | Done (change archived as `2026-12-22-phase-4-agent-tools`; specs `agent-tool-calling`, `agent-tools`); guide: [phase-4-agent-tools.md](phase-4-agent-tools.md) |
| 5 | Structured | Structured output: support-ticket triage decoded into a `TicketTriage` data class with kotlinx-serialization; a Prompt only / JSON mode / Strict schema toggle; on-device decoding that shows schema mismatches, refusals and cut-off replies; a hand-written JSON Schema kept in step with the data class by a test | Done (change archived as `2026-12-22-phase-5-structured-output`; spec `structured-output`); guide: [phase-5-structured-output.md](phase-5-structured-output.md) |
| 6 | Guardrails | Input guards on every Agent question: a 1000-character limit, injection-phrase rules and an LLM judge (strict structured output) for topic and injection, failing closed; a sensitive `add_to_cart` tool that runs only after Approve; a Guardrails inspector that shows each layer's verdict | Done (change archived as `2026-12-22-phase-6-guardrails`; specs `agent-guardrails`, `agent-tool-confirmation`, `guardrails-inspector`); guide: [phase-6-guardrails.md](phase-6-guardrails.md) |
| 7 | Eval Lab | A guardrails evaluation: 10 labeled questions run through the Agent's input guards, judge-decided cases 3 times, a strict pass rule, and a summary that separates missed attacks from false alarms; Run suite and Stop with live progress; the last placeholder removed | Done (change archived as `2026-12-23-phase-7-eval-lab`; spec `eval-lab`); guide: [phase-7-eval-lab.md](phase-7-eval-lab.md) |
| 8 | – | README rewrite: project description, architecture, a table of the Agent, Structured, Guardrails and Eval Lab demos with their best use cases, and 10 cross-topic interview questions with use cases and examples | Done (docs only, no OpenSpec change) |
| 9 | – | To be defined | – |

## How each phase is delivered

1. Plan it as an OpenSpec change (proposal, specs, design, tasks) and review it.
2. Implement one task group at a time, explain it, and wait for review before the next group.
3. After each code change, run `./gradlew verifyAll`. If it fails, report the failure and wait for confirmation before fixing anything.
4. Update the README and write a phase guide `docs/phase-N-<name>.md`: an implementation walkthrough plus 10 interview questions with answers.
5. With approval (it uses real API credit), check the phase on an emulator against the real API.
6. Review, archive the change, then start the next phase.

All work happens on the current branch; no extra feature branches are created.

## Open housekeeping

- None. Phases 1–7 are archived and their specs are in `openspec/specs/`.
