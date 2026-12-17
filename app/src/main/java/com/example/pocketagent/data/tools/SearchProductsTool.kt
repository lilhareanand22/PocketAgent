package com.example.pocketagent.data.tools

import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.data.remote.dummyjson.ProductDto
import com.example.pocketagent.data.remote.dummyjson.ProductSearchResponseDto
import com.example.pocketagent.domain.agent.AgentTool
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject

/**
 * `search_products(query)`: searches DummyJSON's catalog (spec agent-tools, "Search products").
 *
 * The result is the JSON of [SearchProductsResult]: products with only id, title, price,
 * category, brand, rating and stock, plus the total match count.
 */
class SearchProductsTool
    @Inject
    constructor(
        private val api: DummyJsonApi,
        private val json: Json,
    ) : AgentTool {
        override val definition =
            ToolDefinition(
                name = NAME,
                description =
                    "Search the product catalog by keyword, for example 'phone' or 'laptop'. " +
                        "Returns at most $LIMIT products with id, title, price (USD), category, brand, rating " +
                        "and stock, and the total number of matches.",
                parameters = singlePropertySchema("query", "string", "Words to search for in product titles."),
            )

        override suspend fun run(arguments: JsonObject): ToolOutcome {
            val query = (arguments["query"] as? JsonPrimitive)?.takeIf { it.isString }?.content?.trim()
            if (query.isNullOrEmpty()) return invalidArguments("A non-empty string 'query' is required.")

            return dummyJsonCall(notFound = "No products match '$query'.") {
                val response = api.searchProducts(query = query, limit = LIMIT, select = SELECT)
                val result = SearchProductsResult(total = response.total, products = response.products)
                ToolOutcome.Success(
                    content = json.encodeToString(SearchProductsResult.serializer(), result),
                    summary = response.summary(),
                )
            }
        }

        private fun ProductSearchResponseDto.summary(): String {
            val shown = products.size
            return when {
                shown == 0 -> "No products found"
                total > shown -> "Found $total products, showing $shown"
                shown == 1 -> "Found 1 product"
                else -> "Found $shown products"
            }
        }

        companion object {
            const val NAME = "search_products"

            /** At most this many products per search, to keep the result small (design D5). */
            const val LIMIT = 5
            const val SELECT = "title,price,category,brand,rating,stock"
        }
    }

/**
 * What `search_products` sends to the model. Unlike [ProductSearchResponseDto] it has no default
 * values on purpose: the shared Json does not encode defaults, so `total = 0` and an empty list
 * would be left out and a "no matches" result would reach the model as `{}`.
 */
@Serializable
data class SearchProductsResult(
    val total: Int,
    val products: List<ProductDto>,
)
