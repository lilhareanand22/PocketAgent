package com.example.pocketagent.presentation.chat

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.pocketagent.domain.model.AiError
import com.example.pocketagent.domain.model.ChatMessage
import com.example.pocketagent.domain.model.ChatRole
import com.example.pocketagent.presentation.theme.PocketAgentTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The stateless [ChatScreen] under Robolectric (design D9): each test draws one [ChatUiState]
 * and checks what is shown and which callbacks the buttons call. No ViewModel, no network.
 */
@RunWith(AndroidJUnit4::class)
@Config(application = Application::class)
class ChatScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    /** Names of the callbacks the screen called, in order. */
    private val calls = mutableListOf<String>()

    private val exchange =
        listOf(
            ChatMessage(ChatRole.USER, "What is an LLM?"),
            ChatMessage(ChatRole.ASSISTANT, "A large language model."),
        )

    private fun show(state: ChatUiState) {
        composeRule.setContent {
            PocketAgentTheme {
                ChatScreen(
                    uiState = state,
                    onInputChange = { calls += "input:$it" },
                    onSend = { calls += "send" },
                    onRetry = { calls += "retry" },
                    onDismissError = { calls += "dismiss" },
                    onClear = { calls += "clear" },
                )
            }
        }
    }

    private fun node(text: String) = composeRule.onNodeWithText(text)

    private fun sendButton() = composeRule.onNodeWithContentDescription("Send")

    private fun clearButton() = composeRule.onNodeWithContentDescription("Clear conversation")

    @Test
    fun `shows the title and the user and assistant bubbles`() {
        show(ChatUiState(messages = exchange))

        node("AI Chat").assertIsDisplayed()
        node("What is an LLM?").assertIsDisplayed()
        node("A large language model.").assertIsDisplayed()
    }

    @Test
    fun `scrolls to the newest message`() {
        val many = (1..40).map { ChatMessage(if (it % 2 == 1) ChatRole.USER else ChatRole.ASSISTANT, "Message $it") }

        show(ChatUiState(messages = many))
        composeRule.waitForIdle()

        node("Message 40").assertIsDisplayed()
    }

    @Test
    fun `shows thinking and disables send while a reply is pending`() {
        show(ChatUiState(messages = exchange.take(1), input = "Next question", isSending = true))

        composeRule.onNodeWithTag(CHAT_THINKING_TAG).assertIsDisplayed()
        node("Thinking…").assertIsDisplayed()
        sendButton().assertIsNotEnabled()
    }

    @Test
    fun `send is disabled for blank input`() {
        show(ChatUiState(input = "   "))

        sendButton().assertIsNotEnabled()
    }

    @Test
    fun `send is enabled for text and reports the tap`() {
        show(ChatUiState(input = "Hello"))

        sendButton().assertIsEnabled().performClick()

        assertEquals(listOf("send"), calls)
    }

    @Test
    fun `clear is disabled for an empty conversation`() {
        show(ChatUiState())

        clearButton().assertIsNotEnabled()
    }

    @Test
    fun `clear is enabled with messages and reports the tap`() {
        show(ChatUiState(messages = exchange))

        clearButton().assertIsEnabled().performClick()

        assertEquals(listOf("clear"), calls)
    }

    @Test
    fun `error card shows the message with retry and dismiss`() {
        show(ChatUiState(messages = exchange.take(1), error = AiError.Timeout))

        composeRule.onNodeWithTag(CHAT_ERROR_TAG).assertIsDisplayed()
        node("The model took too long to answer. Try again.").assertIsDisplayed()
        node("Retry").performClick()
        node("Dismiss").performClick()

        assertEquals(listOf("retry", "dismiss"), calls)
    }

    @Test
    fun `quota and rate limit have different messages`() {
        show(ChatUiState(error = AiError.QuotaExceeded))

        node(
            "Your OpenAI account has no remaining credit. " +
                "Add credit in the OpenAI dashboard; retrying will not help until then.",
        ).assertIsDisplayed()
    }

    @Test
    fun `server error shows its status code`() {
        show(ChatUiState(error = AiError.Server(503)))

        node("OpenAI had a problem on its side (HTTP 503). Try again in a moment.").assertIsDisplayed()
    }

    @Test
    fun `invalid response shows the provider's message`() {
        show(ChatUiState(error = AiError.InvalidResponse("The model `gpt-x` does not exist.")))

        node("The reply could not be used.").assertIsDisplayed()
        node("The model `gpt-x` does not exist.").assertIsDisplayed()
    }

    @Test
    fun `an invalid key offers no retry`() {
        show(ChatUiState(error = AiError.InvalidApiKey))

        node("The API key was rejected. Check OPENAI_API_KEY in local.properties.").assertIsDisplayed()
        node("Dismiss").assertIsDisplayed()
        node("Retry").assertDoesNotExist()
    }

    @Test
    fun `a missing key error offers no retry`() {
        show(ChatUiState(error = AiError.MissingApiKey))

        node("Retry").assertDoesNotExist()
    }

    @Test
    fun `missing key banner explains where to add the key`() {
        show(ChatUiState(isConfigured = false))

        composeRule.onNodeWithTag(CHAT_MISSING_KEY_TAG).assertIsDisplayed()
        node("No API key configured").assertIsDisplayed()
        node("Add OPENAI_API_KEY=your-key to local.properties, then rebuild the app.").assertIsDisplayed()
    }

    @Test
    fun `no banner when a key is configured`() {
        show(ChatUiState(isConfigured = true))

        composeRule.onNodeWithTag(CHAT_MISSING_KEY_TAG).assertDoesNotExist()
    }
}
