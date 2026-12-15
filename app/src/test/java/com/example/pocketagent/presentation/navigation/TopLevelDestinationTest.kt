package com.example.pocketagent.presentation.navigation

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class TopLevelDestinationTest {
    @Test
    fun `destinations are in the order the spec requires`() {
        val context = ApplicationProvider.getApplicationContext<Application>()

        val labels = TopLevelDestination.entries.map { context.getString(it.labelRes) }

        assertEquals(listOf("Chat", "Agent", "Structured", "Guardrails", "Eval Lab"), labels)
    }

    @Test
    fun `chat is the start destination`() {
        assertEquals(TopLevelDestination.CHAT, TopLevelDestination.START)
        assertEquals(TopLevelDestination.START, TopLevelDestination.entries.first())
    }
}
