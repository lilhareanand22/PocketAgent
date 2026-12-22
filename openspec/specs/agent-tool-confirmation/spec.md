# agent-tool-confirmation Specification

## Purpose

Defines human confirmation of sensitive agent tool calls: which tools need it, how their arguments are checked first, how the run waits for the user's Approve or Deny, and what each choice sends back to the model.

## Requirements

### Requirement: Sensitive tools need confirmation
A tool that changes data SHALL be marked sensitive. In this phase `add_to_cart` is sensitive and `search_products` and `get_user` are not. A call to a sensitive tool SHALL NOT run until the user approves it. Calls to other tools SHALL run without confirmation.

#### Scenario: Read-only tool
- **WHEN** the model calls `get_user`
- **THEN** it runs at once, with no confirmation

#### Scenario: Sensitive tool
- **WHEN** the model calls `add_to_cart` with valid arguments
- **THEN** the run pauses and no cart request is made until the user decides

### Requirement: Arguments are checked before asking
The arguments of a sensitive call SHALL be checked before the user is asked. Invalid arguments SHALL be returned to the model as an invalid-arguments error without asking the user and without a data request.

#### Scenario: Quantity out of range
- **WHEN** the model calls `add_to_cart` with `{"userId":5,"productId":78,"quantity":50}`
- **THEN** no confirmation is shown, no cart request is made, and the model receives an invalid-arguments error saying quantity must be 1 to 5

### Requirement: Confirmation card
While waiting, the Agent tab SHALL show a confirmation card in the current turn, after the steps already taken. The card SHALL name the tool, show its arguments in readable form, and offer Approve and Deny. Send SHALL be disabled while the card is shown.

#### Scenario: Card content
- **WHEN** the run pauses for `add_to_cart` with `{"userId":5,"productId":78,"quantity":1}`
- **THEN** the card shows add_to_cart with user 5, product 78 and quantity 1, an Approve and a Deny button, and Send is disabled

### Requirement: Approve runs the tool
When the user approves, the tool SHALL run and the run SHALL continue as for any other tool call, with a step card for the call.

#### Scenario: Approved
- **WHEN** the user taps Approve
- **THEN** the cart request is made, a step card shows the result, and the model receives it

### Requirement: Deny is sent to the model
When the user denies, the tool SHALL NOT run. The model SHALL receive a tool result saying the user denied the action, and the run SHALL continue so the model can answer. The step card SHALL show the call as denied.

#### Scenario: Denied
- **WHEN** the user taps Deny
- **THEN** no cart request is made, the step card shows "Denied", and the model receives an error result with kind `denied_by_user`

### Requirement: Clear while waiting
Clear while a confirmation is shown SHALL cancel the run without running the tool, and SHALL empty the conversation.

#### Scenario: Clear on the card
- **WHEN** the user taps Clear while the confirmation card is shown
- **THEN** the conversation is empty and no cart request is made

### Requirement: Waiting is not limited by the step count
The time spent waiting for a confirmation SHALL NOT count toward the agent's 5-request limit, and the run SHALL wait until the user decides or the run is cleared.

#### Scenario: Long wait
- **GIVEN** the run is waiting for a confirmation
- **WHEN** the user approves after a minute
- **THEN** the run continues and the number of requests it may still make is unchanged

### Requirement: Confirmation survives tab switches
A pending confirmation SHALL still be shown, and still answerable, after switching to another tab and back.

#### Scenario: Switching tabs while waiting
- **GIVEN** the confirmation card is shown
- **WHEN** the user switches to Chat and back
- **THEN** the same card is shown, and Approve continues the run
