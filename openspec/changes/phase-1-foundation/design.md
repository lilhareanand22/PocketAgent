# Design

## Context

The app is a single module (`com.example.pocketagent`) on AGP 9.5.3, Kotlin 2.2.10, Compose BOM 2026.02.01 and SDK 37, with Hilt + KSP already working. `PocketAgentApplication` (`@HiltAndroidApp`), `MainActivity` (`@AndroidEntryPoint`, empty `Surface`), the `AppLogger` contract with `AndroidAppLogger`, and a `verifyAll` Gradle pipeline (ktlint, detekt, assemble, unit tests, lint) are already in place. Remaining from earlier work: an `MviViewModel` base class, a `ui/theme` package, and a `konsist` test dependency whose tests were deleted. See proposal.md for motivation.

## Goals / Non-Goals

**Goals:**
- After this phase, the later phases only add files inside their feature package plus DI bindings. They do not touch the build setup again.
- Layer boundaries are enforced by tests, not only by convention.
- The code is simple enough that each file reads as a teaching example.

**Non-Goals:**
- No Retrofit services, OkHttp clients or DI network modules yet. Phase 2 adds them to `core/network`.
- No real feature state in the ViewModels beyond what the placeholders need.
- No instrumented (device) tests. Robolectric covers this phase.

## Decisions

### D1. Plain MVVM, no MVI base class
Each screen has an `XxxViewModel` (`@HiltViewModel`) that exposes `val uiState: StateFlow<XxxUiState>` (a private `MutableStateFlow` plus `asStateFlow()`) and public functions for user actions. `MviViewModel` is deleted.
- *Why:* this matches the project brief (`ChatViewModel` and `ChatUiState`) and is easier to read when the interesting code is the AI layer.
- *Alternative:* keep MVI (`onIntent` plus an effect channel). Rejected by the user. One-off events in later phases (for example the confirmation dialog in Phase 6) will be modeled as state fields such as `pendingConfirmation`.

### D2. Type-safe Navigation Compose
Use Navigation Compose 2.9.x with `@Serializable` route objects (`ChatRoute`, `AgentRoute`, ...) and a `TopLevelDestination` enum that holds the route, icon and label. Tab switching uses the standard pattern `navigate(route) { popUpTo(startDestination) { saveState = true }; launchSingleTop = true; restoreState = true }`. That pattern gives the reselect, Back and state-preservation behavior in specs/app-navigation.
- *Alternative:* Navigation 3. It is newer and stable, but less familiar, and its Hilt and ViewModel scoping needs extra setup. Not worth it for a project whose subject is AI integration.
- *Alternative:* plain `when(selectedTab)` with no NavHost. Simpler, but it loses per-tab back stacks and ViewModel scoping per destination.

### D3. Configuration through BuildConfig and an AppConfig wrapper
`app/build.gradle.kts` reads `local.properties` with `java.util.Properties`, turns on `buildFeatures.buildConfig`, and adds `buildConfigField`s `OPENAI_API_KEY` (default `""`) and `OPENAI_MODEL` (default model constant). `core/config/AppConfig` is a small Kotlin class provided by Hilt. It exposes `openAiApiKey`, `hasOpenAiApiKey`, `openAiModel`, `openAiBaseUrl` and `dummyJsonBaseUrl`, and overrides `toString()` to print `openAiApiKey=<present|missing>`.
- *Why a wrapper:* only one class reads `BuildConfig`, and tests can build an `AppConfig` with fake values. The `toString()` override covers the "never logged" requirement for the common case of logging the whole object.
- *Alternative:* the Secrets Gradle Plugin. It works, but it hides the mechanism, and seeing the mechanism is part of what the project teaches.

### D4. Package layout
```
com.example.pocketagent
  core/config        AppConfig, ConfigModule (Hilt)
  core/network       (empty until Phase 2)
  core/common        (shared helpers when needed)
  data/{remote,repository,model,di,logging}
  domain/{model,repository,usecase,tools,logging}
  presentation/
    navigation       TopLevelDestination, routes, PocketAgentNavHost, PocketAgentApp (Scaffold + NavigationBar)
    components       PlaceholderContent (shared placeholder composable)
    theme            moved from ui/theme
    chat | agent | structuredoutput | guardrails | evaluation
                     XxxScreen + XxxViewModel + XxxUiState
```
Empty packages are not created as files. They appear when their first class does, and are documented in the README architecture section.

### D5. Screen structure: stateful and stateless overloads
Each feature has two `XxxScreen` overloads. `XxxScreen(viewModel = hiltViewModel())` collects `uiState` with `collectAsStateWithLifecycle()` and calls `XxxScreen(uiState, ...)`, which is stateless and takes plain state and lambdas. Compose tests and previews then target the stateless overload without Hilt. (The `XxxRoute` name was dropped for the composables because the type-safe route objects in D2 already use it.)

### D6. Dependencies added now
Retrofit 3.0.0, OkHttp 5.5.1 via its BOM (okhttp, logging-interceptor, mockwebserver3-junit4), kotlinx-serialization-json 1.13.0 with the Kotlin serialization plugin, Retrofit's kotlinx-serialization converter, navigation-compose 2.10.2, `androidx.hilt:hilt-lifecycle-viewmodel-compose` 1.4.0 (the current home of `hiltViewModel()`; it replaces hilt-navigation-compose), material-icons-extended (version from the Compose BOM), MockK 1.14.13, and kotlinx-coroutines 1.11.0.

Version moves needed to make these build together (found during implementation):
- **Kotlin 2.2.10 -> 2.4.21.** kotlinx-serialization 1.13.0 is compiled against Kotlin 2.4, which the 2.2 compiler cannot read. Kotlin 2.5.0 was tried and rejected: Hilt 2.61 reads Kotlin metadata only up to 2.4.
- **Compose BOM 2026.02.01 -> 2026.12.00**, and therefore **compileSdk 37 -> 37.1**, which Compose 1.13 requires. targetSdk stays 37, so runtime behavior does not change.

### D7. Architecture tests with Konsist
Konsist rules in `app/src/test/.../konsist/`:
- `presentation` does not import `retrofit2`, `okhttp3` or the `data` package.
- `domain` does not import `android.*`, `retrofit2`, `okhttp3` or `presentation`.
- Classes ending in `ViewModel` live in `presentation` and are annotated `@HiltViewModel`.
- Nothing outside `data/logging` calls `android.util.Log`.
- No production code references `BuildConfig.OPENAI_API_KEY` except `core/config`.

## Risks / Trade-offs

- [Newest dependency versions might not build together under AGP 9.5 and Kotlin 2.2.10] → Add the dependencies in one task and run `assembleDebug` before writing any feature code. Pin known-good versions if needed.
- [A key compiled into BuildConfig can be extracted from the APK] → Accepted for a learning project and documented (specs/app-configuration). The README points to a backend proxy as the production answer.
- [Robolectric navigation tests on SDK 37 can break as earlier ones did (the espresso issue)] → Reuse the existing espresso 3.7.0 pin, and keep the tests on the stateless shell where possible.
- [Konsist rules can become noisy as code grows] → Keep the rule set small and intentional. Each rule has a one-line comment explaining why it exists.

## Migration Plan

Remove `presentation/mvi` and its tests, and move `ui/theme` to `presentation/theme` (updating imports). Nothing outside the app depends on these, so no rollback is needed beyond reverting the commit.

## Open Questions

- Which default `OPENAI_MODEL` to use. Pick a current, low-cost chat model that supports tool calling, structured outputs and streaming when the task is implemented. Developers can override it in `local.properties`.
