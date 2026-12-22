# Proposal

## Why

PocketAgent is an educational app that will demonstrate LLM chat, streaming, tool calling, structured output, guardrails and evaluation. Every later phase needs the same foundation: the right dependencies, a clean package layout, a safe way to configure the OpenAI key and model, and a five-tab shell to put each demo in. The repo today is only an empty Hilt-enabled activity with leftover template code, so this foundation has to exist before Phase 2 can start.

## What Changes

- Add every library the project will need to the version catalog: Retrofit, OkHttp (plus logging interceptor), kotlinx-serialization (plugin and Retrofit converter), Navigation Compose, hilt-navigation-compose, Material icons, MockK and MockWebServer. Bump kotlinx-coroutines to a current stable version.
- Turn on BuildConfig and read `OPENAI_API_KEY` and `OPENAI_MODEL` from `local.properties`, with safe defaults when they are missing. Expose them through an `AppConfig` in `core/config`. Nothing in this phase calls the network.
- Create the package layout `core/`, `data/`, `domain/` and `presentation/` from the project brief. Move `ui/theme` into `presentation/theme`.
- Add a Material 3 theme with light and dark modes and dynamic color where supported.
- Add a type-safe Navigation Compose host with a five-item bottom `NavigationBar`: Chat, Agent, Structured, Guardrails, Eval Lab.
- Add five placeholder screens, each with a `@HiltViewModel` that exposes `StateFlow<XxxUiState>` (plain MVVM).
- **BREAKING (internal):** Remove the `MviViewModel` base class and the leftover Greeting/Home template code.
- Restore Konsist tests, rewritten for the new layout, so layer boundaries are enforced (for example, no Retrofit imports in `presentation`).
- Add a README stub covering setup, the `local.properties` keys, and a clear note that BuildConfig is not production-grade key security.

## Capabilities

### New Capabilities
- `app-navigation`: the app shell, meaning the five bottom-navigation destinations, how they switch, keeping each tab's state, and the light/dark theme.
- `app-configuration`: how the OpenAI API key, the model name and the base URLs reach the app at build time, and the rules that keep the key out of source control, logs and UI.

### Modified Capabilities
- None (no specs exist yet).

## Impact

- **Build:** `gradle/libs.versions.toml`, `app/build.gradle.kts` (new plugins, dependencies, `buildConfig = true`, `buildConfigField`s).
- **Code:** `MainActivity`, the new `presentation/navigation` and `presentation/<feature>` packages, `core/config`. The `presentation/mvi` and `ui/theme` packages are removed or moved.
- **Tests:** a new Robolectric Compose navigation test and new Konsist rule tests. `./gradlew verifyAll` must still pass.
- **Docs:** `README.md`.
- **Out of scope:** any OpenAI or DummyJSON call, chat or agent logic, streaming, structured output, guardrails and evaluation (Phases 2-8).
