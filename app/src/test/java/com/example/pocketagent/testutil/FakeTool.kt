package com.example.pocketagent.testutil

import com.example.pocketagent.domain.agent.AgentTool
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.json.JsonObject

/** A tool for domain tests: records the arguments it got and returns what [respond] says. */
class FakeTool(
    name: String,
    override val requiresConfirmation: Boolean = false,
    private val check: (JsonObject) -> ToolOutcome.Failure? = { null },
    private val respond: suspend (JsonObject) -> ToolOutcome = { ToolOutcome.Success("""{"ok":true}""", "ok") },
) : AgentTool {
    override val definition =
        ToolDefinition(name = name, description = "Fake $name", parameters = JsonObject(emptyMap()))

    val received = mutableListOf<JsonObject>()

    override fun validate(arguments: JsonObject): ToolOutcome.Failure? = check(arguments)

    override suspend fun run(arguments: JsonObject): ToolOutcome {
        received += arguments
        return respond(arguments)
    }
}
