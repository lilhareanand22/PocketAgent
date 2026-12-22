package com.example.pocketagent.domain.model

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.descriptors.SerialKind
import kotlinx.serialization.descriptors.StructureKind
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/**
 * Keeps the hand-written [TICKET_TRIAGE_SCHEMA] and the [TicketTriage] data class in step
 * (Phase 5, design D3). Each check compares the schema with the class's serial descriptor, which
 * is what decoding actually uses, so a change on one side only fails here.
 */
@OptIn(ExperimentalSerializationApi::class)
class TicketTriageSchemaTest {
    private val descriptor = TicketTriage.serializer().descriptor
    private val properties = TICKET_TRIAGE_SCHEMA.getValue("properties").jsonObject

    private fun property(name: String): JsonObject = properties.getValue(name).jsonObject

    /** The schema `type` as a list: `"string"` becomes `["string"]`. */
    private fun types(name: String): List<String> =
        when (val type = property(name).getValue("type")) {
            is JsonArray -> type.map { it.jsonPrimitive.content }
            else -> listOf(type.jsonPrimitive.content)
        }

    private fun element(name: String): SerialDescriptor {
        val index = descriptor.getElementIndex(name)
        return descriptor.getElementDescriptor(index)
    }

    @Test
    fun `properties are exactly the data class fields`() {
        assertEquals(descriptor.elementNames.toSet(), properties.keys)
    }

    @Test
    fun `every field is required`() {
        val required = TICKET_TRIAGE_SCHEMA.getValue("required").jsonArray.map { it.jsonPrimitive.content }

        assertEquals(descriptor.elementNames.toList(), required)
    }

    @Test
    fun `no field of the data class is optional`() {
        // A default value would make a field optional to kotlinx-serialization; strict mode has none.
        (0 until descriptor.elementsCount).forEach { index ->
            assertFalse(descriptor.getElementName(index), descriptor.isElementOptional(index))
        }
    }

    @Test
    fun `a field is nullable exactly when its schema type allows null`() {
        descriptor.elementNames.forEach { name ->
            assertEquals(name, element(name).isNullable, "null" in types(name))
        }
    }

    @Test
    fun `enum values are the enums' serial names`() {
        descriptor.elementNames.filter { element(it).kind == SerialKind.ENUM }.forEach { name ->
            val schemaValues = property(name).getValue("enum").jsonArray.map { it.jsonPrimitive.content }

            assertEquals(name, element(name).elementNames.toList(), schemaValues)
            assertEquals(name, listOf("string"), types(name))
        }
    }

    @Test
    fun `the schema has an enum for each enum field and for no other`() {
        val enumFields = descriptor.elementNames.filter { element(it).kind == SerialKind.ENUM }.toSet()
        val schemaEnums = properties.filterValues { "enum" in it.jsonObject }.keys

        assertEquals(setOf("category", "priority", "sentiment"), enumFields)
        assertEquals(enumFields, schemaEnums)
    }

    @Test
    fun `action items are a list of strings on both sides`() {
        val list = element("actionItems")

        assertEquals(StructureKind.LIST, list.kind)
        assertEquals("kotlin.String", list.getElementDescriptor(0).serialName)
        assertEquals(listOf("array"), types("actionItems"))
        assertEquals(JsonPrimitive("string"), property("actionItems").getValue("items").jsonObject["type"])
    }

    @Test
    fun `text fields are strings on both sides`() {
        listOf("summary", "customerName", "orderId").forEach { name ->
            assertEquals(name, "kotlin.String", element(name).serialName.removeSuffix("?"))
            assertEquals(name, "string", types(name).first())
        }
    }

    @Test
    fun `additional properties are rejected`() {
        assertFalse(TICKET_TRIAGE_SCHEMA.getValue("additionalProperties").jsonPrimitive.boolean)
    }
}
