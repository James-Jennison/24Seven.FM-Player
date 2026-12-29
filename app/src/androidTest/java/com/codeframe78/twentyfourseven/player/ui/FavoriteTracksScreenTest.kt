package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteTrack
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksLoadStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksState
import com.codeframe78.twentyfourseven.player.domain.RankedFavoritesState
import com.codeframe78.twentyfourseven.player.domain.RankedFavoritesStatus
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationId
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class FavoriteTracksScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val station = Station(
        id = StationId("sst"),
        name = "StreamingSoundtracks.com",
        shortName = "SST",
        description = "Live radio",
        websiteUrl = "https://streamingsoundtracks.com/",
        capabilities = StationCapabilities(
            supportsAuthentication = true,
            supportsFavorites = true,
            supportsFavoriteManagement = true,
        ),
    )
    private val tracks = listOf(FavoriteTrack(1, "Opening", "Album", "Composer", songId = "11"))
    private val state = MainUiState(
        stations = listOf(station),
        selectedStation = station,
        destination = MainDestination.Favorites,
        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
        favorites = FavoriteTracksState(
            station.id,
            FavoriteTracksLoadStatus.Ready,
            tracks = tracks,
            ranked = RankedFavoritesState(RankedFavoritesStatus.Ready, tracks, loadedPages = 1),
        ),
    )
    private var listRefreshes = 0
    private var rankedRefreshes = 0

    @Composable
    private fun Screen() {
        MaterialTheme {
            CompositionLocalProvider(
                LocalStationExtrasActions provides StationExtrasActions(onRefreshRankedFavorites = { rankedRefreshes++ }),
            ) {
                FavoriteTracksScreen(state, PaddingValues(), { listRefreshes++ }, {}, {}, {})
            }
        }
    }

    @Test
    fun refreshReadsTheRankingWhileItIsShown() {
        composeRule.setContent { Screen() }
        composeRule.onNodeWithTag("favorites_view_ranking").performClick()

        composeRule.onNodeWithContentDescription("Refresh favorite tracks").performClick()

        composeRule.runOnIdle {
            assertEquals(1, rankedRefreshes)
            assertEquals(0, listRefreshes)
        }
    }

    @Test
    fun theChosenSortOrderSurvivesRecreation() {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent { Screen() }
        val chosen = FavoriteTrackSortOrder.Year
        composeRule.onNodeWithTag("favorite_track_sort").performClick()
        composeRule.onNodeWithText(chosen.label).performClick()

        restoration.emulateSavedInstanceStateRestore()

        composeRule.onNodeWithText("Sort: ${chosen.label}").assertExists()
    }
}
