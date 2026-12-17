package com.example.pocketagent.data.tools

import com.example.pocketagent.data.remote.dummyjson.DummyJsonApi
import com.example.pocketagent.data.remote.dummyjson.UserDto
import com.example.pocketagent.domain.agent.AgentTool
import com.example.pocketagent.domain.model.ToolDefinition
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import javax.inject.Inject

/**
 * `get_user(id)`: one DummyJSON user's public profile (spec agent-tools, "Get a user").
 *
 * The result is the JSON of [UserDto], which models only id, name, age, email and the company's
 * name and job title. DummyJSON's sample password, SSN, bank card, IP and token are never read
 * into it, so they cannot reach the model; `select` only keeps the response small.
 */
class GetUserTool
    @Inject
    constructor(
        private val api: DummyJsonApi,
        private val json: Json,
    ) : AgentTool {
        override val definition =
            ToolDefinition(
                name = NAME,
                description =
                    "Fetch one user's public profile by numeric id: name, age, email, company and job title.",
                parameters = singlePropertySchema("id", "integer", "The user's id, a positive whole number."),
            )

        override suspend fun run(arguments: JsonObject): ToolOutcome {
            val id = arguments.positiveIntId() ?: return invalidArguments("A positive integer 'id' is required.")

            return dummyJsonCall(notFound = "User $id was not found.") {
                val user = api.getUser(id = id, select = SELECT)
                ToolOutcome.Success(
                    content = json.encodeToString(UserDto.serializer(), user),
                    summary = "User ${user.firstName} ${user.lastName}",
                )
            }
        }

        /** Accepts only a JSON number that is a whole number of at least 1: not "5", 5.5 or 0. */
        private fun JsonObject.positiveIntId(): Int? =
            (this["id"] as? JsonPrimitive)
                ?.takeUnless { it.isString }
                ?.content
                ?.toIntOrNull()
                ?.takeIf { it >= 1 }

        companion object {
            const val NAME = "get_user"
            const val SELECT = "firstName,lastName,age,email,company"
        }
    }
