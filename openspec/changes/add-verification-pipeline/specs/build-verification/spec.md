# Spec Delta

## Purpose

Gives developers and CI one command that decides whether the project is in a releasable state: it compiles, its tests pass, and it meets formatting, static-analysis and Android Lint standards.

## ADDED Requirements

### Requirement: Single verification entry point
The project SHALL provide one root-level command, `./gradlew verifyAll`, listed under the `Verification` task group. It runs every verification stage of the pipeline.

#### Scenario: Developer runs the pipeline
- **WHEN** a developer runs `./gradlew verifyAll` from the project root
- **THEN** the formatting, static-analysis, compilation, unit-test and Android Lint stages all execute

#### Scenario: Task is discoverable
- **WHEN** a developer runs `./gradlew tasks --group Verification`
- **THEN** `verifyAll` is listed with a description naming the stages it runs

### Requirement: Deterministic stage order
The pipeline SHALL run its stages in this order: formatting, static analysis, compilation, unit tests, Android Lint. A later stage SHALL NOT start before an earlier stage has finished.

#### Scenario: Cheap checks run first
- **WHEN** `verifyAll` runs on a clean build
- **THEN** the formatting check finishes before static analysis starts, and static analysis finishes before compilation of the debug APK starts

#### Scenario: Lint runs last
- **WHEN** `verifyAll` runs
- **THEN** Android Lint starts only after the unit-test stage has finished

### Requirement: Fail-fast by default
The pipeline SHALL fail with a non-zero exit code when any stage fails. By default it SHALL NOT run later stages after a failure.

#### Scenario: Formatting violation stops the pipeline
- **WHEN** a source file breaks the formatting rules and a developer runs `./gradlew verifyAll`
- **THEN** the build fails at the formatting stage, reports the violating file and line, and does not compile, test or lint

#### Scenario: Collecting all failures on request
- **WHEN** a developer runs `./gradlew verifyAll --continue`
- **THEN** every stage whose prerequisites succeeded runs, and the build reports all failures before exiting non-zero

### Requirement: Clear pipeline outcome
When every stage passes, the pipeline SHALL print a final message saying that all verification checks passed.

#### Scenario: All checks pass
- **WHEN** every stage of `verifyAll` succeeds
- **THEN** the build exits with code 0 and the last pipeline output states that all verification checks passed

### Requirement: Formatting gate
The formatting stage SHALL check all Kotlin sources and Gradle Kotlin scripts in the app module against the official Kotlin code style. It SHALL accept PascalCase names for Composable functions.

#### Scenario: Composable naming accepted
- **WHEN** a function annotated `@Composable` has a PascalCase name
- **THEN** the formatting stage does not report a naming violation for it

#### Scenario: Linter actually inspects sources
- **WHEN** a deliberately misformatted line is added to a file under `app/src/main`
- **THEN** the formatting stage fails and reports that file

### Requirement: Static-analysis gate
The static-analysis stage SHALL analyze all Kotlin sources in the app module and fail on any reported issue not covered by a committed baseline. It SHALL accept Compose conventions: PascalCase Composables, and color/dimension literals in theme files.

#### Scenario: Code smell fails the build
- **WHEN** a function exceeds the configured complexity threshold
- **THEN** the static-analysis stage fails and names the function

#### Scenario: Compose theme literals accepted
- **WHEN** a theme file declares colors as hexadecimal literals
- **THEN** the static-analysis stage does not report magic-number violations for them

### Requirement: Unit-test gate includes UI and rule suites
The unit-test stage SHALL run all local JVM tests: plain unit tests, Compose UI tests on a simulated Android runtime, and the architecture and security conformance suites. No device or emulator SHALL be needed.

#### Scenario: Compose UI test runs without a device
- **WHEN** `verifyAll` runs on a machine with no connected device or emulator
- **THEN** the Compose UI tests in the unit-test source set execute and their results decide the stage outcome

#### Scenario: Conformance failure fails the stage
- **WHEN** an architecture or security conformance rule is violated
- **THEN** the unit-test stage fails and names the rule and the offending declaration

### Requirement: Android Lint gate
The Android Lint stage SHALL analyze the debug variant and fail the build on any issue of error severity.

#### Scenario: Lint error fails the build
- **WHEN** the debug variant contains an Android Lint issue of error severity
- **THEN** the lint stage fails and a lint report is written to the build outputs

### Requirement: Build-cache and configuration-cache compatibility
The pipeline SHALL work with Gradle's configuration cache and build cache turned on. Re-running it with no source changes SHALL reuse up-to-date stage results.

#### Scenario: Configuration cache reused
- **WHEN** `verifyAll` runs twice in a row with no build-script changes
- **THEN** the second run reuses the configuration cache with no configuration-cache problems reported

#### Scenario: Up-to-date stages skipped
- **WHEN** `verifyAll` runs twice in a row with no source changes
- **THEN** the second run reports the stage tasks as up-to-date or loaded from cache
