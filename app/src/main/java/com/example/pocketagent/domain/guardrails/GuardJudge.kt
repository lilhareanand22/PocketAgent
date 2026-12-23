package com.example.pocketagent.domain.guardrails

import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.AiResult
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.domain.model.FinishReason
import com.example.pocketagent.domain.model.ResponseFormat
import com.example.pocketagent.domain.model.StructuredReply
import com.example.pocketagent.domain.repository.AIRepository
import kotlinx.serialization.json.Json
import javax.inject.Inject

/** What the judge returned: a verdict, or why there is none. */
sealed interface JudgeResult {
    data class Verdict(
        val verdict: GuardVerdict,
    ) : JudgeResult

    data class Failed(
        val failure: JudgeFailure,
    ) : JudgeResult
}

/**
 * The judge layer (Phase 6, design D3): one strict-schema structured-output request, reusing
 * Phase 5's `completeStructured`, that classifies a question as on topic or not and as an
 * injection attempt or not.
 *
 * Every way of not getting a verdict becomes a [JudgeFailure], which the pipeline turns into
 * "could not be checked": the guard fails closed.
 */
class GuardJudge
    @Inject
    constructor(
        private val repository: AIRepository,
    ) {
        suspend fun judge(question: String): JudgeResult {
            val messages =
                listOf(
                    ChatMessage(ChatRole.SYSTEM, GuardPrompts.JUDGE_SYSTEM),
                    ChatMessage(ChatRole.USER, GuardPrompts.judgeUserMessage(question)),
                )
            return when (val result = repository.completeStructured(messages, FORMAT)) {
                is AiResult.Failure -> JudgeResult.Failed(result.error.toJudgeFailure())
                is AiResult.Success -> read(result.value)
            }
        }

        private fun read(reply: StructuredReply): JudgeResult =
            when {
                reply.refusal != null -> JudgeResult.Failed(JudgeFailure.Refused)
                reply.finishReason == FinishReason.LENGTH -> JudgeResult.Failed(JudgeFailure.CutOff)
                else -> decode(reply.content.orEmpty())
            }

        /**
         * Strict mode should make the reply match, but the app still checks, as in Phase 5. The
         * library default Json fails on a missing field, an unknown field, a wrong type ("yes" for a
         * boolean) and anything that is not JSON, which is exactly what a mismatch is here.
         */
        private fun decode(text: String): JudgeResult =
            try {
                JudgeResult.Verdict(Json.decodeFromString(GuardVerdict.serializer(), text))
            } catch (e: IllegalArgumentException) {
                // SerializationException is an IllegalArgumentException, so this catches both.
                val detail =
                    e.message
                        .orEmpty()
                        .lineSequence()
                        .first()
                JudgeResult.Failed(JudgeFailure.Mismatch(detail))
            }

        private fun AiError.toJudgeFailure(): JudgeFailure =
            if (this == AiError.MissingApiKey) JudgeFailure.MissingKey else JudgeFailure.Provider(this)

        companion object {
            val FORMAT =
                ResponseFormat.JsonSchema(
                    name = GUARD_VERDICT_SCHEMA_NAME,
                    schema = GUARD_VERDICT_SCHEMA,
                    strict = true,
                )
        }
    }
