package com.example.pocketagent.konsist

import com.lemonappdev.konsist.api.Konsist
import com.lemonappdev.konsist.api.verify.assertFalse
import org.junit.Test

// ---- Reviewed allowlists: change these only in a reviewed diff (design D10). ----

/** Hosts that may be used with `http://` (local development and the emulator's host loopback). */
private val LOOPBACK_HOSTS = setOf("localhost", "127.0.0.1", "10.0.2.2")

/** Files (by name, without .kt) allowed to enable WebView JavaScript or add a JavaScript interface. */
private val WEBVIEW_JAVASCRIPT_ALLOWLIST = emptySet<String>()

/** The designated logging component: the only file that may use android.util.Log. */
private const val DESIGNATED_LOGGER_FILE = "AndroidAppLogger"

/** Import prefixes of HTTP client APIs, which only the data layer may use. */
private val HTTP_CLIENT_IMPORTS =
    listOf(
        "java.net.HttpURLConnection",
        "javax.net.ssl.HttpsURLConnection",
        "okhttp3.",
        "io.ktor.client.",
        "retrofit2.",
    )

// ------------------------------------------------------------------------------------

/**
 * Source-level security rules (specs/security-conformance/spec.md).
 * Uses scopeFromProduction(), so test sources (fake tokens, loopback URLs) are never checked.
 * One test per spec requirement; each test name is the requirement name.
 */
class SecurityRulesTest {
    private val scope = Konsist.scopeFromProduction()

    @Test
    fun `No hardcoded secrets`() {
        scope
            .properties(includeNested = true)
            .requireNotEmpty("No hardcoded secrets")
            .assertFalse(
                additionalMessage = SECRET_MESSAGE,
            ) {
                CREDENTIAL_NAME.containsMatchIn(it.name) && STRING_LITERAL_INITIALIZER.containsMatchIn(it.text)
            }
    }

    @Test
    fun `No cleartext URLs`() {
        scope.files
            .requireNotEmpty(
                "No cleartext URLs",
            ).assertFalse(additionalMessage = "Cleartext http:// URL to a non-loopback host") { file ->
                CLEARTEXT_URL.findAll(file.text).any { it.groupValues[1].lowercase() !in LOOPBACK_HOSTS }
            }
    }

    @Test
    fun `Controlled logging`() {
        val files = scope.files.requireNotEmpty("Controlled logging")
        files
            .filter { it.name == DESIGNATED_LOGGER_FILE }
            .requireNotEmpty("Controlled logging (designated logger $DESIGNATED_LOGGER_FILE)")
        files.assertFalse(additionalMessage = "Use AppLogger instead of android.util.Log") { file ->
            file.name != DESIGNATED_LOGGER_FILE &&
                (file.imports.any { it.name.startsWith(PLATFORM_LOG) } || QUALIFIED_LOG_CALL.containsMatchIn(file.text))
        }
    }

    @Test
    fun `No world-accessible file modes`() {
        scope.files.requireNotEmpty("No world-accessible file modes").assertFalse(
            additionalMessage = "MODE_WORLD_READABLE / MODE_WORLD_WRITEABLE expose app files to other apps",
        ) { WORLD_ACCESSIBLE_MODE.containsMatchIn(it.text) }
    }

    @Test
    fun `Restricted WebView JavaScript`() {
        scope.files.requireNotEmpty("Restricted WebView JavaScript").assertFalse(
            additionalMessage = "WebView JavaScript enabled outside WEBVIEW_JAVASCRIPT_ALLOWLIST",
        ) { file -> file.name !in WEBVIEW_JAVASCRIPT_ALLOWLIST && WEBVIEW_JAVASCRIPT.containsMatchIn(file.text) }
    }

    @Test
    fun `Network access confined to data layer`() {
        scope.files
            .filter { file ->
                NON_DATA_LAYERS.any {
                    file.packagee
                        ?.name
                        .orEmpty()
                        .startsWith("$ROOT_PACKAGE.$it")
                }
            }.requireNotEmpty("Network access confined to data layer")
            .flatMap { it.imports }
            .assertFalse(additionalMessage = "HTTP client APIs may only be used in the data layer") { import ->
                HTTP_CLIENT_IMPORTS.any { import.name.startsWith(it) }
            }
    }

    @Test
    fun `Security rules scoped to production code`() {
        scope.files.requireNotEmpty("Security rules scoped to production code").assertFalse(
            additionalMessage = "The security scope must not contain test sources",
        ) { file -> TEST_SOURCE_DIRS.any { file.path.contains(it) } }
    }

    private companion object {
        val CREDENTIAL_NAME = Regex("""(?i)(api_?key|secret|token|password|passwd|credential)|(^key$)|(Key$)|(_KEY$)""")
        val STRING_LITERAL_INITIALIZER = Regex("""=\s*"""")
        val CLEARTEXT_URL = Regex(""""http://([^/:"?#\s]+)""")
        val WORLD_ACCESSIBLE_MODE = Regex("""\bMODE_WORLD_(READABLE|WRITEABLE)\b""")
        val WEBVIEW_JAVASCRIPT =
            Regex("""javaScriptEnabled\s*=\s*true|setJavaScriptEnabled\(\s*true\s*\)|addJavascriptInterface\(""")
        const val SECRET_MESSAGE = "Credential-named property set to a string literal; use BuildConfig or runtime input"
        const val PLATFORM_LOG = "android.util.Log"

        /** A fully qualified call such as `android.util.Log.d(...)`, used without an import. */
        val QUALIFIED_LOG_CALL = Regex("""\bandroid\.util\.Log\.[a-z]\w*\(""")
        val NON_DATA_LAYERS = listOf("presentation", "domain")
        val TEST_SOURCE_DIRS = listOf("/src/test/", "/src/androidTest/")
    }
}
