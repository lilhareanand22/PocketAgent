package com.example.pocketagent.presentation.home

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Compose UI test on Robolectric: runs on the JVM, no device needed (design D11). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [37])
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun rendersGreetingFromState() {
        composeRule.setContent {
            HomeScreen(state = HomeState(greeting = "Hello Android!"), onIntent = {})
        }

        composeRule.onNodeWithText("Hello Android!").assertIsDisplayed()
    }

    @Test
    fun clickingGreetingSendsIntent() {
        val intents = mutableListOf<HomeIntent>()
        composeRule.setContent {
            HomeScreen(state = HomeState(greeting = "Hello Android!"), onIntent = { intents += it })
        }

        composeRule.onNodeWithText("Hello Android!").performClick()

        assertEquals(listOf<HomeIntent>(HomeIntent.GreetingClicked), intents)
    }
}
