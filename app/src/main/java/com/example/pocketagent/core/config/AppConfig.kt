package com.example.pocketagent.core.config

/**
 * The app's remote configuration, in one place (spec: app-configuration).
 *
 * Values come from BuildConfig (see [ConfigModule]), which the build fills from the
 * git-ignored `local.properties`. Tests build an [AppConfig] directly with fake values.
 *
 * SECURITY: a key compiled into the app can be extracted from the APK. That is acceptable
 * for this local learning project only; production apps should call OpenAI through
 * their own backend instead.
 */
class AppConfig(
    /** The OpenAI API key. Never log it or show it in the UI. */
    val openAiApiKey: String,
    val openAiModel: String,
    val openAiBaseUrl: String = OPENAI_BASE_URL,
    val dummyJsonBaseUrl: String = DUMMY_JSON_BASE_URL,
) {
    /** True when a non-blank key was configured; the UI uses this to explain what is missing. */
    val hasOpenAiApiKey: Boolean get() = openAiApiKey.isNotBlank()

    /**
     * Prints the key only as present or missing, so logging the whole config is safe.
     * (A `data class` would print every property, which is why this is a plain class.)
     */
    override fun toString(): String =
        "AppConfig(openAiApiKey=${if (hasOpenAiApiKey) "<present>" else "<missing>"}, " +
            "openAiModel=$openAiModel, openAiBaseUrl=$openAiBaseUrl, dummyJsonBaseUrl=$dummyJsonBaseUrl)"

    companion object {
        // Retrofit requires base URLs that end with "/".
        const val OPENAI_BASE_URL = "https://api.openai.com/v1/"
        const val DUMMY_JSON_BASE_URL = "https://dummyjson.com/"
    }
}
