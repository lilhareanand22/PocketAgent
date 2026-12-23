package com.example.pocketagent.data.tools

import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createDummyJsonOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createRetrofit
import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.testutil.CART_ADDED_BODY
import com.example.pocketagent.testutil.CART_NO_PRODUCT_BODY
import com.example.pocketagent.testutil.CART_USER_NOT_FOUND_BODY
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/** `add_to_cart` against MockWebServer (Phase 6, design D5; specs "Add to cart", "Add-to-cart argument limits"). */
class AddToCartToolTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()

    private val tool by lazy {
        val client = createDummyJsonOkHttpClient(createBaseOkHttpClient(), loggingInterceptor = null)
        AddToCartTool(createRetrofit(server.url("/").toString(), client, json).create<DummyJsonApi>(), json)
    }

    private fun enqueue(
        body: String,
        code: Int = 201,
    ) {
        server.enqueue(
            MockResponse
                .Builder()
                .code(code)
                .addHeader("Content-Type", "application/json")
                .body(body)
                .build(),
        )
    }

    private fun args(text: String): JsonObject = json.parseToJsonElement(text).jsonObject

    private val valid = """{"userId":5,"productId":78,"quantity":1}"""

    @Test
    fun `the definition has three required integers, and the tool needs confirmation`() {
        val schema = tool.definition.parameters
        val properties = schema.getValue("properties").jsonObject

        assertEquals("add_to_cart", tool.definition.name)
        listOf("userId", "productId", "quantity").forEach {
            assertEquals(
                "integer",
                properties
                    .getValue(it)
                    .jsonObject
                    .getValue("type")
                    .jsonPrimitive.content,
            )
        }
        val required = schema.getValue("required").jsonArray.map { it.jsonPrimitive.content }
        assertEquals(listOf("userId", "productId", "quantity"), required)
        assertEquals("false", schema.getValue("additionalProperties").toString())
        assertTrue(tool.requiresConfirmation)
    }

    @Test
    fun `an added product returns the cart, the product line and a summary`() =
        runTest {
            enqueue(CART_ADDED_BODY)

            val outcome = tool.run(args(valid)) as ToolOutcome.Success

            assertEquals(
                """{"cartId":209,"userId":5,"product":{"id":78,"title":"Apple MacBook Pro 14 Inch Space Grey",""" +
                    """"price":1999.99,"quantity":1,"total":1999.99},"cartTotal":1999.99}""",
                outcome.content,
            )
            assertEquals("Added 1 × Apple MacBook Pro 14 Inch Space Grey to cart 209", outcome.summary)
            assertEquals("""{"userId":5,"products":[{"id":78,"quantity":1}]}""", server.takeRequest().body!!.utf8())
        }

    @Test
    fun `an unknown user is not found and names the user`() =
        runTest {
            enqueue(CART_USER_NOT_FOUND_BODY, code = 404)

            assertEquals(
                ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "User 999 was not found."),
                tool.run(args("""{"userId":999,"productId":78,"quantity":1}""")),
            )
        }

    @Test
    fun `an unknown product is not found and names the product`() =
        runTest {
            enqueue(CART_NO_PRODUCT_BODY)

            assertEquals(
                ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "Product 99999 was not found."),
                tool.run(args("""{"userId":5,"productId":99999,"quantity":1}""")),
            )
        }

    @Test
    fun `a server error and a dropped connection are data service unavailable`() =
        runTest {
            enqueue("""{"message":"boom"}""", code = 500)
            assertEquals(ToolErrorKind.UNAVAILABLE, (tool.run(args(valid)) as ToolOutcome.Failure).kind)

            server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())
            assertEquals(ToolErrorKind.UNAVAILABLE, (tool.run(args(valid)) as ToolOutcome.Failure).kind)
        }

    @Test
    fun `quantities outside 1 to 5 or not whole numbers are invalid and make no request`() =
        runTest {
            listOf("0", "6", "\"2\"", "1.5").forEach { quantity ->
                val arguments = args("""{"userId":5,"productId":78,"quantity":$quantity}""")
                val failure = tool.validate(arguments)

                assertEquals(quantity, ToolErrorKind.INVALID_ARGUMENTS, failure?.kind)
                assertEquals("'quantity' must be a whole number from 1 to 5.", failure?.message)
                assertEquals(failure, tool.run(arguments))
            }
            assertEquals(0, server.requestCount)
        }

    @Test
    fun `ids below 1 are invalid, the message names the field, and no request is made`() =
        runTest {
            assertEquals(
                "'userId' must be a whole number of at least 1.",
                tool.validate(args("""{"userId":0,"productId":78,"quantity":1}"""))?.message,
            )
            val negative = tool.run(args("""{"userId":5,"productId":-3,"quantity":1}""")) as ToolOutcome.Failure
            assertEquals("'productId' must be a whole number of at least 1.", negative.message)
            assertEquals(null, tool.validate(args(valid)))
            assertEquals(0, server.requestCount)
        }
}
