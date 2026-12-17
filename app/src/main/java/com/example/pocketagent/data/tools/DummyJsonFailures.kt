package com.example.pocketagent.data.tools

import com.example.pocketagent.domain.model.ToolErrorKind
import com.example.pocketagent.domain.model.ToolOutcome
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonArray
import kotlinx.serialization.json.putJsonObject
import retrofit2.HttpException
import java.io.IOException

/*
 * Helpers shared by the DummyJSON tools (Phase 4, design D5).
 */

private const val HTTP_NOT_FOUND = 404

internal const val DATA_SERVICE_UNAVAILABLE = "The data service is unavailable right now."

/**
 * Runs a DummyJSON request and turns its known failures into a tool error the model can read:
 * HTTP 404 is "not found" ([notFound] is the message), any other HTTP status, a connection
 * failure, a timeout and an unreadable body are "data service unavailable". Anything else (a bug)
 * is left to ToolRegistry, and cancellation passes through untouched.
 */
internal suspend fun dummyJsonCall(
    notFound: String,
    request: suspend () -> ToolOutcome,
): ToolOutcome =
    try {
        request()
    } catch (e: HttpException) {
        if (e.code() == HTTP_NOT_FOUND) {
            ToolOutcome.Failure(ToolErrorKind.NOT_FOUND, notFound)
        } else {
            ToolOutcome.Failure(ToolErrorKind.UNAVAILABLE, DATA_SERVICE_UNAVAILABLE)
        }
    } catch (_: IOException) {
        // Includes SocketTimeoutException and the whole-call timeout's InterruptedIOException.
        ToolOutcome.Failure(ToolErrorKind.UNAVAILABLE, DATA_SERVICE_UNAVAILABLE)
    } catch (_: SerializationException) {
        ToolOutcome.Failure(ToolErrorKind.UNAVAILABLE, DATA_SERVICE_UNAVAILABLE)
    }

internal fun invalidArguments(why: String) = ToolOutcome.Failure(ToolErrorKind.INVALID_ARGUMENTS, why)

/**
 * The JSON Schema of an object with exactly one required property. `additionalProperties: false`
 * and "every property required" are what OpenAI's strict mode demands (design D1).
 */
internal fun singlePropertySchema(
    name: String,
    type: String,
    description: String,
): JsonObject =
    buildJsonObject {
        put("type", "object")
        putJsonObject("properties") {
            putJsonObject(name) {
                put("type", type)
                put("description", description)
            }
        }
        putJsonArray("required") { add(JsonPrimitive(name)) }
        put("additionalProperties", false)
    }
