# Tasks

## 1. Housekeeping

- [x] 1.1 Switch off `main` to the user-chosen branch (`llm_integration`) and settle the uncommitted work with the user (keep, move or discard); verify with `git status` that the branch is `llm_integration` and the tree holds only the agreed changes
- [x] 1.2 Delete the leftover Greeting/Home template code and its tests (and `ExampleInstrumentedTest`); verify with a search that no `Greeting` or `Home` symbol is left and `./gradlew :app:compileDebugKotlin` succeeds

## 2. Dependencies

- [x] 2.1 Add Retrofit, OkHttp (+ logging-interceptor), the kotlinx-serialization plugin and JSON library, the Retrofit kotlinx-serialization converter, navigation-compose, hilt-navigation-compose and Material icons to `gradle/libs.versions.toml` and `app/build.gradle.kts`, using the latest mutually compatible stable versions (design D6); verify that `./gradlew :app:assembleDebug` succeeds
- [x] 2.2 Add the test dependencies MockK and MockWebServer, and bump kotlinx-coroutines (and coroutines-test) to the current stable 1.11.0; verify that `./gradlew :app:testDebugUnitTest` succeeds

## 3. Configuration

- [x] 3.1 Turn on `buildFeatures.buildConfig` and read `OPENAI_API_KEY` (default empty) and `OPENAI_MODEL` (default model) from `local.properties` into `buildConfigField`s (design D3); verify that the build succeeds both with and without the entries present
- [x] 3.2 Add `core/config/AppConfig` (key, `hasOpenAiApiKey`, model, OpenAI and DummyJSON base URLs, key-masking `toString()`) and a Hilt `ConfigModule` that provides it from BuildConfig; verify with unit tests that `toString()` never contains the key, that a blank key reports missing, and that both base URLs end in `/`
- [x] 3.3 Confirm `local.properties` is in `.gitignore` and not tracked; verify that `git check-ignore local.properties` matches and `git ls-files local.properties` prints nothing

## 4. Package layout and theme

- [x] 4.1 Move `ui/theme` to `presentation/theme` and update its imports; verify that `./gradlew :app:compileDebugKotlin` succeeds and no `ui.theme` import is left
- [x] 4.2 Review `PocketAgentTheme` so it follows the system light/dark setting, uses dynamic color on API 31+ and has fixed light and dark fallback schemes; verify with a Robolectric test (or `@Preview` checks) that the dark and light schemes are chosen to match the system setting
- [x] 4.3 Delete `presentation/mvi/MviViewModel` and anything that references it (design D1); verify that the project compiles and a search finds no `MviViewModel`

## 5. Navigation shell

- [x] 5.1 Add `@Serializable` route objects and a `TopLevelDestination` enum (Chat, Agent, Structured, Guardrails, Eval Lab, each with an icon and label string resource) in `presentation/navigation`; verify that it compiles and the enum order matches specs/app-navigation
- [x] 5.2 Add `PocketAgentApp` (Scaffold + Material 3 `NavigationBar`) and `PocketAgentNavHost` with Chat as the start destination and the save/restore-state tab navigation pattern (design D2); have `MainActivity` show `PocketAgentApp` inside `PocketAgentTheme`; verify that the app launches on Chat on an emulator or in Robolectric

## 6. Placeholder screens (plain MVVM)

- [x] 6.1 Add the shared `presentation/components/PlaceholderContent` composable (title, description, "Coming in Phase N"); verify with a Compose test that all three texts are displayed
- [x] 6.2 For each of chat, agent, structuredoutput, guardrails and evaluation, add `XxxUiState`, a `@HiltViewModel XxxViewModel` exposing `StateFlow<XxxUiState>`, a stateful and a stateless `XxxScreen` overload (design D5), and wire each into the NavHost; verify with ViewModel unit tests that each initial `uiState` holds the expected title and phase
- [x] 6.3 Give the Chat placeholder a text field kept in `ChatUiState` (to show that state survives tab switches); verify with a ViewModel test that updating the text changes `uiState`

## 7. Navigation tests

- [x] 7.1 Write Robolectric Compose tests for specs/app-navigation: five items in order, Chat selected on launch, selecting each tab shows its screen with only that item selected, and reselecting does not stack a duplicate; verify that they pass with `./gradlew :app:testDebugUnitTest`
- [x] 7.2 Write Robolectric Compose tests for Back (non-start destination returns to Chat) and state preservation (Chat text survives Chat -> Agent -> Chat); verify that they pass

## 8. Architecture rules

- [x] 8.1 Write Konsist tests for the rules in design D7 (presentation does not import retrofit2/okhttp3/data; domain does not import android/retrofit2/okhttp3/presentation; ViewModels live in presentation and are `@HiltViewModel`; only `data/logging` uses `android.util.Log`; only `core/config` reads `BuildConfig.OPENAI_API_KEY`); verify that they pass, and that each rule fails when a temporary violation is added

## 9. Documentation and full verification

- [x] 9.1 Write the README sections: project purpose, setup (JDK/SDK, `local.properties` with `OPENAI_API_KEY` and `OPENAI_MODEL`), the warning that BuildConfig is not production-grade key security (use a backend proxy in production), the package layout from design D4, and the phase roadmap; verify that following the setup section on a clean checkout builds the app
- [x] 9.2 Run `./gradlew verifyAll` (ktlint, detekt, assemble, unit tests, lint) and fix any findings; verify that it ends with "verifyAll: all verification checks passed."

## Workflow follow-up

- Stop after Phase 1: explain the implementation, the Kotlin concepts (StateFlow, Hilt ViewModels, type-safe navigation, BuildConfig) and how the shell prepares for the AI phases, then wait for approval before starting Phase 2.
- Archive the change once it has been reviewed and approved.
