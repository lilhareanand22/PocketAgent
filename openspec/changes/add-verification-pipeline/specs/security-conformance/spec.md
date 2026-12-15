# Spec Delta

## Purpose

Stops common source-level security mistakes (embedded secrets, cleartext traffic, leaky logging, unsafe storage and WebView settings) from reaching the codebase by checking for them automatically on every verification run.

## ADDED Requirements

### Requirement: No hardcoded secrets
Production code SHALL NOT assign a string literal to any property or constant whose name suggests a credential: `key`, `apiKey`, `secret`, `token`, `password`, `credential` (case-insensitive).

#### Scenario: API key literal in source
- **WHEN** a production file declares a property such as `val apiKey = "sk-..."`
- **THEN** the security suite fails and names the file and the property

#### Scenario: Secret read from build configuration
- **WHEN** a credential-named property gets its value from generated build configuration or runtime input rather than a literal
- **THEN** the security suite does not report it

### Requirement: No cleartext URLs
Production code SHALL NOT contain string literals that start with `http://`. The only exceptions are loopback addresses (`localhost`, `127.0.0.1`, `10.0.2.2`).

#### Scenario: Cleartext endpoint
- **WHEN** a production file contains the literal `"http://api.example.com"`
- **THEN** the security suite fails and names the file

#### Scenario: Emulator loopback allowed
- **WHEN** a production file contains the literal `"http://10.0.2.2:8080"`
- **THEN** the security suite does not report it

### Requirement: Controlled logging
Production code SHALL NOT call the Android platform logger directly. Logging SHALL go through one designated logging component, which is the only file allowed to use the platform logger.

#### Scenario: Direct platform log call
- **WHEN** a production file other than the designated logging component imports `android.util.Log`
- **THEN** the security suite fails and names the file

### Requirement: No world-accessible file modes
Production code SHALL NOT use world-readable or world-writeable file or preference modes.

#### Scenario: World-readable preferences
- **WHEN** a production file references `MODE_WORLD_READABLE` or `MODE_WORLD_WRITEABLE`
- **THEN** the security suite fails and names the file

### Requirement: Restricted WebView JavaScript
Production code SHALL NOT turn on JavaScript or JavaScript interfaces for WebViews, except in files on an explicit, reviewed allowlist.

#### Scenario: JavaScript enabled outside allowlist
- **WHEN** a file not on the allowlist sets WebView JavaScript to enabled or adds a JavaScript interface
- **THEN** the security suite fails and names the file

### Requirement: Network access confined to data layer
Direct use of HTTP client APIs SHALL be limited to the `data` layer.

#### Scenario: HTTP client used in presentation
- **WHEN** a file in the `presentation` or `domain` layer imports an HTTP client API
- **THEN** the security suite fails and names the file and the import

### Requirement: Security rules scoped to production code
The security rules SHALL apply only to production source sets. Test source sets SHALL be excluded so tests can use fake credentials and loopback URLs.

#### Scenario: Fake token in a unit test
- **WHEN** a unit-test file declares `val token = "fake-token"`
- **THEN** the security suite does not report it
