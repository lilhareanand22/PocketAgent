# PocketAgent

PocketAgent is a small native Android app for learning how to build **LLMs and AI agents** into an Android app with Kotlin and Jetpack Compose. It is an educational demo, not a production app.

It talks to the **OpenAI API** directly from the device (no custom backend) and uses **[DummyJSON](https://dummyjson.com)** as a mock business API. Five bottom-navigation tabs each teach one concept:

| Tab | Demo | Phase |
|-----|------|-------|
| Chat | Basic LLM chat, then streaming replies (server-sent events + Flow) | 2-3 |
| Agent | Function / tool calling against DummyJSON products and users | 4 |
| Structured | JSON-schema structured output parsed with kotlinx-serialization | 5 |
| Guardrails | Prompt and tool-call validation, prompt-injection handling, confirmation of sensitive actions | 6 |
| Eval Lab | Predefined evaluation cases with PASS / FAIL results | 7 |

The app is built one phase at a time. **Phase 1 (current)** sets up the project: dependencies, configuration, the package layout, the theme, the bottom navigation, and a placeholder screen for each tab.

## Setup

**Requirements:** Android Studio (recent stable), JDK 25 (the same as CI), and the Android SDK with **platform 37.1** (Compose 1.13 needs `compileSdk` 37.1; `targetSdk` is 37).

1. Clone the repository and open it in Android Studio.
2. Add your OpenAI settings to `local.properties` in the project root. Android Studio creates the file with `sdk.dir`; add the two keys below:

   ```properties
   sdk.dir=/path/to/Android/sdk
   # Required from Phase 2 on. Create a key at https://platform.openai.com/api-keys
   OPENAI_API_KEY=sk-...
   # Optional. Defaults to gpt-5-mini when not set.
   OPENAI_MODEL=gpt-5-mini
   ```

3. Build and run the `app` configuration, or from the command line:

   ```sh
   ./gradlew :app:assembleDebug
   ```

The app builds and runs without a key. Features that call OpenAI explain that the key is missing instead of crashing.

### How the key reaches the app

`app/build.gradle.kts` reads `OPENAI_API_KEY` and `OPENAI_MODEL` from `local.properties` and turns them into `BuildConfig` fields. Only `core/config/ConfigModule` reads those fields; everything else gets an `AppConfig` from Hilt. `AppConfig.toString()` prints the key only as `<present>` or `<missing>`, so logging the config never leaks it, and a Konsist rule fails the build if any other file mentions `OPENAI_API_KEY`.

`local.properties` is listed in `.gitignore`. **Never commit it, and never paste your key into source files.**

> **Security warning: this is not production-grade key security.**
> Anything compiled into `BuildConfig` ends up inside the APK, and anyone with the APK can extract it (code obfuscation does not stop this). That is acceptable only for a local learning project with your own key. A production app should never ship a provider key: the app calls **your own backend**, which holds the key, authenticates the user, and forwards requests to OpenAI with rate limits and usage controls.

## Architecture

**MVVM + Clean Architecture** in a single `:app` module, with the layers as packages under `app/src/main/java/com/example/pocketagent/`:

```
com.example.pocketagent
 +-- PocketAgentApplication   @HiltAndroidApp: Hilt's app-level container
 +-- MainActivity             @AndroidEntryPoint: shows PocketAgentApp inside PocketAgentTheme
 +-- core/
 |    +-- config/             AppConfig (key, model, base URLs) + ConfigModule (the only BuildConfig reader)
 |    +-- network/            OkHttp / Retrofit setup (Phase 2)
 |    +-- common/             shared helpers (when needed)
 +-- domain/                  pure Kotlin: models, repository interfaces, use cases, tools
 |    +-- logging/            AppLogger (interface)
 +-- data/                    implementations of domain interfaces: remote APIs, repositories
 |    +-- di/                 DataModule (Hilt bindings)
 |    +-- logging/            AndroidAppLogger (the only user of android.util.Log)
 +-- presentation/
      +-- navigation/         routes, TopLevelDestination, PocketAgentNavHost, PocketAgentApp (Scaffold + bottom bar)
      +-- components/         shared composables (PlaceholderContent)
      +-- theme/              Material 3 theme: light/dark, dynamic color on Android 12+
      +-- chat/ agent/ structuredoutput/ guardrails/ evaluation/
                              one package per tab: XxxScreen, XxxViewModel, XxxUiState
```

Dependency direction. Arrows point at what a layer may import:

```
  presentation ----> domain <---- data
        |                           |
        +--------> core <-----------+
```

### MVVM in one screen

1. `ChatViewModel` (`@HiltViewModel`) owns a private `MutableStateFlow<ChatUiState>` and exposes it read-only as `uiState: StateFlow<ChatUiState>`.
2. The stateful `ChatScreen()` gets the ViewModel with `hiltViewModel()`, collects the state with `collectAsStateWithLifecycle()`, and passes it to the stateless `ChatScreen(uiState, onInputChange)`.
3. A user action calls an ordinary ViewModel function (`onInputChange(text)`), which updates the state with `update { it.copy(...) }`.
4. Compose redraws whatever reads the changed state.

To add a feature `foo`, create `presentation/foo/` with `FooUiState` (an immutable data class), `FooViewModel` and the two `FooScreen` overloads. Add a route object to `Routes.kt` and a `composable<FooRoute>` entry to `PocketAgentNavHost`.

### Navigation

Routes are `@Serializable` objects (type-safe Navigation Compose). Tapping a tab calls `navigate(route) { popUpTo(start) { saveState = true }; launchSingleTop = true; restoreState = true }`, so:

- Back from any tab returns to Chat, and Back on Chat leaves the app.
- Tapping the current tab again does not stack a duplicate screen.
- Each tab keeps its state (its ViewModel is scoped to its back-stack entry) when you switch away and back.

### Enforced architecture rules

`app/src/test/java/com/example/pocketagent/konsist/ArchitectureRulesTest.kt` checks these rules in the unit-test stage of `verifyAll`:

| Rule | What fails it |
|------|---------------|
| Presentation does not use networking or the data layer | A `presentation` file importing `retrofit2.*`, `okhttp3.*` or `data` |
| Domain is framework-independent | A `domain` file importing `android.*`, `androidx.*`, `retrofit2.*`, `okhttp3.*`, `presentation` or `data` |
| View models live in presentation and are Hilt view models | A `*ViewModel` class outside `presentation`, or without `@HiltViewModel` |
| Only the designated logger uses android Log | Any file other than `AndroidAppLogger` importing `android.util.Log` |
| Only core config reads the OpenAI key from BuildConfig | Any file outside `core/config` mentioning `OPENAI_API_KEY` |

Every rule also fails if its filter matches nothing, so a renamed package can't silently switch a rule off.

```sh
./gradlew :app:testDebugUnitTest --tests "*ArchitectureRulesTest"
```

## Tests

| Test | What it covers |
|------|----------------|
| `core/config/AppConfigTest` | Key masking in `toString()`, missing/blank key, model, base URLs |
| `presentation/navigation/PocketAgentNavigationTest` | The bottom-navigation behavior: order, start tab, switching, reselecting, Back, state kept across tabs (launches the real `MainActivity` under Robolectric) |
| `presentation/navigation/TopLevelDestinationTest` | Tab labels and order |
| `presentation/theme/PocketAgentThemeTest` | Light/dark fallback palette follows the system setting |
| `presentation/components/PlaceholderContentTest` | Placeholder title, description and phase |
| `presentation/PlaceholderViewModelsTest` | Initial state of the five ViewModels, Chat input updates |
| `konsist/ArchitectureRulesTest` | Layer boundaries (see above) |

```sh
./gradlew :app:testDebugUnitTest
```

## Verification

Run one command before pushing:

```sh
./gradlew verifyAll
```

It runs these stages in a fixed order and stops at the first failure:

| # | Stage | Task | What it checks |
|---|-------|------|----------------|
| 1 | Formatting | `:app:ktlintCheck` | Kotlin sources and `app/*.gradle.kts` follow the ktlint official style |
| 2 | Static analysis | `:app:detekt` | No code smells, excessive complexity or likely bugs |
| 3 | Compile | `:app:assembleDebug` | The app compiles and the debug APK builds |
| 4 | Unit tests | `:app:testDebugUnitTest` | Local JVM unit tests pass |
| 5 | Android Lint | `:app:lintDebug` | Lint finds no errors (warnings are reported but don't fail the build) |

Cheap checks run first, so most mistakes fail within seconds.

It prints `Starting verifyAll...` first and `verifyAll: all verification checks passed.` last when every stage passes.

To run every stage that can still run and see all failures at once, instead of stopping at the first one:

```sh
./gradlew verifyAll --continue
```

Stages that depend on a failed stage (for example, tests after a compile error) are still skipped.

Other useful commands:

```sh
./gradlew tasks --group Verification   # list verifyAll and the other verification tasks
./gradlew verifyAll --dry-run          # show the stage order without running anything
```

Lint reports are written to `app/build/reports/lint-results-debug.html` (and `.xml`).

### Continuous integration (GitHub Actions)

`.github/workflows/verify.yml` runs `./gradlew verifyAll --continue` on every pull request and on every push to `main`, on `ubuntu-latest` with JDK 25 and the Android SDK. CI uses `--continue` so one run reports the failures of every stage. If the run fails, the ktlint, detekt, test and lint reports are attached to it as the `verify-reports` artifact (kept for 7 days). Download it from the run's summary page.

To make the check a merge requirement: GitHub → Settings → Branches → add a branch protection rule for `main` → require the status check **Verify / verify-all**.

Optional: add a repository secret `GRADLE_ENCRYPTION_KEY` and pass it to `gradle/actions/setup-gradle` as `cache-encryption-key` so CI can reuse Gradle's configuration cache between runs.

### Formatting (ktlint)

Fix most formatting problems automatically:

```sh
./gradlew :app:ktlintFormat
```

A few issues can't be auto-corrected (for example wildcard imports); ktlint names the file and line. The style is set in the root `.editorconfig` (`ktlint_code_style = ktlint_official`). Composable functions may use PascalCase names.

### Static analysis (detekt)

detekt starts from its default rules. The project's overrides live in `config/detekt/detekt.yml`. They allow PascalCase Composables and long Composable parameter lists, and ignore magic numbers in property declarations and in `presentation/theme/`. The HTML report is written to `app/build/reports/detekt/`.
