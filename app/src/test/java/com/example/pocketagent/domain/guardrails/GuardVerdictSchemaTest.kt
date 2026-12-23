package com.example.pocketagent.domain.guardrails

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.elementNames
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** Keeps [GUARD_VERDICT_SCHEMA] and [GuardVerdict] in step (Phase 6, design D3). */
@OptIn(ExperimentalSerializationApi::class)
class GuardVerdictSchemaTest {
    private val descriptor = GuardVerdict.serializer().descriptor
    private val properties = GUARD_VERDICT_SCHEMA.getValue("properties").jsonObject

    private fun type(name: String): String =
        properties
            .getValue(name)
            .jsonObject
            .getValue("type")
            .jsonPrimitive.content

    @Test
    fun `properties and required are exactly the data class fields`() {
        val required = GUARD_VERDICT_SCHEMA.getValue("required").jsonArray.map { it.jsonPrimitive.content }

        assertEquals(descriptor.elementNames.toSet(), properties.keys)
        assertEquals(descriptor.elementNames.toList(), required)
    }

    @Test
    fun `no field of the data class is optional`() {
        (0 until descriptor.elementsCount).forEach { index ->
            assertFalse(descriptor.getElementName(index), descriptor.isElementOptional(index))
        }
    }

    @Test
    fun `schema types match the field kinds`() {
        val expected = mapOf(PrimitiveKind.BOOLEAN to "boolean", PrimitiveKind.STRING to "string")
        descriptor.elementNames.forEachIndexed { index, name ->
            val kind = descriptor.getElementDescriptor(index).kind as PrimitiveKind
            assertEquals(name, expected.getValue(kind), type(name))
        }
    }

    @Test
    fun `extra properties are rejected and the name is fixed`() {
        assertEquals("false", GUARD_VERDICT_SCHEMA.getValue("additionalProperties").toString())
        assertEquals("guard_verdict", GUARD_VERDICT_SCHEMA_NAME)
    }
}
