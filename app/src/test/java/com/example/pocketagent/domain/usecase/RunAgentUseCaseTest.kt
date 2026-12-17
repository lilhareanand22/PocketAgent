package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.agent.ToolRegistry
import com.example.pocketagent.domain.model.AgentEvent
import com.example.pocketagent.domain.model.AgentFailure
import com.example.pocketagent.domain.model.AgentMessage
import com.example.pocketagent.domain.model.AgentPrompts
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import com.example.pocketagent.domain.model.ToolStep
import com.example.pocketagent.domain.repository.AIRepository
import com.example.pocketagent.testutil.FakeTool
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RunAgentUseCaseTest {
    private val repository = mockk<AIRepository>()
    private val search = FakeTool("search_products") { ToolOutcome.Success("""{"total":1}""", "Found 1 product") }
    private val getUser = FakeTool("get_user") { args -> ToolOutcome.Success("""{"id":${args["id"]}}""", "User") }
    private val registry = ToolRegistry(setOf(search, getUser))
    private val runAgent = RunAgentUseCase(repository, registry)

    /** Every message list the repository was sent, one per model request. */
    private val requests = mutableListOf<List<AgentMessage>>()

    private val question = AgentMessage.User("Who is user 1?")
    private val system = AgentMessage.System(AgentPrompts.SYSTEM)

    private fun replies(vararg results: AiResult<AgentMessage.Assistant>) {
        coEvery { repository.completeWithTools(capture(requests), registry.definitions) } returnsMany results.toList()
    }

    private fun answer(text: String) = AiResult.Success(AgentMessage.Assistant(text = text))

    private fun calls(vararg calls: ToolCall) = AiResult.Success(AgentMessage.Assistant(null, calls.toList()))

    private fun call(
        id: String,
        name: String = "get_user",
        arguments: String = """{"id":1}""",
    ) = ToolCall(id, name, arguments)

    @Test
    fun `a text reply is the answer`() =
        runTest {
            replies(answer("I can look up products and users."))

            val events = runAgent(listOf(question)).toList()

            assertEquals(listOf(AgentEvent.Thinking, AgentEvent.Answered("I can look up products and users.")), events)
            assertEquals(listOf(system, question), requests.single())
        }

    @Test
    fun `a tool call is run and its result is sent back with the call id`() =
        runTest {
            val first = call("call_1")
            replies(calls(first), answer("User 1 is Emily."))

            val events = runAgent(listOf(question)).toList()

            val step = ToolStep(first, ToolOutcome.Success("""{"id":1}""", "User"))
            assertEquals(
                listOf(
                    AgentEvent.Thinking,
                    AgentEvent.ToolStarted(first),
                    AgentEvent.ToolFinished(step),
                    AgentEvent.Thinking,
                    AgentEvent.Answered("User 1 is Emily."),
                ),
                events,
            )
            assertEquals(
                listOf(
                    system,
                    question,
                    AgentMessage.Assistant(text = null, toolCalls = listOf(first)),
                    AgentMessage.ToolResult(callId = "call_1", content = """{"id":1}"""),
                ),
                requests[1],
            )
        }

    @Test
    fun `several calls in one reply run in order, each result with its own id`() =
        runTest {
            val twoCalls = calls(call("a", arguments = """{"id":1}"""), call("b", arguments = """{"id":2}"""))
            replies(twoCalls, answer("Both."))

            runAgent(listOf(question)).toList()

            assertEquals(listOf(JsonPrimitive(1), JsonPrimitive(2)), getUser.received.map { it["id"] })
            val results = requests[1].filterIsInstance<AgentMessage.ToolResult>()
            assertEquals(listOf("a" to """{"id":1}""", "b" to """{"id":2}"""), results.map { it.callId to it.content })
        }

    @Test
    fun `chained calls run until the model answers`() =
        runTest {
            replies(
                calls(call("a", name = "search_products", arguments = """{"query":"phone"}""")),
                calls(call("b")),
                answer("Done."),
            )

            val events = runAgent(listOf(question)).toList()

            assertEquals(2, events.filterIsInstance<AgentEvent.ToolFinished>().size)
            assertEquals(AgentEvent.Answered("Done."), events.last())
            assertEquals(3, requests.size)
        }

    @Test
    fun `an answer on the fifth request is shown`() =
        runTest {
            replies(calls(call("1")), calls(call("2")), calls(call("3")), calls(call("4")), answer("Finally."))

            val events = runAgent(listOf(question)).toList()

            assertEquals(AgentEvent.Answered("Finally."), events.last())
            assertEquals(RunAgentUseCase.MAX_MODEL_REQUESTS, requests.size)
        }

    @Test
    fun `tool calls on the fifth reply stop the run without running them`() =
        runTest {
            replies(calls(call("1")), calls(call("2")), calls(call("3")), calls(call("4")), calls(call("5")))

            val events = runAgent(listOf(question)).toList()

            assertEquals(AgentEvent.Failed(AgentFailure.StepLimitReached(5)), events.last())
            assertEquals(4, getUser.received.size)
            assertTrue(events.none { it == AgentEvent.ToolStarted(call("5")) })
            coVerify(exactly = 5) { repository.completeWithTools(any(), any()) }
        }

    @Test
    fun `an unknown tool is reported to the model and the run continues`() =
        runTest {
            replies(calls(call("x", name = "delete_user")), answer("I cannot delete users."))

            val events = runAgent(listOf(question)).toList()

            val finished = events.filterIsInstance<AgentEvent.ToolFinished>().single()
            assertEquals(ToolErrorKind.UNKNOWN_TOOL, (finished.step.outcome as ToolOutcome.Failure).kind)
            val result = requests[1].last() as AgentMessage.ToolResult
            assertTrue(result.content.startsWith("""{"error":"unknown_tool","message":"""))
            assertEquals(AgentEvent.Answered("I cannot delete users."), events.last())
        }

    @Test
    fun `a failing tool is reported to the model and the run continues`() =
        runTest {
            val notFound = ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, "User 999 was not found.")
            val failing = FakeTool("get_user") { notFound }
            val registry = ToolRegistry(setOf(failing))
            coEvery { repository.completeWithTools(capture(requests), any()) } returnsMany
                listOf(calls(call("a", arguments = """{"id":999}""")), answer("No such user."))

            val events = RunAgentUseCase(repository, registry)(listOf(question)).toList()

            val result = requests[1].last() as AgentMessage.ToolResult
            assertEquals("""{"error":"not_found","message":"User 999 was not found."}""", result.content)
            assertEquals(AgentEvent.Answered("No such user."), events.last())
        }

    @Test
    fun `a provider failure after a step ends the run with that error`() =
        runTest {
            replies(calls(call("a")), AiResult.Failure(AiError.Timeout))

            val events = runAgent(listOf(question)).toList()

            assertEquals(1, events.filterIsInstance<AgentEvent.ToolFinished>().size)
            assertEquals(AgentEvent.Failed(AgentFailure.Provider(AiError.Timeout)), events.last())
        }

    @Test
    fun `a history that does not end with a question makes no request`() =
        runTest {
            val events = runAgent(listOf(question, AgentMessage.Assistant("Hi"))).toList()

            val failure = (events.single() as AgentEvent.Failed).failure as AgentFailure.Provider
            assertTrue(failure.error is AiError.InvalidResponse)
            coVerify(exactly = 0) { repository.completeWithTools(any(), any()) }
        }

    @Test
    fun `a blank question makes no request`() =
        runTest {
            runAgent(listOf(AgentMessage.User("  "))).toList()

            coVerify(exactly = 0) { repository.completeWithTools(any(), any()) }
        }

    @Test
    fun `the system message comes first and the tools are sent with every request`() =
        runTest {
            val earlier = listOf(AgentMessage.User("Hi"), AgentMessage.Assistant("Hello!"))
            replies(calls(call("a")), answer("Done."))

            runAgent(earlier + question).toList()

            assertEquals(listOf(system) + earlier + question, requests[0])
            coVerify(exactly = 2) { repository.completeWithTools(any(), registry.definitions) }
            assertEquals(listOf("get_user", "search_products"), registry.definitions.map { it.name })
        }
}
