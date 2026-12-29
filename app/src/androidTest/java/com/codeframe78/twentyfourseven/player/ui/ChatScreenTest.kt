package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import com.codeframe78.twentyfourseven.player.domain.AgeGateStatus
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.CURRENT_COMMUNITY_TERMS_VERSION
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Rule
import org.junit.Test

class ChatScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val station = Station(
        id = StationId("sst"),
        name = "StreamingSoundtracks.com",
        shortName = "SST",
        description = "Live radio",
        websiteUrl = "https://streamingsoundtracks.com/",
        capabilities = StationCapabilities(supportsAuthentication = true, supportsChat = true),
    )

    private var state by mutableStateOf(
        MainUiState(
            stations = listOf(station),
            selectedStation = station,
            destination = MainDestination.Chat,
            auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
            chat = chatState((30 downTo 1).map(::message)),
            communitySafety = CommunitySafetyState(
                ageGateStatus = AgeGateStatus.Adult,
                acceptedTermsVersion = CURRENT_COMMUNITY_TERMS_VERSION,
                communityContentVisible = true,
                messageActionsHintSeen = true,
            ),
        ),
    )

    @Test
    fun aNewMessageIsShownToAReaderOnTheNewestLine() {
        show()

        composeRule.runOnIdle { prepend("Just arrived") }

        composeRule.onNodeWithText("Just arrived", substring = true).assertIsDisplayed()
    }

    @Test
    fun aNewMessageLeavesAReaderOfOlderLinesWhereTheyAre() {
        show()
        composeRule.onNodeWithTag("chat_list").performScrollToIndex(29)

        composeRule.runOnIdle { prepend("Just arrived") }

        composeRule.onNodeWithText("Line number 1.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Just arrived", substring = true).assertDoesNotExist()
    }

    @Test
    fun typedTextSurvivesAnotherTabAndAReload() {
        show()
        composeRule.onNodeWithText("Message").performTextInput("Half typed")

        composeRule.runOnIdle { state = state.copy(destination = MainDestination.Queue) }
        composeRule.runOnIdle { state = state.copy(destination = MainDestination.Chat) }
        composeRule.onNodeWithText("Half typed").assertIsDisplayed()

        val ready = composeRule.runOnIdle { state.chat!! }
        composeRule.runOnIdle { state = state.copy(chat = ready.copy(status = ChatLoadStatus.Loading)) }
        composeRule.runOnIdle { state = state.copy(chat = ready) }
        composeRule.onNodeWithText("Half typed").assertIsDisplayed()
    }

    @Test
    fun theCounterShowsTheLengthTheStationCounts() {
        show()

        composeRule.onNodeWithText("Message").performTextInput("\uD83D\uDCAB".repeat(29))

        composeRule.onNodeWithText("261/255", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun aStaleChatSaysSoAndAnUnconfirmedSendWaits() {
        state = state.copy(
            chatDraft = "Hello",
            chat = state.chat!!.copy(
                errorMessage = "Chat could not be refreshed. Showing earlier messages.",
                isAwaitingSendCheck = true,
            ),
        )
        show()

        composeRule.onNodeWithTag("chat_refresh_notice").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Send").assertIsNotEnabled()
    }

    @Test
    fun aSessionFoundExpiredBySendingStillSaysWhy() {
        state = state.copy(
            auth = AuthState(station.id, AuthStatus.Expired),
            chat = state.chat!!.copy(sendErrorMessage = "Not sent: the station says you are signed out."),
        )
        show()

        composeRule.onNodeWithText("Not sent: the station says you are signed out.").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in from More to send messages.").assertIsDisplayed()
    }

    private fun show() = composeRule.setContent {
        MaterialTheme {
            RadioApp(
                state = state,
                onSelectStation = {},
                onSelectDestination = {},
                onPlay = {},
                onPause = {},
                onStop = {},
                onRefreshQueue = {},
                onChatDraftChange = { _, text -> state = state.copy(chatDraft = text) },
            )
        }
    }

    private fun prepend(text: String) {
        val chat = state.chat!!
        state = state.copy(chat = chat.copy(messages = listOf(ChatMessage("Other", text)) + chat.messages))
    }

    private fun message(number: Int) = ChatMessage("Other", "Line number $number.")

    private fun chatState(messages: List<ChatMessage>) =
        ChatState(StationId("sst"), ChatLoadStatus.Ready, messages = messages)
}
