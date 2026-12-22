package com.example.pocketagent.data.tools

import com.example.pocketagent.data.remote.dummyjson.AddToCartRequestDto
import com.example.pocketagent.data.remote.dummyjson.CartDto
import com.example.pocketagent.data.remote.dummyjson.CartLineRequestDto
import com.example.pocketagent.data.remote.dummyjson.CartProductDto
import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.domain.agent.AgentTool
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/**
 * `add_to_cart(userId, productId, quantity)`: the agent's only tool that changes data (Phase 6,
 * design D5; spec agent-tools, "Add to cart"). It is marked [requiresConfirmation], so the loop
 * asks the user before every call. DummyJSON only simulates the cart: nothing is stored.
 *
 * The limits in [validate] are the app's, not the model's: a prompt cannot raise the quantity.
 */
class AddToCartTool
    @Inject
    constructor(
        private val api: DummyJsonApi,
        private val json: Json,
    ) : AgentTool {
        override val definition =
            ToolDefinition(
                name = NAME,
                description =
                    "Add a product to a user's cart. This changes data, so the user is asked to approve it. " +
                        "Look up the product and user ids first; never guess them.",
                parameters =
                    objectSchema(
                        listOf(
                            SchemaProperty(USER_ID, "integer", "The user's id, a positive whole number."),
                            SchemaProperty(PRODUCT_ID, "integer", "The product's id, a positive whole number."),
                            SchemaProperty(QUANTITY, "integer", "How many to add, from 1 to $MAX_QUANTITY."),
                        ),
                    ),
            )

        override val requiresConfirmation: Boolean = true

        override fun validate(arguments: JsonObject): ToolOutcome.Failure? {
            val problem =
                when {
                    !arguments.isAtLeastOne(USER_ID) -> {
                        "'$USER_ID' must be a whole number of at least 1."
                    }

                    !arguments.isAtLeastOne(PRODUCT_ID) -> {
                        "'$PRODUCT_ID' must be a whole number of at least 1."
                    }

                    arguments.wholeNumber(QUANTITY) !in 1..MAX_QUANTITY -> {
                        "'$QUANTITY' must be a whole number from 1 to $MAX_QUANTITY."
                    }

                    else -> {
                        null
                    }
                }
            return problem?.let(::invalidArguments)
        }

        override suspend fun run(arguments: JsonObject): ToolOutcome {
            validate(arguments)?.let { return it }
            val userId = requireNotNull(arguments.wholeNumber(USER_ID))
            val productId = requireNotNull(arguments.wholeNumber(PRODUCT_ID))
            val quantity = requireNotNull(arguments.wholeNumber(QUANTITY))

            return dummyJsonCall(notFound = "User $userId was not found.") {
                val cart = api.addToCart(AddToCartRequestDto(userId, listOf(CartLineRequestDto(productId, quantity))))
                // DummyJSON answers 201 for an unknown product too, with the product left out.
                val line = cart.products.firstOrNull { it.id == productId }
                if (line == null) {
                    ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "Product $productId was not found.")
                } else {
                    ToolOutcome.Success(
                        content = json.encodeToString(AddToCartResult.serializer(), cart.toResult(line)),
                        summary = "Added ${line.quantity} × ${line.title} to cart ${cart.id}",
                    )
                }
            }
        }

        private fun JsonObject.isAtLeastOne(name: String): Boolean = (wholeNumber(name) ?: 0) >= 1

        private fun CartDto.toResult(line: CartProductDto) =
            AddToCartResult(
                cartId = id,
                userId = userId,
                product = AddedProduct(line.id, line.title, line.price, line.quantity, line.total),
                cartTotal = total,
            )

        companion object {
            const val NAME = "add_to_cart"
            const val MAX_QUANTITY = 5
            private const val USER_ID = "userId"
            private const val PRODUCT_ID = "productId"
            private const val QUANTITY = "quantity"
        }
    }

/** What the model reads after a product was added: only these fields, never thumbnails or discounts. */
@Serializable
internal data class AddToCartResult(
    val cartId: Int,
    val userId: Int,
    val product: AddedProduct,
    val cartTotal: Double,
)

@Serializable
internal data class AddedProduct(
    val id: Int,
    val title: String,
    val price: Double,
    val quantity: Int,
    val total: Double,
)
