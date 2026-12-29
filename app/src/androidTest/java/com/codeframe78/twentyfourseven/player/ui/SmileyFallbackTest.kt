package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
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

        composeRule.waitUntil(5_000) {
            composeRule.onAllNodesWithText("-dead-", substring = true).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithText("-dead-", substring = true).assertExists()
    }
}
