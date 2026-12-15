# Spec Delta

## Purpose

Keeps the codebase in the MVI + Clean Architecture shape by checking layer boundaries and MVI conventions automatically on every verification run, so structural drift fails the build instead of showing up in code review.

## ADDED Requirements

### Requirement: Three-layer package structure
All production code SHALL belong to exactly one layer: `presentation`, `domain` or `data`. The only exceptions are the application entry points (Activity, Application) and the shared UI theme.

#### Scenario: Code outside a layer is rejected
- **WHEN** a production Kotlin file is added in a package outside `presentation`, `domain`, `data`, the root entry-point package or the theme package
- **THEN** the conformance suite fails and names the file

### Requirement: Domain layer is framework-independent
The `domain` layer SHALL NOT depend on the Android framework, AndroidX, Compose, or the `presentation` or `data` layers.

#### Scenario: Android import in domain
- **WHEN** a file in the `domain` layer imports from `android.*` or `androidx.*`
- **THEN** the conformance suite fails and names the file and the import

#### Scenario: Domain depends on data
- **WHEN** a file in the `domain` layer imports from the `data` layer
- **THEN** the conformance suite fails

### Requirement: Presentation does not depend on data
The `presentation` layer SHALL reach data only through the `domain` layer. It SHALL NOT import from the `data` layer.

#### Scenario: Screen imports a repository implementation
- **WHEN** a file in the `presentation` layer imports a declaration from the `data` layer
- **THEN** the conformance suite fails and names the file and the import

### Requirement: Data does not depend on presentation
The `data` layer SHALL NOT import from the `presentation` layer.

#### Scenario: Data imports UI state
- **WHEN** a file in the `data` layer imports a declaration from the `presentation` layer
- **THEN** the conformance suite fails

### Requirement: MVI contract per feature
Each presentation feature with a ViewModel SHALL declare one State type, one Intent type and one Effect type, named after the feature with the suffixes `State`, `Intent` and `Effect`.

#### Scenario: Feature missing an Intent type
- **WHEN** a presentation feature package contains a ViewModel but no type ending in `Intent`
- **THEN** the conformance suite fails and names the feature

### Requirement: Immutable UI state
Every MVI State type SHALL be a data class whose properties are all read-only.

#### Scenario: Mutable property in state
- **WHEN** a State type declares a mutable property
- **THEN** the conformance suite fails and names the property

#### Scenario: State is not a data class
- **WHEN** a type ending in `State` in the presentation layer is not a data class
- **THEN** the conformance suite fails

### Requirement: Closed Intent and Effect hierarchies
Every MVI Intent and Effect type SHALL be a sealed interface or sealed class.

#### Scenario: Open Intent type
- **WHEN** a type ending in `Intent` in the presentation layer is not sealed
- **THEN** the conformance suite fails

### Requirement: ViewModel shape
Every ViewModel SHALL live in the `presentation` layer and have a name ending in `ViewModel`. It SHALL accept user actions only through one public intent-handling function and SHALL expose state only as a read-only stream.

#### Scenario: Extra public mutator
- **WHEN** a ViewModel declares a public function other than its intent-handling function
- **THEN** the conformance suite fails and names the function

#### Scenario: Mutable state exposed
- **WHEN** a ViewModel exposes a public mutable state stream
- **THEN** the conformance suite fails

#### Scenario: ViewModel in wrong layer
- **WHEN** a class extending the platform ViewModel is declared outside the `presentation` layer
- **THEN** the conformance suite fails

### Requirement: Use case shape
Every use case SHALL live in the `domain` layer, have a name ending in `UseCase`, and expose exactly one public operation, invoked as a function call.

#### Scenario: Use case with two public operations
- **WHEN** a use case declares more than one public function
- **THEN** the conformance suite fails and names the use case

### Requirement: Repository contract and implementation split
Repository contracts SHALL be interfaces in the `domain` layer. Repository implementations SHALL live in the `data` layer and implement a domain contract.

#### Scenario: Repository interface in data
- **WHEN** an interface whose name ends in `Repository` is declared in the `data` layer
- **THEN** the conformance suite fails

#### Scenario: Implementation without contract
- **WHEN** a class in the `data` layer whose name ends in `Repository` or `RepositoryImpl` implements no `domain` repository interface
- **THEN** the conformance suite fails

### Requirement: Rules never pass vacuously
Each conformance rule SHALL fail if it matches no declarations, unless the rule is explicitly marked as not yet applicable, so a misconfigured rule cannot pass silently.

#### Scenario: Package renamed
- **WHEN** a layer package is renamed so a rule's selection matches nothing
- **THEN** that rule fails, saying it matched no declarations
