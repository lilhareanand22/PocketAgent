# Spec Delta

## MODIFIED Requirements

### Requirement: Registered tools
The agent SHALL offer exactly three tools: `search_products`, `get_user` and `add_to_cart`. `search_products` and `get_user` SHALL be read-only; `add_to_cart` changes data and SHALL be marked sensitive. Each SHALL be described to the model by its name, a description of when to use it, and a JSON Schema of its parameters that lists the required ones and rejects extra properties.

#### Scenario: Tool definitions in the request
- **WHEN** an agent request is sent
- **THEN** it lists `search_products` with one required string parameter `query`, `get_user` with one required integer parameter `id`, and `add_to_cart` with required integer parameters `userId`, `productId` and `quantity`, each with a description

#### Scenario: Unregistered name
- **WHEN** the model asks for any other tool name
- **THEN** it is handled as an unknown tool and no data request is made

## ADDED Requirements

### Requirement: Add to cart
`add_to_cart` SHALL add `quantity` of the product `productId` to a new cart for the user `userId` through DummyJSON's simulated cart endpoint, which returns the cart but stores nothing. The result SHALL contain the cart id, the user id, and for the product its id, title, price, quantity and line total, plus the cart total.

#### Scenario: Product added
- **WHEN** the approved call is `{"userId":5,"productId":78,"quantity":1}`
- **THEN** DummyJSON receives a cart for user 5 with product 78 and quantity 1, and the result contains the cart id, user 5, the product's id, title, price, quantity and total, and the cart total

#### Scenario: Unknown user
- **WHEN** DummyJSON answers 404 because the user does not exist
- **THEN** the tool returns a not-found error naming the user id

#### Scenario: Unknown product
- **WHEN** DummyJSON returns a cart with no products because the product does not exist
- **THEN** the tool returns a not-found error naming the product id

### Requirement: Add-to-cart argument limits
`userId` and `productId` SHALL be whole numbers of at least 1, and `quantity` a whole number from 1 to 5. Any other value SHALL be an invalid-arguments error, with no data request and no confirmation.

#### Scenario: Invalid quantity
- **WHEN** the call has `"quantity":0`, `"quantity":6` or `"quantity":"2"`
- **THEN** no data request is made and an invalid-arguments error says quantity must be a whole number from 1 to 5

#### Scenario: Invalid id
- **WHEN** the call has `"userId":0` or `"productId":-3`
- **THEN** no data request is made and an invalid-arguments error names the field
