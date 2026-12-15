package com.example.pocketagent.core.config

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppConfigTest {
    @Test
    fun `toString never contains the key`() {
        val config = AppConfig(openAiApiKey = "sk-secret-123", openAiModel = "test-model")

        val text = config.toString()

        assertFalse(text.contains("sk-secret-123"))
        assertTrue(text.contains("openAiApiKey=<present>"))
    }

    @Test
    fun `toString reports a missing key`() {
        val config = AppConfig(openAiApiKey = "", openAiModel = "test-model")

        assertTrue(config.toString().contains("openAiApiKey=<missing>"))
    }

    @Test
    fun `blank key is reported as missing`() {
        assertFalse(AppConfig(openAiApiKey = "", openAiModel = "m").hasOpenAiApiKey)
        assertFalse(AppConfig(openAiApiKey = "   ", openAiModel = "m").hasOpenAiApiKey)
        assertTrue(AppConfig(openAiApiKey = "sk-test", openAiModel = "m").hasOpenAiApiKey)
    }

    @Test
    fun `model is passed through`() {
        assertEquals("custom-model", AppConfig(openAiApiKey = "", openAiModel = "custom-model").openAiModel)
    }

    @Test
    fun `default base URLs are the documented ones and end with a slash`() {
        val config = AppConfig(openAiApiKey = "", openAiModel = "m")

        assertEquals("https://api.openai.com/v1/", config.openAiBaseUrl)
        assertEquals("https://dummyjson.com/", config.dummyJsonBaseUrl)
        assertTrue(config.openAiBaseUrl.endsWith("/"))
        assertTrue(config.dummyJsonBaseUrl.endsWith("/"))
    }
}
