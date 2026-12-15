# PocketAgent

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

detekt starts from its default rules. The project's overrides live in `config/detekt/detekt.yml`. They allow PascalCase Composables and long Composable parameter lists, and ignore magic numbers in property declarations and in `ui/theme/`. The HTML report is written to `app/build/reports/detekt/`.

## Architecture

The app follows **MVI + Clean Architecture**. Layers are packages inside the single `:app` module, under `app/src/main/java/com/example/pocketagent/`:

```
com.example.pocketagent
 +-- MainActivity.kt          entry point; builds HomeViewModel through a viewModelFactory
 +-- AppContainer.kt          composition root: creates data implementations, exposes domain types
 +-- ui/theme/                shared Compose theme
 +-- presentation/
 |    +-- mvi/                MviViewModel<State, Intent, Effect> base class
 |    +-- home/               HomeState, HomeIntent, HomeEffect, HomeViewModel, HomeScreen
 +-- domain/
 |    +-- model/              Greeting
 |    +-- repository/         GreetingRepository (interface)
 |    +-- usecase/            GetGreetingUseCase
 |    +-- logging/            AppLogger (interface)
 +-- data/
      +-- repository/         GreetingRepositoryImpl
      +-- logging/            AndroidAppLogger (the only user of android.util.Log)
```

Dependency direction. Arrows point at what a layer may import:

```
  presentation ----> domain <---- data
        ^                           ^
        +------ AppContainer -------+   (root package)
```

- `domain` is plain Kotlin: no Android, AndroidX or Compose imports, and no `presentation` or `data` imports.
- `presentation` talks to `domain` only (use cases, models). It never imports `data`.
- `data` implements the `domain` interfaces. It never imports `presentation`.
- Only `AppContainer` (and `MainActivity`, through it) sees both sides and wires them together.

### MVI in one screen

1. `HomeScreen` collects `HomeViewModel.state` with `collectAsStateWithLifecycle()` and draws it.
2. A user action becomes a `HomeIntent` and goes to `viewModel.onIntent(...)`, the only public entry point.
3. `HomeViewModel.handleIntent` calls a use case and updates state with `setState { copy(...) }`.
4. One-shot events (such as a snackbar message) are sent as a `HomeEffect` and delivered once.

To add a feature `foo`, create `presentation/foo/` with `FooState` (data class, `val` only), `FooIntent` and `FooEffect` (sealed interfaces), `FooViewModel : MviViewModel<...>` and `FooScreen`.

### Enforced architecture rules

`app/src/test/java/com/example/pocketagent/konsist/ArchitectureRulesTest.kt` checks these rules on every `verifyAll` (unit-test stage). Each test is named after its requirement in `openspec/changes/add-verification-pipeline/specs/architecture-conformance/spec.md`:

| Rule | What fails it |
|------|---------------|
| Three-layer package structure | A production file outside `presentation`, `domain`, `data`, `ui.theme`, or the root files `MainActivity` / `AppContainer` |
| Domain layer is framework-independent | A `domain` file importing `android.*`, `androidx.*`, `presentation` or `data` |
| Presentation does not depend on data | A `presentation` file importing from `data` |
| Data does not depend on presentation | A `data` file importing from `presentation` |
| MVI contract per feature | A feature ViewModel `FooViewModel` without `FooState`, `FooIntent` and `FooEffect` in its package |
| Immutable UI state | A `*State` that is not a data class, or has a `var` |
| Closed Intent and Effect hierarchies | A `*Intent` / `*Effect` that is not sealed |
| ViewModel shape | A ViewModel outside `presentation`, a public function other than `onIntent`, or a public `Mutable*` property |
| Use case shape | A `*UseCase` outside `domain`, or with anything other than one public `operator fun invoke` |
| Repository contract and implementation split | A `*Repository` interface outside `domain`, or a `data` `*Repository`/`*RepositoryImpl` that implements no domain repository interface |
| Rules never pass vacuously | Every rule fails with "matched no declarations" if its selection is empty, so a renamed package can't silently switch a rule off |

Run only these rules:

```sh
./gradlew :app:testDebugUnitTest --tests "*ArchitectureRulesTest"
```

The allowed root-package files are listed in `ROOT_PACKAGE_FILES` at the bottom of the test class.

## Security rules

`app/src/test/java/com/example/pocketagent/konsist/SecurityRulesTest.kt` scans production sources (never test sources) on every `verifyAll`. Each test is named after its requirement in `openspec/changes/add-verification-pipeline/specs/security-conformance/spec.md`:

| Rule | What fails it | Do this instead |
|------|---------------|-----------------|
| No hardcoded secrets | A property named like `key`/`apiKey`/`secret`/`token`/`password`/`credential` assigned a string literal | Read it from `BuildConfig` or runtime input |
| No cleartext URLs | A `"http://..."` literal for any host except the loopback allowlist | Use `https://` |
| Controlled logging | Any file other than `AndroidAppLogger` importing or calling `android.util.Log` | Inject and use `AppLogger` |
| No world-accessible file modes | `MODE_WORLD_READABLE` / `MODE_WORLD_WRITEABLE` | Private modes, or a `FileProvider` to share files |
| Restricted WebView JavaScript | `javaScriptEnabled = true`, `setJavaScriptEnabled(true)` or `addJavascriptInterface(` outside the allowlist | Leave JavaScript off, or get the file added to the allowlist in review |
| Network access confined to data layer | A `presentation` or `domain` file importing `HttpURLConnection`, `HttpsURLConnection`, `okhttp3.*`, `io.ktor.client.*` or `retrofit2.*` | Do networking in a `data` repository |
| Security rules scoped to production code | The rule scope ever including `src/test` or `src/androidTest` | (guards the suite itself) |

The allowlists are named constants at the top of `SecurityRulesTest.kt`. Changing one is a one-line diff that should go through review:

- `LOOPBACK_HOSTS`: hosts allowed with `http://` (currently `localhost`, `127.0.0.1`, `10.0.2.2`).
- `WEBVIEW_JAVASCRIPT_ALLOWLIST`: file names (without `.kt`) allowed to enable WebView JavaScript (currently empty).
- `DESIGNATED_LOGGER_FILE`: the one file allowed to use `android.util.Log` (`AndroidAppLogger`).
- `HTTP_CLIENT_IMPORTS`: import prefixes treated as HTTP client APIs.

These are text and import checks, a guardrail on top of Android Lint's security checks (which still run in the lint stage), not a replacement for them.

Run only these rules:

```sh
./gradlew :app:testDebugUnitTest --tests "*SecurityRulesTest"
```
