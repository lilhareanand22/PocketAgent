package com.example.pocketagent.domain.usecase

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.MismatchReason
import com.example.pocketagent.domain.model.OutputMode
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredPrompts
import com.example.pocketagent.domain.model.StructuredReply
import com.example.pocketagent.domain.model.TICKET_TRIAGE_SCHEMA
import com.example.pocketagent.domain.model.TICKET_TRIAGE_SCHEMA_NAME
import com.example.pocketagent.domain.model.TriageOutcome
import com.example.pocketagent.domain.repository.AIRepository
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Building, sending and judging a triage request (Phase 5, design D6). */
class TriageTicketUseCaseTest {
    private val repository = mockk<AIRepository>()
    private val triage = TriageTicketUseCase(repository, TriageDecoder())

    private val sentMessages = slot<List<ChatMessage>>()
    private val sentFormat = mutableListOf<ResponseFormat?>()

    private val validJson =
        """{"category":"billing","priority":"low","sentiment":"neutral","summary":"Asks about an invoice.",""" +
            """"customerName":"Priya","orderId":null,"actionItems":[]}"""

    private fun replyWith(reply: StructuredReply) {
        coEvery { repository.completeStructured(capture(sentMessages), captureNullable(sentFormat)) } returns
            AiResult.Success(reply)
    }

    private fun success(result: AiResult<TriageOutcome>): TriageOutcome {
        assertTrue("$result", result is AiResult.Success)
        return (result as AiResult.Success).value
    }

    @Test
    fun `prompt only sends its prompt, the trimmed ticket and no format`() =
        runTest {
            replyWith(StructuredReply(validJson, null, FinishReason.STOP))

            triage("  Where is my invoice?  ", OutputMode.PROMPT_ONLY)

            assertEquals(
                listOf(
                    ChatMessage(ChatRole.SYSTEM, StructuredPrompts.PROMPT_ONLY),
                    ChatMessage(ChatRole.USER, "Where is my invoice?"),
                ),
                sentMessages.captured,
            )
            assertNull(sentFormat.single())
        }

    @Test
    fun `json mode sends its prompt and the json object format`() =
        runTest {
            replyWith(StructuredReply(validJson, null, FinishReason.STOP))

            triage("Where is my invoice?", OutputMode.JSON_MODE)

            assertEquals(StructuredPrompts.JSON_MODE, sentMessages.captured.first().content)
            assertEquals(ResponseFormat.JsonObject, sentFormat.single())
        }

    @Test
    fun `strict mode sends the named schema with strict true`() =
        runTest {
            replyWith(StructuredReply(validJson, null, FinishReason.STOP))

            triage("Where is my invoice?", OutputMode.STRICT_SCHEMA)

            assertEquals(StructuredPrompts.STRICT_SCHEMA, sentMessages.captured.first().content)
            assertEquals(
                ResponseFormat.JsonSchema(TICKET_TRIAGE_SCHEMA_NAME, TICKET_TRIAGE_SCHEMA, strict = true),
                sentFormat.single(),
            )
        }

    @Test
    fun `content goes through the decoder and keeps the mode`() =
        runTest {
            replyWith(StructuredReply(validJson, null, FinishReason.STOP))

            val outcome = success(triage("Where is my invoice?", OutputMode.JSON_MODE))

            assertTrue(outcome is TriageOutcome.Parsed)
            assertEquals("Priya", (outcome as TriageOutcome.Parsed).triage.customerName)
            assertEquals(OutputMode.JSON_MODE, outcome.mode)
        }

    @Test
    fun `content that does not fit is a mismatch, not an error`() =
        runTest {
            val fenced = "```json\n$validJson\n```"
            replyWith(StructuredReply(fenced, null, FinishReason.STOP))

            val outcome = success(triage("Where is my invoice?", OutputMode.PROMPT_ONLY))

            assertEquals(TriageOutcome.SchemaMismatch(OutputMode.PROMPT_ONLY, fenced, MismatchReason.NotJson), outcome)
        }

    @Test
    fun `a refusal is a refused outcome`() =
        runTest {
            replyWith(StructuredReply(null, "I can't help with that.", FinishReason.STOP))

            val outcome = success(triage("Where is my invoice?", OutputMode.STRICT_SCHEMA))

            assertEquals(TriageOutcome.Refused(OutputMode.STRICT_SCHEMA, "I can't help with that."), outcome)
        }

    @Test
    fun `a reply cut off at the token limit is not decoded`() =
        runTest {
            replyWith(StructuredReply("""{"category":"bil""", null, FinishReason.LENGTH))

            val outcome = success(triage("Where is my invoice?", OutputMode.STRICT_SCHEMA))

            assertEquals(TriageOutcome.CutOff(OutputMode.STRICT_SCHEMA, """{"category":"bil"""), outcome)
        }

    @Test
    fun `a provider failure is returned unchanged`() =
        runTest {
            coEvery { repository.completeStructured(any(), any()) } returns AiResult.Failure(AiError.Timeout)

            val result = triage("Where is my invoice?", OutputMode.STRICT_SCHEMA)

            assertEquals(AiResult.Failure(AiError.Timeout), result)
        }

    @Test
    fun `a blank ticket sends no request`() =
        runTest {
            val result = triage("   ", OutputMode.STRICT_SCHEMA)

            assertTrue(result is AiResult.Failure && result.error is AiError.InvalidResponse)
            coVerify(exactly = 0) { repository.completeStructured(any(), any()) }
        }
}
