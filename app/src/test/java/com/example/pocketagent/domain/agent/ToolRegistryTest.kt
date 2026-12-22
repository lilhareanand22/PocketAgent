package com.example.pocketagent.domain.agent

import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolPolicy
import com.example.pocketagent.domain.usecase.toModelContent
import com.example.pocketagent.testutil.FakeTool
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolRegistryTest {
    private val search = FakeTool("search_products")
    private val user = FakeTool("get_user")
    private val registry = ToolRegistry(setOf(user, search))

    private fun call(
        name: String,
        arguments: String = "{}",
    ) = ToolCall(id = "call_1", name = name, arguments = arguments)

    @Test
    fun `definitions are sorted by name`() {
        assertEquals(listOf("get_user", "search_products"), registry.definitions.map { it.name })
    }

    @Test
    fun `runs the named tool with the parsed arguments`() =
        runTest {
            val outcome = registry.run(call("search_products", """{"query":"phone"}"""))

            assertEquals(ToolOutcome.Success("""{"ok":true}""", "ok"), outcome)
            assertEquals(JsonPrimitive("phone"), search.received.single()["query"])
            assertTrue(user.received.isEmpty())
        }

    @Test
    fun `an unregistered name is an unknown tool`() =
        runTest {
            val outcome = registry.run(call("delete_user")) as ToolOutcome.Failure

            assertEquals(ToolErrorKind.UNKNOWN_TOOL, outcome.kind)
            assertTrue(outcome.message.contains("delete_user"))
        }

    @Test
    fun `arguments that are not JSON are invalid`() = assertInvalidArguments("{not json")

    @Test
    fun `arguments that are a JSON array are invalid`() = assertInvalidArguments("[1, 2]")

    @Test
    fun `empty arguments are invalid`() = assertInvalidArguments("")

    @Test
    fun `a tool's own failure is returned as it is`() =
        runTest {
            val failure = ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "User 9 was not found.")
            val registry = ToolRegistry(setOf(FakeTool("get_user") { failure }))

            assertEquals(failure, registry.run(call("get_user")))
        }

    @Test
    fun `an unexpected exception becomes unavailable`() =
        runTest {
            val registry = ToolRegistry(setOf(FakeTool("get_user") { error("bug") }))

            val outcome = registry.run(call("get_user")) as ToolOutcome.Failure

            assertEquals(ToolErrorKind.UNAVAILABLE, outcome.kind)
        }

    @Test(expected = CancellationException::class)
    fun `cancellation is rethrown`() =
        runTest {
            val registry = ToolRegistry(setOf(FakeTool("get_user") { throw CancellationException("cleared") }))

            registry.run(call("get_user"))
        }

    private fun assertInvalidArguments(arguments: String) =
        runTest {
            val outcome = registry.run(call("get_user", arguments)) as ToolOutcome.Failure

            assertEquals(ToolErrorKind.INVALID_ARGUMENTS, outcome.kind)
            assertTrue(user.received.isEmpty())
        }

    private val tooMany = ToolOutcome.Failure(ToolErrorKind.INVALID_ARGUMENTS, "'quantity' must be 1 to 5.")
    private val cart =
        FakeTool("add_to_cart", requiresConfirmation = true, check = { args -> tooMany.takeIf { "quantity" in args } })
    private val withCart = ToolRegistry(setOf(user, search, cart))

    @Test
    fun `precheck reports an unknown tool and arguments that are not an object`() {
        assertEquals(ToolErrorKind.UNKNOWN_TOOL, registry.precheck(call("delete_user"))?.kind)
        assertEquals(ToolErrorKind.INVALID_ARGUMENTS, registry.precheck(call("get_user", "[1]"))?.kind)
        assertNull(registry.precheck(call("get_user", """{"id":1}""")))
    }

    @Test
    fun `precheck reports the tool's own argument check, and run returns it without running`() =
        runTest {
            assertEquals(tooMany, withCart.precheck(call("add_to_cart", """{"quantity":50}""")))

            assertEquals(tooMany, withCart.run(call("add_to_cart", """{"quantity":50}""")))
            assertTrue(cart.received.isEmpty())
        }

    @Test
    fun `only tools that change data require confirmation`() {
        assertTrue(withCart.requiresConfirmation("add_to_cart"))
        assertFalse(withCart.requiresConfirmation("get_user"))
        assertFalse(withCart.requiresConfirmation("delete_user"))
    }

    @Test
    fun `policies list every tool by name with its confirmation flag`() {
        assertEquals(
            listOf(
                ToolPolicy("add_to_cart", true),
                ToolPolicy("get_user", false),
                ToolPolicy("search_products", false),
            ),
            withCart.policies,
        )
    }

    @Test
    fun `a denial is sent to the model as denied_by_user`() {
        val denied = ToolOutcome.Failure(ToolErrorKind.DENIED_BY_USER, "The user denied this action.")

        assertEquals("""{"error":"denied_by_user","message":"The user denied this action."}""", denied.toModelContent())
    }
}
