package com.example.pocketagent.konsist

/**
 * Konsist passes an assertion on an empty selection by default (design: Phase 0 Results),
 * so a rule whose filter matches nothing (for example after a package rename) would pass
 * silently. Every rule calls this guard on its selection first (spec: "Rules never pass
 * vacuously").
 */
fun <T> List<T>.requireNotEmpty(ruleName: String): List<T> {
    if (isEmpty()) {
        throw AssertionError(
            "Rule '$ruleName' matched no declarations. Check that its package or name filter " +
                "still matches the code, or mark the rule as not yet applicable.",
        )
    }
    return this
}

/** Root package of the app. Layer packages are `$ROOT_PACKAGE.presentation` and so on. */
const val ROOT_PACKAGE = "com.example.pocketagent"
