package com.example.pocketagent.data.remote.dummyjson

import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createDummyJsonOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createRetrofit
import com.example.pocketagent.testutil.CART_ADDED_BODY
import com.example.pocketagent.testutil.CART_NO_PRODUCT_BODY
import com.example.pocketagent.testutil.FULL_USER_BODY
import com.example.pocketagent.testutil.PRODUCT_SEARCH_BODY
import kotlinx.coroutines.test.runTest
import mockwebserver3.MockResponse
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/** The DummyJSON wire format against MockWebServer, with the app's own client (design D7). */
class DummyJsonApiTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val api: DummyJsonApi by lazy {
        val client = createDummyJsonOkHttpClient(createBaseOkHttpClient(), loggingInterceptor = null)
        createRetrofit(server.url("/").toString(), client, createJson()).create()
    }

    private fun enqueue(body: String) {
        server.enqueue(
            MockResponse
                .Builder()
                .addHeader("Content-Type", "application/json")
                .body(body)
                .build(),
        )
    }

    @Test
    fun `product search sends the query, limit and select, without an Authorization header`() =
        runTest {
            enqueue(PRODUCT_SEARCH_BODY)

            api.searchProducts(query = "iPhone 9", limit = 5, select = "title,price")

            val request = server.takeRequest()
            assertEquals("/products/search", request.url.encodedPath)
            assertEquals("iPhone 9", request.url.queryParameter("q"))
            assertEquals("5", request.url.queryParameter("limit"))
            assertEquals("title,price", request.url.queryParameter("select"))
            assertNull(request.headers["Authorization"])
        }

    @Test
    fun `a recorded search response parses`() =
        runTest {
            enqueue(PRODUCT_SEARCH_BODY)

            val response = api.searchProducts("phone", 5, "title")

            assertEquals(23, response.total)
            assertEquals(listOf(101, 104, 121), response.products.map { it.id })
            val expected = ProductDto(101, "Apple AirPods Max Silver", 549.99, "mobile-accessories", "Apple", 3.47, 59)
            assertEquals(expected, response.products.first())
        }

    @Test
    fun `get user puts the id in the path and sends select`() =
        runTest {
            enqueue(FULL_USER_BODY)

            val user = api.getUser(id = 5, select = "firstName,lastName")

            val request = server.takeRequest()
            assertEquals("/users/5", request.url.encodedPath)
            assertEquals("firstName,lastName", request.url.queryParameter("select"))
            assertNull(request.headers["Authorization"])
            assertEquals(CompanyDto(name = "Graham - Gulgowski", title = "Quality Assurance Engineer"), user.company)
        }

    @Test
    fun `add to cart posts the user and product as JSON`() =
        runTest {
            enqueue(CART_ADDED_BODY)

            api.addToCart(AddToCartRequestDto(userId = 5, products = listOf(CartLineRequestDto(id = 78, quantity = 1))))

            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/carts/add", request.url.encodedPath)
            assertEquals("""{"userId":5,"products":[{"id":78,"quantity":1}]}""", request.body!!.utf8())
            assertNull(request.headers["Authorization"])
        }

    @Test
    fun `a recorded cart response parses without its thumbnail and discounts`() =
        runTest {
            enqueue(CART_ADDED_BODY)

            val cart = api.addToCart(AddToCartRequestDto(5, listOf(CartLineRequestDto(78, 1))))

            val title = "Apple MacBook Pro 14 Inch Space Grey"
            val line = CartProductDto(78, title, 1999.99, quantity = 1, total = 1999.99)
            assertEquals(CartDto(id = 209, userId = 5, products = listOf(line), total = 1999.99), cart)
        }

    @Test
    fun `a cart without the product parses as an empty product list`() =
        runTest {
            enqueue(CART_NO_PRODUCT_BODY)

            val cart = api.addToCart(AddToCartRequestDto(5, listOf(CartLineRequestDto(99999, 1))))

            assertEquals(emptyList<CartProductDto>(), cart.products)
        }
}
