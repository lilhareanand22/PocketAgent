package com.example.pocketagent.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The triage system prompts (Phase 5, design D4; spec "Prompt-only request" and "JSON-mode request"). */
class StructuredPromptsTest {
    private val fields =
        listOf("category", "priority", "sentiment", "summary", "customerName", "orderId", "actionItems")
    private val enumValues =
        TicketCategory.entries.map { it.wireName } +
            TicketPriority.entries.map { it.wireName } +
            TicketSentiment.entries.map { it.wireName }

    @Test
    fun `json mode prompt contains the word JSON, which the API requires`() {
        assertTrue(StructuredPrompts.JSON_MODE.contains("JSON"))
    }

    @Test
    fun `prompt only and json mode name every field and every allowed value`() {
        listOf(StructuredPrompts.PROMPT_ONLY, StructuredPrompts.JSON_MODE).forEach { prompt ->
            (fields + enumValues).forEach { word -> assertTrue("'$word' missing", prompt.contains(word)) }
        }
    }

    @Test
    fun `strict prompt does not repeat the field guide`() {
        assertFalse(StructuredPrompts.STRICT_SCHEMA.contains(StructuredPrompts.FIELD_GUIDE))
        assertFalse(StructuredPrompts.STRICT_SCHEMA.contains("product_defect"))
    }

    @Test
    fun `each mode has its own prompt`() {
        assertEquals(StructuredPrompts.PROMPT_ONLY, StructuredPrompts.forMode(OutputMode.PROMPT_ONLY))
        assertEquals(StructuredPrompts.JSON_MODE, StructuredPrompts.forMode(OutputMode.JSON_MODE))
        assertEquals(StructuredPrompts.STRICT_SCHEMA, StructuredPrompts.forMode(OutputMode.STRICT_SCHEMA))
    }
}
