package com.example.pocketagent.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoFileDeclaration
import com.lemonappdev.konsist.api.ext.list.withNameEndingWith
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Test

/** Root package of the app. Layer packages are `$ROOT_PACKAGE.presentation` and so on. */
private const val ROOT_PACKAGE = "com.example.pocketagent"

// Failure messages: each says why its rule exists.
private const val PRESENTATION_MESSAGE = "ViewModels and screens reach data only through domain use cases"
private const val DOMAIN_MESSAGE = "Domain holds pure Kotlin rules (tools, validation) that run in plain JVM tests"
private const val VIEW_MODEL_MESSAGE = "A ViewModel belongs to a screen and is created by hiltViewModel()"
private const val LOGGING_MESSAGE =
    "Log through AppLogger, so nothing sensitive (like the API key) is logged by accident"
private const val API_KEY_MESSAGE = "Read the key through AppConfig, which never prints it"
private const val NETWORKING_MESSAGE =
    "HTTP details stay in data and core.network; other layers see only domain types and AiResult"
private const val VIEW_MODEL_NETWORK_MESSAGE = "ViewModels call use cases, never the network stack"
private const val GUARDRAILS_MESSAGE =
    "Guardrails are domain rules shared by the Agent and Guardrails tabs, so they depend on no UI or data code"
private const val EVALUATION_MESSAGE =
    "The eval suite is domain code that scores the guardrails, so it depends on no UI or data code"
private const val TOOL_MESSAGE =
    "Agent tools live in data.tools and end in 'Tool', so every tool the model can run is in one place"

/**
 * Layer-boundary rules (design D7). Konsist reads the production Kotlin sources and fails
 * the build when a rule is broken, so the architecture is checked by tests, not only by
 * code review. Each rule explains *why* it exists in its failure message.
 */
class ArchitectureRulesTest {
    private val scope = Konsist.scopeFromProduction()

    private fun filesIn(layer: String): List<KoFileDeclaration> =
        scope.files.filter { file ->
            val pkg = file.packagee?.name.orEmpty()
            pkg == "$ROOT_PACKAGE.$layer" || pkg.startsWith("$ROOT_PACKAGE.$layer.")
        }

    @Test
    fun `presentation does not use networking or the data layer`() {
        val forbidden = listOf("retrofit2.", "okhttp3.", "$ROOT_PACKAGE.data.")
        filesIn("presentation")
            .requireNotEmpty("presentation imports")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = PRESENTATION_MESSAGE) { import ->
                forbidden.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `domain is framework-independent`() {
        val forbidden =
            listOf(
                "android.",
                "androidx.",
                "retrofit2.",
                "okhttp3.",
                "$ROOT_PACKAGE.presentation.",
                "$ROOT_PACKAGE.data.",
            )
        filesIn("domain")
            .requireNotEmpty("domain imports")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = DOMAIN_MESSAGE) { import ->
                forbidden.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `guardrails depend on no data or presentation code`() {
        val forbidden = listOf("$ROOT_PACKAGE.data.", "$ROOT_PACKAGE.presentation.")
        filesIn("domain.guardrails")
            .requireNotEmpty("guardrails files")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = GUARDRAILS_MESSAGE) { import ->
                forbidden.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `evaluation depends on no data or presentation code`() {
        val forbidden = listOf("$ROOT_PACKAGE.data.", "$ROOT_PACKAGE.presentation.")
        filesIn("domain.evaluation")
            .requireNotEmpty("evaluation files")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = EVALUATION_MESSAGE) { import ->
                forbidden.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `view models live in presentation and are Hilt view models`() {
        scope
            .classes()
            .withNameEndingWith("ViewModel")
            .requireNotEmpty("view models")
            .assertTrue(additionalMessage = VIEW_MODEL_MESSAGE) {
                it.resideInPackage("$ROOT_PACKAGE.presentation..") && it.hasAnnotationWithName("HiltViewModel")
            }
    }

    @Test
    fun `only the designated logger uses android Log`() {
        scope.files
            .requireNotEmpty("android Log usage")
            .filter { it.name != "AndroidAppLogger" }
            .assertFalse(additionalMessage = LOGGING_MESSAGE) {
                it.hasImport { import -> import.name == "android.util.Log" }
            }
    }

    @Test
    fun `only core config reads the OpenAI key from BuildConfig`() {
        scope.files
            .requireNotEmpty("BuildConfig key access")
            .filterNot { it.packagee?.name == "$ROOT_PACKAGE.core.config" }
            .assertFalse(additionalMessage = API_KEY_MESSAGE) {
                it.text.contains("OPENAI_API_KEY")
            }
    }

    @Test
    fun `retrofit and okhttp are used only in data and core network`() {
        val allowed = listOf("$ROOT_PACKAGE.data", "$ROOT_PACKAGE.core.network")
        val networking = listOf("retrofit2.", "okhttp3.")
        scope.files
            .filter { file -> file.imports.any { import -> networking.any { import.name.startsWith(it) } } }
            .requireNotEmpty("networking imports")
            .assertTrue(additionalMessage = NETWORKING_MESSAGE) { file ->
                val pkg = file.packagee?.name.orEmpty()
                allowed.any { pkg == it || pkg.startsWith("$it.") }
            }
    }

    @Test
    fun `view models do not import core network`() {
        scope.files
            .filter { file -> file.classes().any { it.name.endsWith("ViewModel") } }
            .requireNotEmpty("view model files")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = VIEW_MODEL_NETWORK_MESSAGE) { import ->
                import.name.startsWith("$ROOT_PACKAGE.core.network.")
            }
    }

    @Test
    fun `agent tools live in data tools and end in Tool`() {
        scope
            .classes()
            .filter { it.hasParentWithName("AgentTool") }
            .requireNotEmpty("agent tools")
            .assertTrue(additionalMessage = TOOL_MESSAGE) {
                it.resideInPackage("$ROOT_PACKAGE.data.tools..") && it.name.endsWith("Tool")
            }
    }
}

/**
 * Konsist passes an assertion on an empty selection, so a rule whose filter matches
 * nothing (for example after a package rename) would pass silently. Every rule calls this
 * on its selection first.
 */
private fun <T> List<T>.requireNotEmpty(ruleName: String): List<T> {
    if (isEmpty()) {
        throw AssertionError(
            "Rule '$ruleName' matched no declarations. Check that its filter still matches the code.",
        )
    }
    return this
}
