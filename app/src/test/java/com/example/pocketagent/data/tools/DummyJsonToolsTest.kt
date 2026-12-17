package com.example.pocketagent.data.tools

import com.example.pocketagent.core.network.createBaseOkHttpClient
import com.example.pocketagent.core.network.createDummyJsonOkHttpClient
import com.example.pocketagent.core.network.createJson
import com.example.pocketagent.core.network.createRetrofit
import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.domain.agent.AgentTool
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.testutil.EMPTY_SEARCH_BODY
import com.example.pocketagent.testutil.FULL_USER_BODY
import com.example.pocketagent.testutil.PRODUCT_SEARCH_BODY
import com.example.pocketagent.testutil.USER_NOT_FOUND_BODY
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.SocketEffect
import mockwebserver3.junit4.MockWebServerRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.create

/** The two DummyJSON tools against MockWebServer (spec agent-tools, design D5). */
class DummyJsonToolsTest {
    @get:Rule
    val serverRule = MockWebServerRule()
    private val server get() = serverRule.server

    private val json = createJson()

    private val api: DummyJsonApi by lazy {
        val client = createDummyJsonOkHttpClient(createBaseOkHttpClient(), loggingInterceptor = null)
        createRetrofit(server.url("/").toString(), client, json).create()
    }

    private val search by lazy { SearchProductsTool(api, json) }
    private val getUser by lazy { GetUserTool(api, json) }

    private fun enqueue(
        body: String,
        code: Int = 200,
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

    private fun ToolOutcome.content(): JsonObject {
        val text = (this as ToolOutcome.Success).content
        return json.parseToJsonElement(text).jsonObject
    }

    @Test
    fun `the definitions match the spec`() {
        val searchSchema = search.definition.parameters
        assertEquals("search_products", search.definition.name)
        assertEquals("string", searchSchema.property("query"))
        assertEquals("""["query"]""", searchSchema.getValue("required").toString())
        assertEquals("false", searchSchema.getValue("additionalProperties").toString())

        assertEquals("get_user", getUser.definition.name)
        assertEquals("integer", getUser.definition.parameters.property("id"))
        assertTrue(search.definition.description.isNotBlank() && getUser.definition.description.isNotBlank())
    }

    private fun JsonObject.property(name: String): String =
        getValue("properties")
            .jsonObject
            .getValue(name)
            .jsonObject
            .getValue("type")
            .jsonPrimitive.content

    @Test
    fun `a search returns the products, the total and a summary`() =
        runTest {
            enqueue(PRODUCT_SEARCH_BODY)

            val outcome = search.run(args("""{"query":" phone "}"""))

            val request = server.takeRequest()
            assertEquals("phone", request.url.queryParameter("q"))
            assertEquals("5", request.url.queryParameter("limit"))
            assertEquals(SearchProductsTool.SELECT, request.url.queryParameter("select"))
            val content = outcome.content()
            assertEquals(23, content.getValue("total").jsonPrimitive.int)
            val products = content.getValue("products").jsonArray.map { it.jsonObject }
            assertEquals(3, products.size)
            assertEquals(
                setOf("id", "title", "price", "category", "brand", "rating", "stock"),
                products.first().keys,
            )
            assertEquals("Found 23 products, showing 3", (outcome as ToolOutcome.Success).summary)
        }

    @Test
    fun `a search with no matches is an empty result, not an error`() =
        runTest {
            enqueue(EMPTY_SEARCH_BODY)

            val outcome = search.run(args("""{"query":"zzzz"}"""))

            assertEquals("""{"total":0,"products":[]}""", (outcome as ToolOutcome.Success).content)
            assertEquals("No products found", outcome.summary)
        }

    @Test
    fun `a blank query is invalid and makes no request`() = assertInvalid(search, """{"query":"  "}""")

    @Test
    fun `a missing query is invalid and makes no request`() = assertInvalid(search, """{}""")

    @Test
    fun `a user is returned without any sensitive field`() =
        runTest {
            enqueue(FULL_USER_BODY)

            val outcome = getUser.run(args("""{"id":5}"""))

            val request = server.takeRequest()
            assertEquals("/users/5", request.url.encodedPath)
            assertEquals(GetUserTool.SELECT, request.url.queryParameter("select"))
            val content = outcome.content()
            assertEquals(setOf("id", "firstName", "lastName", "age", "email", "company"), content.keys)
            assertEquals(setOf("name", "title"), content.getValue("company").jsonObject.keys)
            val text = (outcome as ToolOutcome.Success).content
            listOf("password", "ssn", "bank", "ip", "macAddress", "token", "emmajpass", "144-104-4462").forEach {
                assertFalse("result contains $it", text.contains(it))
            }
            assertEquals("User Emma Miller", outcome.summary)
        }

    @Test
    fun `an unknown user is not found and names the id`() =
        runTest {
            enqueue(USER_NOT_FOUND_BODY, code = 404)

            val outcome = getUser.run(args("""{"id":999}""")) as ToolOutcome.Failure

            assertEquals(ToolErrorKind.NOT_FOUND, outcome.kind)
            assertTrue(outcome.message.contains("999"))
        }

    @Test
    fun `id 0 is invalid`() = assertInvalid(getUser, """{"id":0}""")

    @Test
    fun `an id given as a string is invalid`() = assertInvalid(getUser, """{"id":"5"}""")

    @Test
    fun `a fractional id is invalid`() = assertInvalid(getUser, """{"id":5.5}""")

    @Test
    fun `a missing id is invalid`() = assertInvalid(getUser, """{}""")

    @Test
    fun `a server error is data service unavailable`() =
        runTest {
            enqueue("""{"message":"boom"}""", code = 500)

            assertUnavailable(getUser.run(args("""{"id":5}""")))
        }

    @Test
    fun `a dropped connection is data service unavailable`() =
        runTest {
            server.enqueue(MockResponse.Builder().onRequestStart(SocketEffect.CloseSocket()).build())

            assertUnavailable(search.run(args("""{"query":"phone"}""")))
        }

    private fun assertUnavailable(outcome: ToolOutcome) {
        val failure = outcome as ToolOutcome.Failure
        assertEquals(ToolErrorKind.UNAVAILABLE, failure.kind)
        assertEquals(DATA_SERVICE_UNAVAILABLE, failure.message)
    }

    private fun assertInvalid(
        tool: AgentTool,
        arguments: String,
    ) = runTest {
        val outcome = tool.run(args(arguments)) as ToolOutcome.Failure

        assertEquals(ToolErrorKind.INVALID_ARGUMENTS, outcome.kind)
        assertEquals("no request is made", 0, server.requestCount)
    }
}
