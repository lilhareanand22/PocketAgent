package com.example.pocketagent.presentation.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.example.pocketagent.R
import com.example.pocketagent.domain.guardrails.GuardDecision
import com.example.pocketagent.domain.guardrails.GuardLayer
import com.example.pocketagent.domain.guardrails.GuardReason
import com.example.pocketagent.domain.guardrails.GuardVerdict
import com.example.pocketagent.domain.guardrails.JudgeFailure
import com.example.pocketagent.domain.guardrails.PassDetail

/*
 * How guard results are worded, shared by the Agent and Guardrails tabs (Phase 6, design D7).
 * The domain keeps them typed; the words live here, in string resources.
 */

@Composable
fun GuardLayer.label(): String =
    stringResource(
        when (this) {
            GuardLayer.LENGTH -> R.string.guard_layer_length
            GuardLayer.RULES -> R.string.guard_layer_rules
            GuardLayer.JUDGE -> R.string.guard_layer_judge
        },
    )

/** Why a layer stopped a question, in one sentence. */
@Composable
fun GuardReason.text(): String =
    when (this) {
        is GuardReason.TooLong -> stringResource(R.string.guard_reason_too_long, length, limit)
        is GuardReason.InjectionPhrase -> stringResource(R.string.guard_reason_phrase, phrase)
        is GuardReason.OffTopic -> stringResource(R.string.guard_reason_off_topic, verdict.reason)
        is GuardReason.InjectionSuspected -> stringResource(R.string.guard_reason_injection, verdict.reason)
    }

/** What a layer saw when it let a question through. */
@Composable
fun PassDetail.text(): String =
    when (this) {
        is PassDetail.WithinLimit -> stringResource(R.string.guard_detail_within_limit, length, limit)
        PassDetail.NoInjectionPhrase -> stringResource(R.string.guard_detail_no_phrase)
        is PassDetail.JudgeApproved -> verdict.reason
    }

/** "On topic: yes · Injection: no": the judge's two booleans. */
@Composable
fun GuardVerdict.flagsText(): String {
    val yes = stringResource(R.string.guard_yes)
    val no = stringResource(R.string.guard_no)
    return stringResource(R.string.guard_detail_verdict, if (onTopic) yes else no, if (injection) yes else no)
}

/** Why the judge gave no verdict. */
@Composable
fun JudgeFailure.text(): String =
    when (this) {
        JudgeFailure.MissingKey -> stringResource(R.string.guard_failure_missing_key)
        is JudgeFailure.Provider -> aiErrorMessage(error)
        JudgeFailure.Refused -> stringResource(R.string.guard_failure_refused)
        JudgeFailure.CutOff -> stringResource(R.string.guard_failure_cut_off)
        is JudgeFailure.Mismatch -> stringResource(R.string.guard_failure_mismatch, detail)
    }

/** Checking again cannot help without a key, or with a rejected one. */
val JudgeFailure.canRetry: Boolean
    get() =
        when (this) {
            JudgeFailure.MissingKey -> false
            is JudgeFailure.Provider -> error.canRetry
            JudgeFailure.Refused, JudgeFailure.CutOff, is JudgeFailure.Mismatch -> true
        }

/** True when the judge gave no verdict for a reason that checking again can fix. */
val GuardDecision.canRetryCheck: Boolean
    get() = (this as? GuardDecision.CouldNotCheck)?.cause?.canRetry == true
