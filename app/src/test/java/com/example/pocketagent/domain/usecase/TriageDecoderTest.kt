package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.TicketCategory
import com.example.pocketagent.domain.model.TicketPriority
import com.example.pocketagent.domain.model.TicketSentiment
import com.example.pocketagent.domain.model.TicketTriage
import com.example.pocketagent.domain.model.TriageOutcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** On-device decoding of triage replies (Phase 5, design D6; spec "Replies that do not match the schema"). */
class TriageDecoderTest {
    private val decoder = TriageDecoder()

    private val valid =
        """
        {"category":"product_defect","priority":"high","sentiment":"negative",
         "summary":"Order arrived broken; customer wants a refund.",
         "customerName":null,"orderId":"4512","actionItems":["Issue a refund"]}
        """.trimIndent()

    private fun decode(
        text: String,
        mode: OutputMode = OutputMode.PROMPT_ONLY,
    ) = decoder.decode(text, mode)

    private fun reasonOf(text: String): MismatchReason {
        val outcome = decode(text)
        assertTrue("expected a mismatch, got $outcome", outcome is TriageOutcome.SchemaMismatch)
        outcome as TriageOutcome.SchemaMismatch
        assertEquals("the raw text is kept unchanged", text, outcome.rawText)
        return outcome.reason
    }

    @Test
    fun `a valid reply is parsed with its values and pretty JSON`() {
        val outcome = decode(valid, OutputMode.STRICT_SCHEMA) as TriageOutcome.Parsed

        assertEquals(
            TicketTriage(
                category = TicketCategory.PRODUCT_DEFECT,
                priority = TicketPriority.HIGH,
                sentiment = TicketSentiment.NEGATIVE,
                summary = "Order arrived broken; customer wants a refund.",
                customerName = null,
                orderId = "4512",
                actionItems = listOf("Issue a refund"),
            ),
            outcome.triage,
        )
        assertEquals(OutputMode.STRICT_SCHEMA, outcome.mode)
        val expectedStart =
            """
            {
                "category": "product_defect"
            """.trimIndent()
        assertTrue(outcome.prettyJson, outcome.prettyJson.startsWith(expectedStart))
    }

    @Test
    fun `null name and order decode as null`() {
        val text = valid.replace("\"4512\"", "null")

        val triage = (decode(text) as TriageOutcome.Parsed).triage

        assertEquals(null, triage.customerName)
        assertEquals(null, triage.orderId)
    }

    @Test
    fun `plain text is not json`() {
        assertEquals(MismatchReason.NotJson, reasonOf("Category: billing. Priority: high."))
    }

    @Test
    fun `json in a markdown code fence is not json`() {
        assertEquals(MismatchReason.NotJson, reasonOf("```json\n$valid\n```"))
    }

    @Test
    fun `a json array is not a json object`() {
        assertEquals(MismatchReason.NotJson, reasonOf("[$valid]"))
    }

    @Test
    fun `a missing field is named`() {
        val text = valid.replace(""","orderId":"4512"""", "")

        assertEquals(MismatchReason.MissingFields(listOf("orderId")), reasonOf(text))
    }

    @Test
    fun `an extra field is named`() {
        val text = valid.replace("{", """{"language":"en",""")

        assertEquals(MismatchReason.UnknownFields(listOf("language")), reasonOf(text))
    }

    @Test
    fun `an enum value in the wrong case names its field`() {
        val reason = reasonOf(valid.replace("\"high\"", "\"High\"")) as MismatchReason.InvalidValue

        assertEquals(reason.detail, "priority", reason.field)
        assertTrue(reason.detail, reason.detail.contains("High"))
    }

    @Test
    fun `a number for summary is an invalid value`() {
        val text = valid.replace("\"Order arrived broken; customer wants a refund.\"", "42")

        val reason = reasonOf(text)

        assertTrue("$reason", reason is MismatchReason.InvalidValue)
    }
}
