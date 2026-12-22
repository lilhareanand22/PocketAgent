# app-configuration Specification

## Purpose

Defines how the OpenAI API key, the OpenAI model name and the remote base URLs are supplied to PocketAgent for local development, and the rules that keep the key out of source control, logs and the UI.

## Requirements

### Requirement: API key from local developer configuration
The build SHALL read the OpenAI API key from the developer's untracked `local.properties` file under the key `OPENAI_API_KEY` and make it available to the app at runtime.

#### Scenario: Key present
- **GIVEN** `local.properties` contains `OPENAI_API_KEY=sk-test`
- **WHEN** the app is built and run
- **THEN** the app's configuration reports the key as present

#### Scenario: Key missing
- **GIVEN** `local.properties` has no `OPENAI_API_KEY` entry
- **WHEN** the app is built
- **THEN** the build succeeds and the app's configuration reports the key as missing, without crashing at startup

### Requirement: Configurable model
The OpenAI model name SHALL be configurable through `local.properties` under `OPENAI_MODEL`. When it is not set, the build SHALL use a documented default model name.

#### Scenario: Model overridden
- **GIVEN** `local.properties` contains `OPENAI_MODEL=custom-model`
- **WHEN** the app is built
- **THEN** the app's configuration reports `custom-model` as the model

#### Scenario: Model not set
- **GIVEN** `local.properties` has no `OPENAI_MODEL` entry
- **WHEN** the app is built
- **THEN** the app's configuration reports the documented default model

### Requirement: Fixed remote base URLs
The app's configuration SHALL expose the OpenAI API base URL `https://api.openai.com/v1/` and the DummyJSON base URL `https://dummyjson.com/` from one place.

#### Scenario: Base URLs available
- **WHEN** any app component reads the configuration
- **THEN** it receives both base URLs, each ending in `/`

### Requirement: Key never committed
`local.properties` SHALL be listed in `.gitignore`, and no tracked file SHALL contain an OpenAI API key value.

#### Scenario: Ignore rule present
- **WHEN** the repository's ignore rules are checked
- **THEN** `local.properties` is ignored by Git

### Requirement: Key never shown or logged
The API key value SHALL NOT appear in any log output or UI text. Any textual form of the configuration SHALL show the key only as present or missing.

#### Scenario: Configuration converted to text
- **GIVEN** a configuration holding the key `sk-secret-123`
- **WHEN** the configuration is converted to text, for example for a log line
- **THEN** the text does not contain `sk-secret-123`

### Requirement: Security limitation documented
The project documentation SHALL state that a key embedded at build time can be extracted from the app package and is only acceptable for local learning, not for production.

#### Scenario: README warning
- **WHEN** a developer reads the setup section of the README
- **THEN** it explains how to add the key to `local.properties` and warns that this is not production-grade key security
