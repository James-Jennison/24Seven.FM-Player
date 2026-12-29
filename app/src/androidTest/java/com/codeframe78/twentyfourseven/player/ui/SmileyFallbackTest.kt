package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonCatalog
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonChoice
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonGroup
import com.codeframe78.twentyfourseven.player.domain.ChatEmoticonTab
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatMessagePart
import java.io.IOException
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SmileyFallbackTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun aSmileyThatCannotBeReadShowsItsTextCode() {
        val store = smileyStore { throw IOException("offline") }
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSmileyStore provides store) {
                    ChatLine(
                        ChatMessage(
                            "MorG",
                            "-dead-",
                            parts = listOf(ChatMessagePart.Emoticon("-dead-", "https://station.test/s.svg#dead")),
                        ),
                        ownNick = null,
                    )
                }
            }
        }

        // The inline picture's text is in the line's semantics either way, so wait for the picture itself to go.
        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithContentDescription("-dead- emoticon").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("-dead-", substring = true).assertExists()
    }

    @Test
    fun aPickerSmileyThatCannotBeReadShowsItsCode() {
        val store = smileyStore { throw IOException("offline") }
        val smiley = ChatEmoticonChoice(
            "-dead-",
            "Dead",
            ChatMessagePart.Emoticon("Dead", "https://station.test/s.svg#dead"),
        )
        composeRule.setContent {
            MaterialTheme {
                CompositionLocalProvider(LocalSmileyStore provides store) {
                    ChatEmoticonPicker(
                        stationName = "StreamingSoundtracks.com",
                        catalog = ChatEmoticonCatalog(
                            listOf(ChatEmoticonTab("faces", "Common", listOf(ChatEmoticonGroup("Everyday", listOf(smiley))))),
                        ),
                        isLoading = false,
                        errorMessage = null,
                        draft = "",
                        notice = null,
                        onRetry = {},
                        onPick = {},
                        onDismiss = {},
                    )
                }
            }
        }

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("-dead-").fetchSemanticsNodes().isNotEmpty()
        }
    }
}
