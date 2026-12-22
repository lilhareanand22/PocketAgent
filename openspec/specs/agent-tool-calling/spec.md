# agent-tool-calling Specification

## Purpose

Defines the Agent conversation: how a user's question is sent to the model together with the registered tools, how tool calls the model requests are run and answered, and how the steps, the final answer and failures are shown.

## Requirements

### Requirement: Ask the agent a question
When the user submits a non-empty question on the Agent tab, the app SHALL add it to the conversation as a user message, clear the input, and check it with the input guardrails (spec `agent-guardrails`). Only if it passes SHALL it be sent to the configured model together with the definitions of every registered tool. Empty or blank questions SHALL NOT be sent.

#### Scenario: Question sent with the tools
- **GIVEN** an API key is configured
- **WHEN** the user enters "Find me a phone", taps Send, and the question passes the guardrails
- **THEN** the conversation shows "Find me a phone", the input is empty, and the agent request contains a fixed agent system message, the question, and the definitions of `search_products`, `get_user` and `add_to_cart`

#### Scenario: Blank question
- **WHEN** the input is empty or only whitespace
- **THEN** Send is disabled and no request is made

### Requirement: Answer without tools
When the model replies with text and requests no tool, the app SHALL show that text as the agent's answer, with no step cards.

#### Scenario: General question
- **WHEN** the user asks "What can you do?" and the model replies with text only
- **THEN** the answer is shown and no tool is run

### Requirement: Requested tools are run and their results returned
When the model's reply requests one or more tool calls, the app SHALL run each requested tool with the arguments the model supplied, in the order requested. It SHALL then send a new request containing the earlier messages, the model's tool-call message and one result message per call, each linked to its call's id.

#### Scenario: One tool call
- **GIVEN** the user asked "How much does the iPhone 9 cost?"
- **WHEN** the model requests `search_products` with `{"query":"iPhone 9"}`
- **THEN** the app runs the search, sends its result back with the call's id, and shows the model's next text reply as the answer

#### Scenario: Several calls in one reply
- **WHEN** one model reply requests `get_user` for id 1 and `get_user` for id 2
- **THEN** both tools run, in that order, and the next request contains both results, each with its own call id

#### Scenario: Chained calls
- **WHEN** the model requests a tool, receives the result, and then requests another tool
- **THEN** the second tool also runs, and the answer is shown only when the model replies with text

### Requirement: Step limit
One question SHALL use at most 5 agent model requests. The guardrails judge request and the time spent waiting for a tool confirmation SHALL NOT count toward them. If the reply to the 5th request still asks for tools, the app SHALL stop without running them and show a "step limit reached" error. The steps already run stay visible.

#### Scenario: Model keeps calling tools
- **GIVEN** the model requests a tool in every reply
- **WHEN** the 5th reply also requests a tool
- **THEN** no 6th agent request is made, the tool is not run, and the screen shows that the agent stopped after 5 steps

#### Scenario: Answer on the last request
- **WHEN** the model's 5th reply is text
- **THEN** it is shown as the answer, with no error

#### Scenario: Judge request not counted
- **WHEN** a question passes the judge and the model then needs 5 requests to answer
- **THEN** the answer is shown, with 6 OpenAI requests in total and no step-limit error

### Requirement: A failing tool does not end the run
When a requested tool cannot be run, the app SHALL send a result describing the error to the model in place of data, and continue the run. This covers an unknown tool name, arguments that are not valid JSON or do not match the tool's parameters, and a failed data request. The step card SHALL show the error.

#### Scenario: Unknown tool
- **WHEN** the model requests a tool named `delete_user`, which is not registered
- **THEN** no tool runs, the model receives an error result saying the tool does not exist, and the run continues

#### Scenario: Invalid arguments
- **WHEN** the model requests `get_user` with `{"id":"abc"}`
- **THEN** no data request is made, the model receives an error result explaining the expected argument, and the step card shows the error

#### Scenario: Data service unreachable
- **GIVEN** the device can reach the model provider but not the data service
- **WHEN** a tool's data request fails
- **THEN** the model receives an error result, and its next reply is shown as the answer

### Requirement: Provider failures end the run
When a request to the model fails, the app SHALL end the run and show the failure with the error kinds and plain-language messages defined in `ai-error-handling`. Steps already run SHALL stay visible.

#### Scenario: Timeout on the second request
- **GIVEN** the first request asked for a tool, and the tool ran
- **WHEN** the second request to the model times out
- **THEN** the step card stays visible and the screen shows the "timeout" message with Retry

### Requirement: Retry a failed question
After a provider failure other than a missing or invalid key, or after the step limit, the user SHALL be able to retry. Retry SHALL remove the failed run's steps, run the question again from its first request, and SHALL NOT add the question a second time.

#### Scenario: Retry after a timeout
- **GIVEN** a run failed with "timeout" after one tool step
- **WHEN** the user taps Retry
- **THEN** the old step disappears, the question appears once, and the run starts again from the question

#### Scenario: Dismiss an error
- **GIVEN** an error is shown
- **WHEN** the user dismisses it
- **THEN** the error disappears and the conversation is unchanged

### Requirement: Step cards show what the agent did
Each answer SHALL be preceded by one collapsed card per tool call of its run, in order. A collapsed card SHALL show the tool name and a one-line result summary. Expanding it SHALL also show the arguments the model sent and, when the tool failed, the error.

#### Scenario: Collapsed card
- **WHEN** a run called `search_products` and the search found 3 products
- **THEN** a card above the answer shows "search_products" and a summary that says 3 products were found

#### Scenario: Expanded card
- **WHEN** the user taps that card
- **THEN** it also shows the arguments `{"query":"phone"}`

#### Scenario: Failed tool card
- **WHEN** a tool call failed
- **THEN** its card is marked as failed and its summary is the error

### Requirement: Progress while the agent runs
While a run is in progress, the screen SHALL show which tool is running or that it is waiting for the model, and Send SHALL be disabled. A step's card SHALL appear as soon as its tool finishes, before the answer arrives.

#### Scenario: Tool running
- **WHEN** the model has requested `get_user` and the tool has not finished
- **THEN** the screen shows that `get_user` is running and Send is disabled

#### Scenario: Waiting for the model
- **WHEN** a request to the model is pending
- **THEN** the screen shows that the agent is thinking

### Requirement: Follow-up questions keep the answers
Each new question SHALL be sent after the session's earlier questions and final answers, in order. Earlier tool-call and tool-result messages SHALL NOT be resent.

#### Scenario: Second question
- **GIVEN** the first question used one tool and was answered
- **WHEN** the user asks a second question
- **THEN** the first request of the new run contains the system message, the first question, the first answer and the second question, and no tool messages from the first run

### Requirement: Session-only agent conversation
The Agent conversation, including its step cards, SHALL be kept while the app process is alive, also across tab switches and rotation, and SHALL NOT be saved to storage. Clear SHALL empty it, cancel a run in progress, and drop any later result of that run.

#### Scenario: Switching tabs
- **GIVEN** the Agent conversation has an answer with step cards
- **WHEN** the user switches to Chat and back
- **THEN** the same answer and cards are shown

#### Scenario: Clear during a run
- **WHEN** the user taps Clear while a tool or model request is pending
- **THEN** the conversation is empty, and it stays empty when the pending work would have finished

### Requirement: Missing API key on the Agent tab
When no API key is configured, the Agent tab SHALL show the same missing-key explanation as Chat, and SHALL NOT make any request.

#### Scenario: No key
- **GIVEN** `OPENAI_API_KEY` is blank
- **WHEN** the user opens the Agent tab and sends a question
- **THEN** the missing-key banner is shown and neither the model provider nor the data service receives a request
