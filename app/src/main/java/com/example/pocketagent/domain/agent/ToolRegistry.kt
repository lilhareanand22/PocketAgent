package com.example.pocketagent.domain.agent

import com.example.pocketagent.domain.model.ToolCall
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import javax.inject.Inject

/**
 * Every tool the agent may call, and the one safe way to run one (Phase 4, design D4).
 *
 * Hilt fills [tools] from all `@IntoSet` bindings. Whatever the model sends, [run] returns a
 * [ToolOutcome] and never throws (except for cancellation), so no tool call can crash a run.
 */
class ToolRegistry
    @Inject
    constructor(
        tools: Set<@JvmSuppressWildcards AgentTool>,
    ) {
        private val toolsByName: Map<String, AgentTool> = tools.associateBy { it.definition.name }

        /** The tool definitions sent with every request, sorted by name so requests are stable. */
        val definitions: List<ToolDefinition> = tools.map { it.definition }.sortedBy { it.name }

        /** Runs [call] with the tool it names, or explains to the model why that is not possible. */
        suspend fun run(call: ToolCall): ToolOutcome {
            val tool = toolsByName[call.name]
            val arguments = parseArguments(call.arguments)
            return when {
                tool == null -> {
                    ToolOutcome.Failure(ToolErrorKind.UNKNOWN_TOOL, "There is no tool named '${call.name}'.")
                }

                arguments == null -> {
                    ToolOutcome.Failure(ToolErrorKind.INVALID_ARGUMENTS, "The arguments must be a JSON object.")
                }

                else -> {
                    runSafely(tool, arguments)
                }
            }
        }

        // Catching Exception is deliberate: a bug in one tool must become a tool error the model
        // can read, not a crash. CancellationException is rethrown so Clear still stops the run.
        @Suppress("TooGenericExceptionCaught")
        private suspend fun runSafely(
            tool: AgentTool,
            arguments: JsonObject,
        ): ToolOutcome =
            try {
                tool.run(arguments)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                val name = tool.definition.name
                ToolOutcome.Failure(ToolErrorKind.UNAVAILABLE, "The tool '$name' failed unexpectedly.")
            }

        /** The model writes arguments as JSON text, which may be invalid or not an object. */
        private fun parseArguments(text: String): JsonObject? =
            try {
                Json.parseToJsonElement(text) as? JsonObject
            } catch (_: SerializationException) {
                null
            }
    }
