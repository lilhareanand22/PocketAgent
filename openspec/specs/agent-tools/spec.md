# agent-tools Specification

## Purpose

Defines the tools the agent can call: each tool's name, description and parameters as the model sees them, the data request it makes, what its result contains, and how invalid input and remote failures are reported back to the model.

## Requirements

### Requirement: Registered tools
The agent SHALL offer exactly two tools in this phase: `search_products` and `get_user`. Both SHALL be read-only. Each SHALL be described to the model by its name, a description of when to use it, and a JSON Schema of its parameters that lists the required ones and rejects extra properties.

#### Scenario: Tool definitions in the request
- **WHEN** an agent request is sent
- **THEN** it lists `search_products` with one required string parameter `query`, and `get_user` with one required integer parameter `id`, each with a description

#### Scenario: Unregistered name
- **WHEN** the model asks for any other tool name
- **THEN** it is handled as an unknown tool and no data request is made

### Requirement: Search products
`search_products` SHALL search the DummyJSON product catalog for its `query` and return at most 5 matching products. Each product SHALL include its id, title, price, category, brand, rating and stock, and the result SHALL include the total number of matches. A search with no matches SHALL return an empty list and a total of 0, not an error.

#### Scenario: Matches found
- **WHEN** the model calls `search_products` with `{"query":"phone"}`
- **THEN** DummyJSON is asked for products matching "phone", limited to 5, and the result lists at most 5 products with the listed fields and the total match count

#### Scenario: No matches
- **WHEN** the query matches nothing
- **THEN** the result has an empty product list and a total of 0, and the step summary says no products were found

#### Scenario: Blank query
- **WHEN** the model calls `search_products` with `{"query":"  "}`
- **THEN** no data request is made and an invalid-arguments error is returned

### Requirement: Get a user
`get_user` SHALL fetch the DummyJSON user with the given positive integer `id`. Its result SHALL contain only the user's id, first name, last name, age, email and company name and job title.

#### Scenario: Existing user
- **WHEN** the model calls `get_user` with `{"id":5}`
- **THEN** the result contains that user's id, first name, last name, age, email, company name and job title, and nothing else

#### Scenario: Unknown user
- **WHEN** DummyJSON answers 404 for the id
- **THEN** the tool returns a "not found" error that names the id

#### Scenario: Invalid id
- **WHEN** the model calls `get_user` with `{"id":0}`, `{"id":"5"}` or `{}`
- **THEN** no data request is made and an invalid-arguments error says a positive integer `id` is required

### Requirement: Sensitive fields are never returned
Tool results SHALL NOT contain passwords, social security numbers, bank or card details, IP or MAC addresses, or authentication tokens, even though the data service has such fields for its sample users.

#### Scenario: User result checked
- **WHEN** `get_user` returns a user
- **THEN** its result has none of the fields `password`, `ssn`, `bank`, `ip`, `macAddress` or `token`

### Requirement: Tool failures are reported as results
A tool SHALL NOT crash the app or end the run when it fails. It SHALL return a short error result naming the problem, either "invalid arguments", "not found" or "data service unavailable", without stack traces or raw response bodies.

#### Scenario: Data service offline
- **WHEN** the DummyJSON request fails because of a connection failure or timeout
- **THEN** the tool returns a "data service unavailable" error

#### Scenario: Data service server error
- **WHEN** DummyJSON answers with HTTP 5xx
- **THEN** the tool returns a "data service unavailable" error

### Requirement: Data requests carry no secrets
Requests to the data service SHALL NOT contain the OpenAI API key or any `Authorization` header.

#### Scenario: Tool request headers
- **WHEN** a tool sends its DummyJSON request
- **THEN** the request has no `Authorization` header
