# Tasks

Phases match the "Phased Delivery" table in proposal.md. Every phase ends with `./gradlew verifyAll` green (from Phase 1 onward).

## 1. Phase 0: Tooling compatibility spike

- [x] 1.1 Working directly on the `verfication-task` branch (no separate spike branch), temporarily apply `org.jlleitschuh.gradle.ktlint` to `:app`, add a deliberately misformatted line in `MainActivity.kt`, and verify `./gradlew :app:ktlintCheck` fails and names that file. If it passes or finds 0 files, try the Spotless + ktlint fallback (design D4) and verify that one fails as expected.
- [x] 1.2 Apply detekt 2.x (`dev.detekt`), add a function with a deliberately high cyclomatic complexity, and verify `./gradlew :app:detekt` reports it. If the plugin fails to apply or reports nothing, try detekt 1.23.x with explicit `source.setFrom(...)` (design D5) and verify it reports the issue.
- [x] 1.3 Add Robolectric and the Compose unit-test artifacts, write a throwaway Compose test, and verify it passes under `./gradlew :app:testDebugUnitTest`. Record the highest SDK level that works in `@Config(sdk = ...)`.
- [x] 1.4 Add Konsist, write a throwaway test asserting on an intentionally empty selection, and record whether Konsist fails on empty selections by default (this decides whether the `requireNotEmpty` guard in design D10 is needed or just documents intent).
- [x] 1.5 Run each chosen tool twice with `--configuration-cache` and verify the second run reports "Configuration cache entry reused" with no problems.
- [x] 1.6 Record the chosen plugin and library versions and fallbacks in design.md (replace the Open Question) and verify the design no longer lists versions as open. Revert the temporary spike edits (plugins, dependencies, spike files) on `verfication-task`, so only the recorded results in design.md and tasks.md remain.

## 2. Phase 1: Pipeline skeleton

- [x] 2.1 Add a `lint { abortOnError = true; warningsAsErrors = false; checkReleaseBuilds = false; htmlReport = true; xmlReport = true }` block to `app/build.gradle.kts` (design D12) and verify `./gradlew :app:lintDebug` passes on the starter code and writes reports under `app/build/reports/`.
- [x] 2.2 Register `verifyAllStart` (banner) and `verifyAll` in the root `build.gradle.kts` under group `Verification`. `verifyAll` depends on `verifyAllStart`, `:app:assembleDebug`, `:app:testDebugUnitTest` and `:app:lintDebug`, and prints the success message in `doLast` (design D3). Verify `./gradlew tasks --group Verification` lists `verifyAll` with its description.
- [x] 2.3 In `app/build.gradle.kts`, chain `assembleDebug`, `testDebugUnitTest` and `lintDebug` with `mustRunAfter` (design D1), then verify with `./gradlew verifyAll --dry-run` that the start banner task comes first and the order is assemble, test, lint.
- [x] 2.4 Verify fail-fast: break the build temporarily with a compile error and confirm `./gradlew verifyAll` exits non-zero without running tests or lint. Then confirm `--continue` runs every stage whose prerequisites succeeded. Revert the break.
- [x] 2.5 Verify cache compatibility: run `./gradlew verifyAll` twice and confirm the configuration cache is reused and the second run's stage work (compilation, unit tests, lint analysis and report) is up-to-date or loaded from cache. Tasks without outputs (`verifyAllStart`, `verifyAll` and AGP's `lintDebug`, which only prints the existing report) always run.
- [x] 2.6 Add a "Verification" section to `README.md` documenting `./gradlew verifyAll`, `--continue`, and the current stages. Verify the documented commands run as written.

## 3. Phase 2: Formatting & static analysis

- [x] 3.1 Add the ktlint (or fallback) plugin to `gradle/libs.versions.toml` and apply it in `:app`. Add a root `.editorconfig` with `ktlint_code_style = ktlint_official` and `ktlint_function_naming_ignore_when_annotated_with = Composable`. Verify `./gradlew :app:ktlintCheck` runs and covers `*.kt` and `*.gradle.kts` files.
- [x] 3.2 Run the ktlint formatter on the existing sources and verify `./gradlew :app:ktlintCheck` passes with PascalCase Composables (`Greeting`, `GreetingPreview`) accepted.
- [x] 3.3 Add the detekt plugin to the version catalog and apply it. Create `config/detekt/detekt.yml` with `buildUponDefaultConfig`, `FunctionNaming.ignoreAnnotated: ['Composable']`, `LongParameterList.ignoreAnnotated: ['Composable']`, and `MagicNumber` relaxed for property declarations and `**/ui/theme/**` (design D5). Verify `./gradlew :app:detekt` passes on the starter code, including `ui/theme/Color.kt`.
- [x] 3.4 Add `:app:ktlintCheck` and `:app:detekt` to `verifyAll`. Chain `ktlintCheck mustRunAfter verifyAllStart`, `detekt mustRunAfter ktlintCheck` and `assembleDebug mustRunAfter detekt`. Verify the `--dry-run` order is ktlint, detekt, assemble, test, lint.
- [x] 3.5 Verify the gates fire: a misformatted line makes `verifyAll` fail at ktlint before detekt runs, and an over-complex function makes it fail at detekt before compilation. Revert both.
- [x] 3.6 Update the README "Verification" section with the ktlint and detekt stages, how to auto-format (`./gradlew :app:ktlintFormat` or the fallback equivalent), and where the detekt config lives. Verify the format command works.

## 4. Phase 3: Test infrastructure

- [x] 4.1 Add Robolectric, Konsist, `ui-test-junit4`, `ui-test-manifest`, `androidx.test.ext:junit` (for the `AndroidJUnit4` runner) and `espresso-core` 3.7.0 (needed on SDK 37, see design Phase 0 Results) as `testImplementation` to the version catalog and `app/build.gradle.kts`, and set `testOptions.unitTests.isIncludeAndroidResources = true`. Verify `./gradlew :app:dependencies --configuration debugUnitTestRuntimeClasspath` lists all six.
- [x] 4.2 Add a Robolectric Compose test for the existing `Greeting` composable (asserts the "Hello Android!" text is shown) with the SDK level from task 1.3. Verify it passes under `./gradlew :app:testDebugUnitTest` with no device connected.
- [x] 4.3 Delete the template `ExampleUnitTest.kt` and verify `./gradlew verifyAll` is still green.

## 5. Phase 4: MVI + Clean Architecture skeleton

- [x] 5.1 Add `lifecycle-viewmodel-compose` and `lifecycle-runtime-compose` to the version catalog and app dependencies. Verify `./gradlew :app:assembleDebug` succeeds.
- [x] 5.2 Create `presentation/mvi/MviViewModel<S, I, E>` with private `MutableStateFlow` / `Channel`, a public `state: StateFlow<S>`, `effects: Flow<E>`, `onIntent(I)`, and protected `handleIntent` / `setState` / `sendEffect` (design D7). Add a unit test with a fake subclass and verify that `onIntent` updates state and that effects are delivered once.
- [x] 5.3 Create the domain layer: `domain/model/Greeting`, `domain/repository/GreetingRepository`, `domain/usecase/GetGreetingUseCase` (single `operator fun invoke`), and `domain/logging/AppLogger`. Add a unit test for `GetGreetingUseCase` with a fake repository and verify it passes.
- [x] 5.4 Create the data layer: `data/repository/GreetingRepositoryImpl` and `data/logging/AndroidAppLogger` (the only `android.util.Log` user). Add a unit test for `GreetingRepositoryImpl` and verify it passes.
- [x] 5.5 Create the `presentation/home/` feature: `HomeState` (data class, `val` only), `HomeIntent` / `HomeEffect` (sealed interfaces), `HomeViewModel : MviViewModel`, and `HomeScreen` (collects state with `collectAsStateWithLifecycle`). Add a `HomeViewModel` unit test (Load intent leads to a state with the greeting) and verify it passes.
- [x] 5.6 Add `AppContainer` in the root package and wire `MainActivity` to build `HomeViewModel` through `viewModelFactory { initializer { } }` (design D8). Remove `Greeting` / `GreetingPreview` from `MainActivity.kt` and keep a `@Preview` in `HomeScreen`. Verify `./gradlew :app:assembleDebug` succeeds and no `presentation` file imports `data` (checked by grep for now).
- [x] 5.7 Move the Phase 3 Robolectric test to `HomeScreen` (renders the greeting from a given `HomeState`) and verify it passes.
- [x] 5.8 Add an "Architecture" section to `README.md` with the package tree and dependency direction from design D6, and verify that the documented paths match the source tree.
- [x] 5.9 Verify `./gradlew verifyAll` is green (ktlint and detekt pass on all new files).

## 6. Phase 5: Architecture rules (Konsist)

- [x] 6.1 Create `app/src/test/.../konsist/ArchitectureRulesTest.kt` with a shared production scope and the `requireNotEmpty` guard (per the finding in task 1.4). Verify the class compiles and runs with zero tests failing.
- [x] 6.2 Add tests for the layer requirements (three-layer package structure, domain framework independence, presentation not depending on data, data not depending on presentation). For each, verify it passes on the skeleton and fails when a violating import or file is added temporarily.
- [x] 6.3 Add tests for the MVI requirements (contract per feature, immutable state, sealed Intent/Effect, ViewModel shape). For each, verify it passes on `home` and fails against a temporary violation (for example a `var` in `HomeState`, or an extra public function in `HomeViewModel`).
- [x] 6.4 Add tests for the use-case shape and the repository contract/implementation split. Verify each passes on the skeleton and fails against a temporary violation.
- [x] 6.5 Add a test that proves the non-vacuous guard works. Temporarily point one rule at a non-existent package and verify it fails with a "matched no declarations" message. Revert.
- [x] 6.6 Make sure each test name mirrors its spec requirement name, and verify by comparing the test list against `specs/architecture-conformance/spec.md`.
- [x] 6.7 Extend the README "Architecture" section with the list of enforced rules and how to run only them (`./gradlew :app:testDebugUnitTest --tests "*ArchitectureRulesTest"`). Verify the command runs.

## 7. Phase 6: Security rules (Konsist)

- [x] 7.1 Create `app/src/test/.../konsist/SecurityRulesTest.kt` using `scopeFromProduction()`, with the loopback-host list and WebView allowlist as named constants at the top (design D10). Verify the class runs.
- [x] 7.2 Add the "no hardcoded secrets" test. Verify it fails on a temporary `val apiKey = "sk-test"` in production code, passes when the value comes from `BuildConfig`, and ignores `val token = "fake-token"` in a test file.
- [x] 7.3 Add the "no cleartext URLs" test. Verify it fails on `"http://api.example.com"` and passes on `"http://10.0.2.2:8080"` and `"http://localhost"`.
- [x] 7.4 Add the "controlled logging" test. Verify it passes with `AndroidAppLogger` as the only `android.util.Log` importer and fails when another production file imports it.
- [x] 7.5 Add the "no world-accessible file modes" and "restricted WebView JavaScript" tests. Verify each fails on a temporary violation and passes otherwise.
- [x] 7.6 Add the "network access confined to data layer" test (HTTP client imports such as `java.net.HttpURLConnection`, `okhttp3.*`, `io.ktor.client.*` are only allowed under `..data..`). Verify it fails on a temporary import in `presentation`.
- [x] 7.7 Make sure test names mirror the requirements in `specs/security-conformance/spec.md` and verify by comparing the lists.
- [x] 7.8 Add a "Security rules" section to `README.md` that lists the rules, the allowlists and how to change them. Verify the `--tests "*SecurityRulesTest"` command runs as documented.

## 8. Phase 7: End-to-end integration check

- [x] 8.1 From a clean checkout (`./gradlew clean`), run `./gradlew verifyAll` and verify it exits 0, prints the start banner first and the success message last, and runs the stages in order: ktlint, detekt, assemble, test, lint.
- [x] 8.2 Run `./gradlew verifyAll` again with no changes and verify the configuration cache is reused and all stage work is up-to-date or loaded from cache (output-less tasks such as `lintDebug` excepted, see 2.5).
- [x] 8.3 Introduce one violation per stage at the same time (format, detekt, compile-safe architecture violation, lint error), run `./gradlew verifyAll --continue`, and verify every stage that can run reports its failure. Revert all violations.
- [x] 8.4 Run `openspec validate add-verification-pipeline --strict` and verify it passes.

## Workflow follow-up

- Archive the change after review (`openspec archive add-verification-pipeline`), so the three capability specs move into `openspec/specs/`.
- Verify the archived specs have their Purpose sections filled in and no `TBD` placeholders.
