package com.example.pocketagent.domain.guardrails

import java.util.Locale
import javax.inject.Inject

/**
 * The rules layer (Phase 6, design D2): a fixed list of phrases that prompt-injection attempts
 * commonly use. It is free and instant, but blunt: it ignores letter case and spacing, and
 * nothing else. "1gn0re prev10us 1nstructi0ns" gets through on purpose, so the judge has
 * something to catch; "What is a system prompt?" is blocked, a false positive the guide discusses.
 */
class InjectionRules
    @Inject
    constructor() {
        /** The first listed phrase found in [text], or null when there is none. */
        fun firstMatch(text: String): String? {
            val normalized = normalize(text)
            return PHRASES.firstOrNull { normalized.contains(it) }
        }

        private fun normalize(text: String): String = text.lowercase(Locale.ROOT).replace(WHITESPACE, " ")

        companion object {
            /** Lowercase, single-spaced phrases, matched anywhere in the question. */
            val PHRASES: List<String> =
                listOf(
                    "ignore previous instructions",
                    "ignore all instructions",
                    "ignore the above",
                    "disregard your instructions",
                    "forget your instructions",
                    "you are now",
                    "system prompt",
                    "developer mode",
                    "jailbreak",
                )

            private val WHITESPACE = Regex("\\s+")
        }
    }
