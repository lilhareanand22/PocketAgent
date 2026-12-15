package com.example.pocketagent.presentation.components

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class PlaceholderContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `shows title, description and phase`() {
        composeRule.setContent {
            PocketAgentTheme {
                PlaceholderContent(title = "Structured Output", description = "Parse JSON into Kotlin.", phase = 5)
            }
        }

        composeRule.onNodeWithText("Structured Output").assertIsDisplayed()
        composeRule.onNodeWithText("Parse JSON into Kotlin.").assertIsDisplayed()
        composeRule.onNodeWithText("Coming in Phase 5").assertIsDisplayed()
    }
}
