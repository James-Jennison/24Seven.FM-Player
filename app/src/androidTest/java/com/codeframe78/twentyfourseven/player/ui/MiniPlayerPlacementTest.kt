package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.AgeGateStatus
import com.codeframe78.twentyfourseven.player.domain.CURRENT_COMMUNITY_TERMS_VERSION
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** On a portrait phone the mini player and the navigation bar are both at the bottom, one above the other. */
class MiniPlayerPlacementTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val station = Station(
        id = StationId("sst"),
        name = "StreamingSoundtracks.com",
        shortName = "SST",
        description = "Movie, game, TV and anime scores",
        websiteUrl = "https://www.streamingsoundtracks.com/",
        capabilities = StationCapabilities(supportsChat = true, supportsAuthentication = true),
    )

    private var state by mutableStateOf(
        MainUiState(
            stations = listOf(station),
            selectedStation = station,
            destination = MainDestination.Chat,
            auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
            chat = ChatState(station.id, ChatLoadStatus.Ready),
            communitySafety = CommunitySafetyState(
                ageGateStatus = AgeGateStatus.Adult,
                acceptedTermsVersion = CURRENT_COMMUNITY_TERMS_VERSION,
                communityContentVisible = true,
            ),
        ),
    )

    private fun show() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(360.dp, 760.dp)) {
                    RadioApp(
                        state = state,
                        onSelectStation = {},
                        onSelectDestination = { state = state.copy(destination = it) },
                        onPlay = {},
                        onPause = {},
                        onStop = {},
                        onRefreshQueue = {},
                    )
                }
            }
        }
    }

    private fun bounds(tag: String) = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    @Test
    fun theMiniPlayerSitsAboveTheNavigationBarAndCanBeTapped() {
        show()

        val mini = bounds("persistent_mini_player")
        val bar = bounds("phone_navigation_bar")
        assertTrue("mini player $mini overlaps navigation bar $bar", mini.bottom <= bar.top)

        composeRule.onNodeWithTag("persistent_mini_player").performClick()
        composeRule.runOnIdle { assertEquals(MainDestination.Player, state.destination) }
    }

    @Test
    fun noDestinationPutsContentUnderTheBottomBars() {
        show()

        for (destination in MainDestination.entries) {
            composeRule.runOnIdle { state = state.copy(destination = destination) }
            composeRule.waitForIdle()
            val barTop = bounds("phone_navigation_bar").top
            val limit = if (destination == MainDestination.Player) barTop else bounds("persistent_mini_player").top
            if (destination != MainDestination.Player) {
                assertTrue("$destination: the navigation bar covers the mini player", bounds("persistent_mini_player").bottom <= barTop)
            }
            var checked = 0
            fun check(node: SemanticsNode) {
                val tag = node.config.getOrNull(SemanticsProperties.TestTag)
                if (tag == "persistent_mini_player" || tag == "phone_navigation_bar") return
                val scrolls = SemanticsActions.ScrollBy in node.config
                if ((node.children.isEmpty() || scrolls) && node.boundsInRoot.height > 0f) {
                    checked++
                    assertTrue(
                        "$destination: ${node.config} at ${node.boundsInRoot} runs below $limit",
                        node.boundsInRoot.bottom <= limit + 1f,
                    )
                }
                node.children.forEach(::check)
            }
            check(composeRule.onRoot().fetchSemanticsNode())
            assertTrue("$destination: nothing was checked", checked > 0)
        }
    }
}
