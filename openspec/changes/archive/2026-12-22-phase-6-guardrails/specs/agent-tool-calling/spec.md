# Spec Delta

## MODIFIED Requirements

### Requirement: Ask the agent a question
When the user submits a non-empty question on the Agent tab, the app SHALL add it to the conversation as a user message, clear the input, and check it with the input guardrails (spec `agent-guardrails`). Only if it passes SHALL it be sent to the configured model together with the definitions of every registered tool. Empty or blank questions SHALL NOT be sent.

#### Scenario: Question sent with the tools
- **GIVEN** an API key is configured
- **WHEN** the user enters "Find me a phone", taps Send, and the question passes the guardrails
- **THEN** the conversation shows "Find me a phone", the input is empty, and the agent request contains a fixed agent system message, the question, and the definitions of `search_products`, `get_user` and `add_to_cart`

#### Scenario: Blank question
- **WHEN** the input is empty or only whitespace
- **THEN** Send is disabled and no request is made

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
