# ai-chat Specification

## Purpose

Defines the AI Chat conversation: how a user sends a natural-language prompt to the configured OpenAI model, sees the reply, and keeps or clears the conversation during the current app session.

## Requirements

### Requirement: Send a prompt and show the reply
When the user submits a non-empty prompt, the app SHALL add it to the conversation as a user message, send it to the configured OpenAI model, and add the model's reply as an assistant message.

#### Scenario: Successful exchange
- **GIVEN** an API key is configured and the conversation is empty
- **WHEN** the user enters "What is an LLM?" and taps Send
- **THEN** the conversation shows the user message "What is an LLM?" followed by the assistant's reply text

#### Scenario: Input cleared after sending
- **WHEN** the user taps Send with a non-empty prompt
- **THEN** the input field is emptied immediately, before the reply arrives

### Requirement: Conversation history is sent as context
Every request SHALL include a fixed system message followed by all earlier user and assistant messages of the session, in order, so the model can answer follow-up questions.

#### Scenario: Follow-up question
- **GIVEN** the conversation already contains one user message and one assistant reply
- **WHEN** the user sends a second message
- **THEN** the request contains the system message, the first user message, the assistant reply and the second user message, in that order

### Requirement: Session-only history
The conversation SHALL be kept while the app process is alive, including when the user switches tabs or rotates the device. It SHALL NOT be saved to storage.

#### Scenario: Switching tabs
- **GIVEN** the conversation has messages
- **WHEN** the user switches to another tab and back to Chat
- **THEN** the same messages are shown

#### Scenario: Process restart
- **GIVEN** the conversation has messages
- **WHEN** the app process is killed and the app is launched again
- **THEN** the conversation is empty

### Requirement: Loading state
While a reply is pending, the app SHALL show a loading indicator in the conversation and SHALL NOT accept another send.

#### Scenario: Waiting for a reply
- **GIVEN** the user has sent a prompt
- **WHEN** the reply has not arrived yet
- **THEN** a loading indicator is visible and the Send action is disabled

#### Scenario: Reply arrives
- **WHEN** the reply arrives or the request fails
- **THEN** the loading indicator disappears and Send is enabled again for non-empty input

### Requirement: Empty prompts are not sent
The app SHALL NOT send a prompt that is empty or contains only whitespace.

#### Scenario: Blank input
- **WHEN** the input field is empty or contains only spaces
- **THEN** the Send action is disabled and no request is made

### Requirement: Clear conversation
The user SHALL be able to clear the conversation, which removes all messages and any error. Clearing while a reply is pending SHALL cancel that request, and its reply SHALL NOT be added afterwards.

#### Scenario: Clear after an exchange
- **GIVEN** the conversation has messages
- **WHEN** the user chooses Clear conversation
- **THEN** the message list is empty and the next request contains only the system message and the new prompt

#### Scenario: Clear while waiting
- **GIVEN** a reply is pending
- **WHEN** the user chooses Clear conversation
- **THEN** the loading indicator disappears, the list is empty, and the late reply is never shown

### Requirement: Missing API key state
When no API key is configured, the Chat screen SHALL explain how to add one in `local.properties`, and sending SHALL NOT make a network request.

#### Scenario: No key configured
- **GIVEN** `OPENAI_API_KEY` is missing or blank
- **WHEN** the user opens the Chat tab
- **THEN** a banner explains that the key is missing and where to add it

#### Scenario: Send without a key
- **GIVEN** no API key is configured
- **WHEN** the user sends a prompt
- **THEN** no request reaches the network and the missing-key error is shown
