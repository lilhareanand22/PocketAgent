# app-navigation Specification

## Purpose

Defines the PocketAgent app shell: five demo sections reached from a bottom navigation bar, how the user moves between them, and the light and dark appearance they share.

## Requirements

### Requirement: Five bottom-navigation destinations
The app SHALL show a bottom navigation bar with exactly five destinations, in this order: Chat, Agent, Structured, Guardrails, Eval Lab. Each destination SHALL have an icon and a text label.

#### Scenario: Bar shown on launch
- **WHEN** the user launches the app
- **THEN** the bottom navigation bar shows the five destinations in order, each with an icon and a label

#### Scenario: Chat is the start destination
- **WHEN** the user launches the app
- **THEN** the Chat screen is displayed and the Chat item is shown as selected

### Requirement: Switching destinations
Selecting a bottom-navigation item SHALL display that destination's screen and mark only that item as selected.

#### Scenario: Select another destination
- **GIVEN** the Chat screen is displayed
- **WHEN** the user selects the Agent item
- **THEN** the Agent screen is displayed and only the Agent item is selected

#### Scenario: Reselect the current destination
- **GIVEN** the Agent screen is displayed
- **WHEN** the user selects the Agent item again
- **THEN** the Agent screen stays displayed and no duplicate screen is added to the back stack

### Requirement: Back behavior across destinations
Pressing system Back on any destination other than the start destination SHALL return to the start destination. Pressing Back on the start destination SHALL leave the app.

#### Scenario: Back from a non-start destination
- **GIVEN** the user moved from Chat to Guardrails and then to Eval Lab
- **WHEN** the user presses system Back
- **THEN** the Chat screen is displayed

#### Scenario: Back from the start destination
- **GIVEN** the Chat screen is displayed
- **WHEN** the user presses system Back
- **THEN** the app closes its activity

### Requirement: Destination state is preserved
A destination's on-screen state SHALL be kept when the user switches to another destination and back during the same session.

#### Scenario: Return to a previously visited destination
- **GIVEN** the user changed state on the Chat screen (for example, typed text into its input)
- **WHEN** the user switches to Agent and then back to Chat
- **THEN** the Chat screen shows the same state as before

### Requirement: Placeholder content for unimplemented demos
Until its phase is implemented, each destination SHALL show a title, a one-line description of what the demo will teach, and the phase in which it will be implemented.

#### Scenario: Placeholder visible
- **WHEN** the user opens the Structured destination before Phase 5
- **THEN** the screen shows the title "Structured Output", a short description, and a note that it arrives in Phase 5

### Requirement: Light and dark theme
The app SHALL follow the system light or dark setting and use the device's dynamic colors where the OS supports them, with a fixed fallback palette otherwise.

#### Scenario: System dark mode
- **WHEN** the device is set to dark mode
- **THEN** all five destinations and the navigation bar render with the dark color scheme

#### Scenario: Dynamic color unavailable
- **WHEN** the app runs on an OS version without dynamic color
- **THEN** the app uses its fixed fallback palette for the current light or dark mode
