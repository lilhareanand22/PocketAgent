# ai-chat-streaming Specification

## Purpose

Defines how the Chat tab streams a reply as the model writes it, how the user switches between streaming and one-shot replies, and how a stream is stopped, interrupted, retried or cancelled.

## Requirements

### Requirement: Streaming toggle
The Chat screen SHALL offer a "Stream replies" toggle that is on by default. When it is on, replies are streamed; when it is off, replies arrive in one piece as in one-shot mode. The toggle SHALL NOT change while a reply is pending.

#### Scenario: Default mode
- **WHEN** the user opens the Chat tab for the first time in an app session
- **THEN** the "Stream replies" toggle is on

#### Scenario: One-shot mode
- **GIVEN** the toggle is off
- **WHEN** the user sends a prompt
- **THEN** no reply text is shown until the whole reply has arrived, and then it is shown at once

#### Scenario: Toggle locked while waiting
- **GIVEN** a reply is pending
- **WHEN** the user looks at the toggle
- **THEN** it is disabled

### Requirement: Toggle lasts for the session
The toggle's value SHALL be kept while the app process is alive, including tab switches and rotation, and SHALL NOT be saved to storage.

#### Scenario: Switching tabs
- **GIVEN** the user turned the toggle off
- **WHEN** the user switches to another tab and back to Chat
- **THEN** the toggle is still off

#### Scenario: Process restart
- **GIVEN** the user turned the toggle off
- **WHEN** the app process is killed and the app is launched again
- **THEN** the toggle is on

### Requirement: Reply text appears as it is generated
In streaming mode the app SHALL add the reply to the conversation as soon as its first text arrives and SHALL extend that same reply as more text arrives, without waiting for the end of the reply.

#### Scenario: Growing reply
- **GIVEN** streaming mode
- **WHEN** the model sends its reply in several parts
- **THEN** one assistant message appears after the first part and its text grows with each later part, ending as the full reply

#### Scenario: Waiting for the first text
- **GIVEN** streaming mode and a prompt was sent
- **WHEN** no reply text has arrived yet
- **THEN** the loading indicator is shown and no assistant message is shown yet

#### Scenario: Follow-up after a streamed reply
- **GIVEN** a streamed reply has finished
- **WHEN** the user sends another prompt
- **THEN** the request contains the full text of the streamed reply as the earlier assistant message

### Requirement: Stop a streaming reply
While a reply is streaming, the Send action SHALL be replaced by a Stop action. Stopping SHALL end the request, keep the text received so far as the assistant's reply, and mark that reply as stopped.

#### Scenario: Stop after some text
- **GIVEN** a reply is streaming and some text has arrived
- **WHEN** the user taps Stop
- **THEN** no more text is added, the partial text stays as the reply with a "stopped" mark, and Send is available again

#### Scenario: Stop before any text
- **GIVEN** a prompt was sent in streaming mode and no text has arrived
- **WHEN** the user taps Stop
- **THEN** the request ends, no assistant message is added, no error is shown, and Send is available again

#### Scenario: Follow-up after stopping
- **GIVEN** a reply was stopped with partial text
- **WHEN** the user sends another prompt
- **THEN** the request contains the partial text as the earlier assistant message

### Requirement: Reply cut off by the length limit
When the provider reports that a streamed reply ended because it reached the reply length limit, the app SHALL keep the reply and mark it as incomplete.

#### Scenario: Length limit reached
- **GIVEN** streaming mode
- **WHEN** the reply ends because the length limit was reached
- **THEN** the reply is shown with an "incomplete" mark and no error is shown

### Requirement: Interrupted stream
If a stream fails after some text has arrived, the app SHALL keep the partial text visible, show the error with the same error kinds and messages as a one-shot failure, and offer Retry where a one-shot failure would. Retry SHALL remove the partial text and request a new reply for the same conversation.

#### Scenario: Connection lost midway
- **GIVEN** a reply is streaming and some text has arrived
- **WHEN** the connection is lost
- **THEN** the partial text stays visible, the "no network" error is shown, and the loading indicator disappears

#### Scenario: Retry after an interruption
- **GIVEN** a stream was interrupted and its partial text is shown with an error
- **WHEN** the user taps Retry
- **THEN** the partial text is removed, the same conversation is sent again without the partial text, the user's message appears once, and the new reply streams in its place

#### Scenario: Provider stops sending
- **GIVEN** a reply is streaming
- **WHEN** no data arrives for longer than the configured timeout
- **THEN** the "timeout" error is shown with the partial text kept

### Requirement: Failure before the stream starts
If a streaming request fails before any reply text arrives, the app SHALL behave exactly as for a one-shot failure: no assistant message is added and the error is shown.

#### Scenario: Rejected key in streaming mode
- **GIVEN** streaming mode and the provider rejects the key
- **WHEN** the user sends a prompt
- **THEN** no assistant message is added and the "invalid API key" error is shown without Retry

#### Scenario: No key in streaming mode
- **GIVEN** streaming mode and no API key is configured
- **WHEN** the user sends a prompt
- **THEN** no request reaches the network and the missing-key error is shown

### Requirement: Clear cancels a stream
Clearing the conversation while a reply is streaming SHALL end the request, and no further text from it SHALL appear.

#### Scenario: Clear while streaming
- **GIVEN** a reply is streaming and some text has arrived
- **WHEN** the user chooses Clear conversation
- **THEN** the list is empty, the loading indicator disappears, and no text from the cancelled reply appears later
