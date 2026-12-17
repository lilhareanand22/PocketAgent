package com.example.pocketagent.domain.agent

import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.json.JsonObject

/**
 * A function the model can ask the app to run (Phase 4, design D4).
 *
 * Implementations live in `data.tools` (a Konsist rule checks it) and are registered with
 * `@Binds @IntoSet`, so adding a tool never changes the agent loop.
 */
interface AgentTool {
    /** The name, description and parameter schema the model sees. */
    val definition: ToolDefinition

    /**
     * Runs the tool with already-parsed [arguments]. Must not throw for bad input or a failed
     * data request: those are a [ToolOutcome.Failure]. May throw `CancellationException`.
     */
    suspend fun run(arguments: JsonObject): ToolOutcome
}
