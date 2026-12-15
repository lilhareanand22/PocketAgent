# Design

## Context

See proposal.md (Why) for motivation and the specs for the required behavior. Facts about the current build that shape this design:

- Gradle 9.6, AGP 9.5.3 with **built-in Kotlin** (no `org.jetbrains.kotlin.android` plugin applied), Kotlin 2.2.10, Compose BOM 2026.02.01.
- `org.gradle.parallel`, `org.gradle.configuration-cache` and `org.gradle.caching` are all on. Every new task and plugin must be configuration-cache safe.
- Single module (`:app`). The source is the Android Studio starter: `MainActivity.kt` with a `Greeting` composable, plus `ui/theme/`.
- Compose UI test artifacts are only on the `androidTest` classpath today.

## Goals / Non-Goals

**Goals:**
- `verifyAll` order is guaranteed by the task graph, not by luck.
- Every linter is shown to actually scan the sources (no silent "0 files checked" passes).
- The MVI + Clean skeleton is small but exercises every architecture rule, so no rule starts out vacuous.

**Non-Goals:**
- Multi-module split (feature or layer modules). Layers are packages in `:app` for now. The Konsist rules are written against package names, so they keep working if layers later become modules.
- Code-coverage gates (Kover/JaCoCo).

## Decisions

### D1. Order stages with `mustRunAfter`, keep `dependsOn` for membership

`dependsOn` decides *which* tasks run. It does not set an order between siblings. In `app/build.gradle.kts`, each stage is chained to the one before it:

```
ktlintCheck --> detekt --> assembleDebug --> testDebugUnitTest --> lintDebug
           (each arrow = "right mustRunAfter left")
```

`mustRunAfter` only applies when both tasks are in the graph, so running `./gradlew lintDebug` on its own stays fast and unaffected. `verifyAll` in the root build file only declares `dependsOn` on the five tasks, plus the final `doLast` success message.

*Alternative considered:* making each stage `dependsOn` the previous one. Rejected because then running `lintDebug` on its own would force ktlint, detekt and the tests to run first.

### D2. Cheap-first ordering (differs from the original sketch)

The original sketch ran `assembleDebug` first. This design runs ktlint and detekt first because they take seconds and catch the most common mistakes. Compilation, tests and lint come after them in order of cost. This satisfies the spec's "Deterministic stage order" requirement.

### D3. Start banner as its own task

A `doFirst` on `verifyAll` runs *after* all of its dependencies, so the "Starting..." banner would print at the end. Instead, a tiny `verifyAllStart` task prints the banner, `verifyAll` depends on it, and `ktlintCheck` `mustRunAfter` it. Hooks like `gradle.taskGraph.whenReady` are avoided because they are not configuration-cache safe.

### D4. Formatting plugin: ktlint-gradle preferred, Spotless as fallback

- **Preferred:** `org.jlleitschuh.gradle.ktlint`, which gives the `ktlintCheck` task name the pipeline expects.
- **Risk:** it finds Kotlin source sets through the Kotlin Android plugin, which AGP 9 built-in Kotlin replaces.
- **Fallback (if Phase 0 shows it scans nothing):** Spotless with its ktlint step, targeting `src/**/*.kt` and `*.gradle.kts`. Register an `:app:ktlintCheck` alias that depends on `spotlessCheck`, so the pipeline's public stage names don't change.

ktlint is configured through a root `.editorconfig`: `ktlint_code_style = ktlint_official` and `ktlint_function_naming_ignore_when_annotated_with = Composable`.

### D5. Static analysis: detekt 2.x preferred, 1.23.x with explicit sources as fallback

- **Preferred:** detekt 2.x (`dev.detekt` plugin id), which targets K2 / Kotlin 2.x.
- **Fallback:** detekt 1.23.x with `source.setFrom("src/main/java", "src/main/kotlin", "src/test/java", "src/test/kotlin")` set explicitly, so it doesn't rely on detecting the Kotlin Android plugin.
- **Config:** `config/detekt/detekt.yml` with `buildUponDefaultConfig = true`. Overrides: `FunctionNaming.ignoreAnnotated = ['Composable']`, `MagicNumber.ignorePropertyDeclaration = true`, and `MagicNumber` excluded for `**/ui/theme/**`. Also `LongParameterList.ignoreAnnotated = ['Composable']`, because Composables often take many parameters.
- **Baseline:** none. The project is greenfield, so the starter code must pass cleanly.

### D6. Package layout (MVI + Clean, single module)

```
com.example.pocketagent
 +-- MainActivity.kt          entry point (exempt from layer rules)
 +-- AppContainer.kt          composition root: builds data impls, hands
 |                            domain contracts to presentation (exempt)
 +-- ui/theme/                shared theme (exempt)
 +-- presentation/
 |    +-- mvi/                MviViewModel<S, I, E> base
 |    +-- home/               HomeState, HomeIntent, HomeEffect,
 |                            HomeViewModel, HomeScreen
 +-- domain/
 |    +-- model/              Greeting
 |    +-- repository/         GreetingRepository (interface)
 |    +-- usecase/            GetGreetingUseCase
 |    +-- logging/            AppLogger (interface)
 +-- data/
      +-- repository/         GreetingRepositoryImpl
      +-- logging/            AndroidAppLogger (only user of android.util.Log)
```

Dependency direction:

```
  presentation ----> domain <---- data
        ^                           ^
        +------ AppContainer -------+   (root package, exempt)
```

*Alternative considered:* package-by-feature at the top level (`home/{presentation,domain,data}`). Rejected for now because there is only one feature. The rules match layers with `..presentation..`, `..domain..` and `..data..`, so moving to by-feature packages later needs no rule changes.

### D7. MVI base contract

`MviViewModel<S : Any, I : Any, E : Any>(initial: S)` extends `androidx.lifecycle.ViewModel` and exposes:
- `val state: StateFlow<S>`, backed by a private `MutableStateFlow`
- `val effects: Flow<E>`, backed by a private `Channel<E>(BUFFERED)` for one-shot events such as navigation and snackbars
- `fun onIntent(intent: I)`, the single public entry point for user actions
- protected `setState { copy(...) }` and `sendEffect(e)` helpers

Subclasses override a protected `handleIntent(intent: I)`. This keeps the public API down to `state`, `effects` and `onIntent`, which the ViewModel-shape rule checks. Screens collect `state` with `collectAsStateWithLifecycle()`. This needs `lifecycle-viewmodel-compose` and `lifecycle-runtime-compose`.

### D8. Dependency wiring without a DI framework

`AppContainer`, in the root package, builds `GreetingRepositoryImpl` and `AndroidAppLogger` and exposes them as domain interfaces. `MainActivity` gets `HomeViewModel` through a `viewModelFactory { initializer { ... } }`. This keeps `presentation` from ever importing `data`. Choosing a DI framework is out of scope (proposal), and it can replace `AppContainer` later without changing any rule.

### D9. Example feature exercises every rule

The `home` feature works like this: `HomeViewModel` handles `HomeIntent.Load`, calls `GetGreetingUseCase`, which reads from `GreetingRepository`, and updates `HomeState(greeting, isLoading)`. `HomeEffect` has at least one case (for example `ShowMessage`). This gives the architecture rules at least one match for ViewModel, State, Intent, Effect, UseCase, Repository contract and Repository implementation. That satisfies "Rules never pass vacuously" without needing any "not yet applicable" markers.

### D10. Konsist test placement and structure

- Location: `app/src/test/java/com/example/pocketagent/konsist/`. Single module, so a separate test module isn't worth the overhead yet. The tests run inside `testDebugUnitTest` (spec: unit-test gate).
- Scope: `Konsist.scopeFromProduction()` for both suites. That keeps test sources out of the security rules, as the spec requires.
- Two classes, `ArchitectureRulesTest` and `SecurityRulesTest`, with one `@Test` per spec requirement and test names that mirror the requirement names, so a failure points straight at the spec.
- Non-vacuous guard: a small helper `requireNotEmpty(selection, ruleName)` runs before each assertion. It fails with "rule X matched no declarations". Phase 0 checks whether Konsist's own assertions already fail on empty selections. If they do, the helper simply documents that intent.
- Security rules that look for patterns in text (literals, `MODE_WORLD_*`, `http://`) use Konsist's file text and property-value APIs. The loopback exceptions and the WebView allowlist are kept as constants at the top of `SecurityRulesTest`, so changing them is a reviewed one-line diff.

### D11. Robolectric for Compose unit tests

Add `robolectric`, plus `ui-test-junit4` and `ui-test-manifest` as `testImplementation` (in addition to the existing `androidTest` and `debug` entries). Also set `testOptions.unitTests.isIncludeAndroidResources = true`. One test, `HomeScreenTest`, uses `createComposeRule()` with `@RunWith(AndroidJUnit4::class)` and `@Config(sdk = [...])`. The SDK level is pinned to the highest one Robolectric supports. Phase 0 confirmed that Robolectric 4.18.1 supports API 37, so the pin is `sdk = [37]`. `espresso-core` 3.7.0 must also be on the unit-test classpath (see Phase 0 Results).

### D12. Android Lint policy

In `android { lint { ... } }`: `abortOnError = true`, `warningsAsErrors = false`, `checkReleaseBuilds = false` (the pipeline lints debug only), and `htmlReport` / `xmlReport` turned on. No baseline at the start, for the same greenfield reason as D5.

## Risks / Trade-offs

- [ktlint-gradle or detekt don't detect sources under AGP 9 built-in Kotlin] → Phase 0 spike checks each tool against a deliberately broken file. The fallbacks in D4 and D5 keep the stage names the same.
- [Robolectric doesn't support compileSdk/targetSdk 37] → pin `@Config(sdk = ...)` to the highest supported level (D11). Compose tests don't depend on API 37 behavior.
- [Text-pattern security rules give false positives or negatives] → keep the rules narrow (exact prefixes, named constants), keep the allowlists explicit in the test file, and add a passing and a failing fixture case for each rule during Phase 6. Konsist is a guardrail, not a replacement for Android Lint's security checks, which stay on in stage 5.
- [Konsist parsing lags behind new Kotlin syntax] → Konsist parses source files rather than compiling them. If an upgrade breaks parsing, pin Konsist and the Kotlin version together in the version catalog.
- [Build cache skips Konsist runs when only non-compiled files change] → rules cover `.kt` production sources, which are compiled inputs of the test task, so changes to them invalidate the cache. This is accepted as fine for now.
- [Package-based layers can be bypassed by misplacing a file] → the "Three-layer package structure" rule catches files outside the allowed packages.

## Migration Plan

Each phase in the proposal leaves `verifyAll` green. To roll back any phase, revert that phase's commits. The only "migration" in the source is moving `Greeting` out of `MainActivity.kt` into `presentation/home/` (Phase 4), and nothing outside the app depends on it.

## Phase 0 Results: Chosen Versions

Verified on Gradle 9.6, AGP 9.5.3 built-in Kotlin, Kotlin 2.2.10, JDK 25, with the configuration cache on. No fallback was needed.

| Tool | Choice | Fallback (not needed) | Evidence |
|------|--------|-----------------------|----------|
| ktlint-gradle | `org.jlleitschuh.gradle.ktlint` **15.0.1**, ktlint engine pinned to **1.8.0** via `ktlint { version.set("1.8.0") }` (plugin default is 1.5.0) | Spotless + ktlint (D4) | `ktlintCheck` failed on a misformatted line and named `MainActivity.kt:16`. It covers the main, test and androidTest source sets plus `*.gradle.kts` (`ktlintKotlinScriptCheck`). |
| detekt | `dev.detekt` **2.0.0-alpha.8** | 1.23.8 with explicit `source.setFrom(...)` (D5) | `:app:detekt` reported `CyclomaticComplexMethod` (complexity 26 > 14) on a spike function. It scans `src/main` and `src/test` without extra configuration. |
| Robolectric | **4.18.1**, `@Config(sdk = [37])` | lower SDK pin (D11) | A Compose test passed on SDK 37 (Android 17 jar) and failed when its expected text was changed. |
| Espresso (unit tests) | `espresso-core` **3.7.0** as `testImplementation` | – | Required: Compose `ui-test` brings in `espresso-core:3.5.0` transitively, which calls the removed `InputManager.getInstance()` and crashes on SDK 37. |
| Konsist | **0.18.1** | – | `scopeFromProduction()` sees only production sources. |

Findings that affect later phases:

- **Konsist passes on empty selections by default.** `assertTrue { false }` on an empty list passes. `assertTrue(strict = true)` fails, but with a generic "Declaration list is empty" message that doesn't name the rule. The `requireNotEmpty(selection, ruleName)` guard in D10 is therefore **required**, not just documentation.
- With default settings, both ktlint and detekt flag PascalCase Composables (`Greeting`, `PocketAgentTheme`) and missing final newlines in the starter code. The Phase 2 `.editorconfig` / `detekt.yml` overrides and the format pass (task 3.2) are needed for a green run.
- Each tool reused its configuration-cache entry on the second run, with no problems reported.

## Open Questions

- None. Versions were settled in Phase 0 (see above).
