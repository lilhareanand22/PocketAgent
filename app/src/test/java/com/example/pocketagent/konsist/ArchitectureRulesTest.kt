package com.example.pocketagent.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.declaration.KoClassDeclaration
import com.lemonappdev.konsist.api.ext.list.withNameEndingWith
import com.lemonappdev.konsist.api.provider.KoNameProvider
import com.lemonappdev.konsist.api.verify.assertFalse
import com.lemonappdev.konsist.api.verify.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * MVI + Clean Architecture rules (specs/architecture-conformance/spec.md).
 * One test per spec requirement; each test name is the requirement name.
 */
class ArchitectureRulesTest {
    private val scope = Konsist.scopeFromProduction()

    private val presentationClasses by lazy {
        scope.classes().filter { it.resideInPackage("$ROOT_PACKAGE.presentation..") }
    }

    /** Classes that extend the platform ViewModel, directly or through MviViewModel. */
    private val viewModels by lazy {
        scope.classes().filter { cls -> cls.hasParent(indirectParents = true) { it.name.endsWith("ViewModel") } }
    }

    @Test
    fun `Three-layer package structure`() {
        val rule = "Three-layer package structure"
        val message = "File is outside presentation/domain/data"
        scope.files.requireNotEmpty(rule).assertTrue(additionalMessage = message) { file ->
            val pkg = file.packagee?.name.orEmpty()
            val inLayer = LAYERS.any { pkg == "$ROOT_PACKAGE.$it" || pkg.startsWith("$ROOT_PACKAGE.$it.") }
            val isTheme = pkg == THEME_PACKAGE
            val isAllowedRootFile = pkg == ROOT_PACKAGE && file.name in ROOT_PACKAGE_FILES
            inLayer || isTheme || isAllowedRootFile
        }
    }

    @Test
    fun `Domain layer is framework-independent`() {
        val rule = "Domain layer is framework-independent"
        val forbidden = listOf("android.", "androidx.", "$ROOT_PACKAGE.presentation.", "$ROOT_PACKAGE.data.")
        scope.files
            .filter {
                it.packagee
                    ?.name
                    .orEmpty()
                    .startsWith("$ROOT_PACKAGE.domain")
            }.requireNotEmpty(rule)
            .flatMap { it.imports }
            .assertFalse(additionalMessage = DOMAIN_IMPORT_MESSAGE) { import ->
                forbidden.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `Presentation does not depend on data`() {
        val rule = "Presentation does not depend on data"
        scope.files
            .filter {
                it.packagee
                    ?.name
                    .orEmpty()
                    .startsWith("$ROOT_PACKAGE.presentation")
            }.requireNotEmpty(rule)
            .flatMap { it.imports }
            .assertFalse(additionalMessage = "Presentation must reach data only through domain") {
                it.name.startsWith("$ROOT_PACKAGE.data.")
            }
    }

    @Test
    fun `Data does not depend on presentation`() {
        val rule = "Data does not depend on presentation"
        scope.files
            .filter {
                it.packagee
                    ?.name
                    .orEmpty()
                    .startsWith("$ROOT_PACKAGE.data")
            }.requireNotEmpty(rule)
            .flatMap { it.imports }
            .assertFalse(additionalMessage = "Data must not import presentation") {
                it.name.startsWith("$ROOT_PACKAGE.presentation.")
            }
    }

    @Test
    fun `MVI contract per feature`() {
        val rule = "MVI contract per feature"
        val typeNamesByPackage =
            (scope.classes() + scope.interfaces())
                .groupBy({ it.packagee?.name.orEmpty() }, { it.name })
        featureViewModels().requireNotEmpty(rule).assertTrue(
            additionalMessage = "Feature needs <Feature>State, <Feature>Intent and <Feature>Effect next to it",
        ) { viewModel ->
            val feature = viewModel.name.removeSuffix("ViewModel")
            val names = typeNamesByPackage[viewModel.packagee?.name.orEmpty()].orEmpty()
            listOf("State", "Intent", "Effect").all { "$feature$it" in names }
        }
    }

    @Test
    fun `Immutable UI state`() {
        val rule = "Immutable UI state"
        val states = presentationClasses.withNameEndingWith("State").requireNotEmpty(rule)
        states.assertTrue(additionalMessage = "State must be a data class") { it.hasDataModifier }
        val constructorProperties = states.flatMap { it.primaryConstructor?.parameters.orEmpty() }
        val bodyProperties = states.flatMap { it.properties(includeNested = false) }
        constructorProperties.assertFalse(additionalMessage = "State properties must be val") { it.hasVarModifier }
        bodyProperties.assertFalse(additionalMessage = "State properties must be val") { it.hasVarModifier }
    }

    @Test
    fun `Closed Intent and Effect hierarchies`() {
        val rule = "Closed Intent and Effect hierarchies"
        val inPresentation = "$ROOT_PACKAGE.presentation.."
        val classes = scope.classes().filter { it.resideInPackage(inPresentation) && it.isIntentOrEffect() }
        val interfaces = scope.interfaces().filter { it.resideInPackage(inPresentation) && it.isIntentOrEffect() }
        (classes + interfaces).requireNotEmpty(rule)
        classes.assertTrue(additionalMessage = "Intent/Effect must be sealed") { it.hasSealedModifier }
        interfaces.assertTrue(additionalMessage = "Intent/Effect must be sealed") { it.hasSealedModifier }
    }

    @Test
    fun `ViewModel shape`() {
        val rule = "ViewModel shape"
        val all = viewModels.requireNotEmpty(rule)
        all.assertTrue(additionalMessage = "ViewModels live in presentation and end in ViewModel") {
            it.resideInPackage("$ROOT_PACKAGE.presentation..") && it.name.endsWith("ViewModel")
        }
        all
            .flatMap { it.functions(includeNested = false, includeLocal = false) }
            .filter { it.hasPublicOrDefaultModifier }
            .requireNotEmpty("$rule (public functions)")
            .assertTrue(additionalMessage = "The only public function of a ViewModel is onIntent") {
                it.name == INTENT_HANDLER
            }
        all
            .flatMap { it.properties(includeNested = false) }
            .filter { it.hasPublicOrDefaultModifier }
            .requireNotEmpty("$rule (public properties)")
            .assertFalse(additionalMessage = "ViewModels expose state only as a read-only stream") {
                MUTABLE_TYPE.containsMatchIn(it.text)
            }
    }

    @Test
    fun `Use case shape`() {
        val rule = "Use case shape"
        val useCases = scope.classes().withNameEndingWith("UseCase").requireNotEmpty(rule)
        useCases.assertTrue(additionalMessage = "Use cases live in the domain layer") {
            it.resideInPackage("$ROOT_PACKAGE.domain..")
        }
        useCases.assertTrue(additionalMessage = "A use case has exactly one public function: operator fun invoke") {
            val public =
                it
                    .functions(includeNested = false, includeLocal = false)
                    .filter { fn -> fn.hasPublicOrDefaultModifier }
            public.size == 1 && public.single().name == "invoke" && public.single().hasOperatorModifier
        }
    }

    @Test
    fun `Repository contract and implementation split`() {
        val rule = "Repository contract and implementation split"
        val contracts = scope.interfaces().withNameEndingWith("Repository").requireNotEmpty(rule)
        contracts.assertTrue(additionalMessage = "Repository interfaces live in the domain layer") {
            it.resideInPackage("$ROOT_PACKAGE.domain..")
        }
        val domainContracts = contracts.filter { it.resideInPackage("$ROOT_PACKAGE.domain..") }.map { it.name }.toSet()
        scope
            .classes()
            .filter { it.resideInPackage("$ROOT_PACKAGE.data..") }
            .filter { it.name.endsWith("Repository") || it.name.endsWith("RepositoryImpl") }
            .requireNotEmpty("$rule (implementations)")
            .assertTrue(additionalMessage = REPOSITORY_IMPL_MESSAGE) { impl ->
                impl.hasParent { it.name in domainContracts }
            }
    }

    @Test
    fun `Rules never pass vacuously`() {
        val error =
            assertThrows(AssertionError::class.java) {
                scope.classes().filter { it.resideInPackage("$ROOT_PACKAGE.doesnotexist..") }.requireNotEmpty("probe")
            }
        assertTrue(error.message.orEmpty().contains("matched no declarations"))
    }

    private fun featureViewModels(): List<KoClassDeclaration> =
        viewModels.filter { it.resideInPackage("$ROOT_PACKAGE.presentation..") && !it.hasAbstractModifier }

    private fun KoNameProvider.isIntentOrEffect() = name.endsWith("Intent") || name.endsWith("Effect")

    private companion object {
        val LAYERS = listOf("presentation", "domain", "data")
        const val THEME_PACKAGE = "$ROOT_PACKAGE.ui.theme"

        /** Files allowed directly in the root package: app entry point and composition root. */
        val ROOT_PACKAGE_FILES = setOf("MainActivity", "AppContainer")
        const val INTENT_HANDLER = "onIntent"
        const val DOMAIN_IMPORT_MESSAGE = "Domain must not import Android, AndroidX, presentation or data"
        const val REPOSITORY_IMPL_MESSAGE = "Repository implementations must implement a domain repository interface"
        val MUTABLE_TYPE = Regex("""\bMutable[A-Z]\w*""")
    }
}
