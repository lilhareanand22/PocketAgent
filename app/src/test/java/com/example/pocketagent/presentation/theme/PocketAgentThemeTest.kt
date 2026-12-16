package com.example.pocketagent.presentation.theme

import android.app.Application
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Checks that the theme follows the system light/dark setting. Runs on API 30, where dynamic
 * color does not exist, so the fixed fallback palette must be used.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [30], application = Application::class)
class PocketAgentThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun currentScheme(): ColorScheme {
        lateinit var scheme: ColorScheme
        composeRule.setContent {
            PocketAgentTheme { scheme = MaterialTheme.colorScheme }
        }
        composeRule.waitForIdle()
        return scheme
    }

    @Test
    @Config(qualifiers = "notnight")
    fun `light system setting uses the light fallback palette`() {
        assertEquals(PocketAgentLightColors.primary, currentScheme().primary)
    }

    @Test
    @Config(qualifiers = "night")
    fun `dark system setting uses the dark fallback palette`() {
        assertEquals(PocketAgentDarkColors.primary, currentScheme().primary)
    }
}
