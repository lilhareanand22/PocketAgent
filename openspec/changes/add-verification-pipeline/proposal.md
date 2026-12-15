# Proposal

## Why

PocketAgent is still the Android Studio starter app. It has no formatter, no static analysis, no architecture guardrails and no single command that says "this build is good". Setting these up now, before any feature code exists, is cheaper than fixing a codebase later. It also lets us enforce the chosen MVI + Clean Architecture structure from the first feature onward.

## What Changes

- Add one root Gradle task, `./gradlew verifyAll` (group `Verification`). It runs five stages in a fixed order and fails the build if any stage fails:
  1. `:app:ktlintCheck`: Kotlin formatting (official style, configured for Compose)
  2. `:app:detekt`: static analysis for code smells, complexity and likely bugs (configured for Compose)
  3. `:app:assembleDebug`: compiles the app and produces the debug APK
  4. `:app:testDebugUnitTest`: local unit tests, Robolectric Compose UI tests and the Konsist rule suites
  5. `:app:lintDebug`: Android Lint checks for correctness, security and performance
- Order the stages explicitly with `mustRunAfter`, because `dependsOn` alone does not guarantee order. Cheap checks run first so failures show up fast.
- Add the ktlint and detekt plugins, picking versions that work with AGP 9's built-in Kotlin and Kotlin 2.2.
- Add unit-test infrastructure: Robolectric, Compose UI test artifacts on the unit-test classpath, and Konsist.
- Set up the MVI + Clean Architecture package skeleton (`presentation`, `domain`, `data`) and a small MVI base contract (State / Intent / Effect). Migrate the starter `Greeting` screen into one example feature, so the rules check real code from day one.
- Add `ArchitectureRulesTest` (Konsist). It enforces layer dependencies and MVI naming and shape rules.
- Add `SecurityRulesTest` (Konsist). It forbids hardcoded secrets, cleartext URLs, raw `android.util.Log`, world-readable/writeable file modes and unsafe WebView settings.
- Document the pipeline and the architecture rules in the README.

### Phased Delivery

Each phase leaves `./gradlew verifyAll` green before the next one starts.

| Phase | Name | Outcome |
|-------|------|---------|
| 0 | Tooling compatibility spike | Confirm ktlint, detekt, Robolectric and Konsist versions that work on Gradle 9.6 / AGP 9.5 built-in Kotlin / Kotlin 2.2, and confirm each linter actually scans `app/src/main`. |
| 1 | Pipeline skeleton | Lint policy configured. `verifyAll` exists, runs `assembleDebug`, `testDebugUnitTest` and `lintDebug` in order, and is configuration-cache safe. |
| 2 | Formatting & static analysis | ktlint and detekt applied, configured for Compose, wired into `verifyAll` as stages 1 and 2. The starter code passes. |
| 3 | Test infrastructure | Robolectric and Compose unit-test dependencies added. One Robolectric Compose test passes. Konsist is on the test classpath. |
| 4 | MVI + Clean Architecture skeleton | Layer packages, MVI base contract, and the starter screen migrated into a `home` feature. |
| 5 | Architecture rules | `ArchitectureRulesTest` enforces layer boundaries and MVI conventions against the skeleton. |
| 6 | Security rules | `SecurityRulesTest` enforces the security rule set. |
| 7 | End-to-end integration check | Clean-checkout `verifyAll` run, cache reuse, and a multi-stage `--continue` failure check. Each earlier phase lands its own README section. |

### Out of Scope

- Choosing a dependency-injection framework (Hilt, Koin, manual). The skeleton works without one.
- CI workflow files (GitHub Actions, etc.). `verifyAll` is designed so CI can call it later.
- Instrumented (on-device) tests and code-coverage thresholds.
- Any real product feature beyond the migrated example screen.

## Capabilities

### New Capabilities
- `build-verification`: the `verifyAll` pipeline. Its stages, their order, fail-fast behavior, and the formatting, static-analysis and lint gates it enforces.
- `architecture-conformance`: the MVI + Clean Architecture rules (layer dependency direction, MVI contract shape and naming, use case and repository conventions), enforced automatically by tests.
- `security-conformance`: source-level security rules (no hardcoded secrets, no cleartext URLs, controlled logging, safe file modes and WebView settings), enforced automatically by tests.

### Modified Capabilities
- None (no existing specs).

## Impact

- **Build files**: root `build.gradle.kts` (new `verifyAll` task, plugin declarations), `app/build.gradle.kts` (plugins, test options, test dependencies), `gradle/libs.versions.toml` (new versions, libraries and plugins).
- **New config files**: `.editorconfig` (ktlint), `config/detekt/detekt.yml`, possibly `app/lint.xml`.
- **Source layout**: `app/src/main/java/com/example/pocketagent/` gets reorganized into `presentation/`, `domain/` and `data/`. `MainActivity` stays the entry point. The starter `Greeting` moves into `presentation/home/`.
- **Tests**: new `app/src/test/.../konsist/ArchitectureRulesTest.kt`, `SecurityRulesTest.kt`, and a Robolectric Compose test for the home screen.
- **New dependencies**: ktlint plugin, detekt plugin, Robolectric, Konsist, `androidx.lifecycle:lifecycle-viewmodel-compose` (test or runtime as needed), Compose UI test artifacts on the unit-test classpath.
- **Developer workflow**: `./gradlew verifyAll` becomes the one command to run before pushing.
- **Risk**: linter plugin support for AGP 9 built-in Kotlin is not yet confirmed. Phase 0 exists to settle this before anything depends on it.
