package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.ForcedSize
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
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
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FavoriteTracksRestorationTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val station = Station(
        id = StationId("sst"),
        name = "Test station",
        shortName = "Test",
        description = "Local restoration fixture",
        websiteUrl = "https://example.invalid",
        capabilities = StationCapabilities(
            supportsAuthentication = true,
            supportsFavorites = true,
            supportsFavoriteManagement = true,
        ),
    )

    // Input, position, alphabetical and ranked orders deliberately differ.
    // No streams, artwork URLs, requestable tracks or repository access are used.
    private val zulu = FavoriteTrack(1, "Zulu target", "", "")
    private val alpha = FavoriteTrack(2, "Alpha target", "", "")
    private val middle = FavoriteTrack(3, "Middle other", "", "")

    @Test
    fun restoresSortAndVisibleOrder() {
        val restoration = showFavorites()

        assertSort("Favorites order")
        assertRowOrder(1, 2, 3)
        selectTrackNameSort()
        assertSort("Track Name")
        assertRowOrder(2, 3, 1)

        // Exercises the Android Compose saved-state registry, disposing and
        // recreating the composition rather than merely recomposing it.
        restoration.emulateSavedInstanceStateRestore()

        assertSort("Track Name")
        assertRowOrder(2, 3, 1)
    }

    @Test
    fun stationChangeResetsSort() {
        val state = mutableStateOf(fixtureState(station))
        val restoration = showFavorites { state.value }
        selectTrackNameSort()
        replaceFilter("target")
        assertRowOrder(2, 1)
        selectView("favorites_view_ranking")
        assertRowOrder(1, 2)

        val secondStation = station.copy(id = StationId("1980s"))
        composeRule.runOnIdle { state.value = fixtureState(secondStation) }
        assertResetState()

        // Returning to the first station must reset, not revive a per-station
        // cached sort/filter/ranking selection.
        composeRule.runOnIdle { state.value = fixtureState(station) }
        assertResetState()

        restoration.emulateSavedInstanceStateRestore()
        assertResetState()
    }

    @Test
    fun restoresFilterAndRanking() {
        val restoration = showFavorites()
        selectTrackNameSort()
        replaceFilter("target")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)

        restoration.emulateSavedInstanceStateRestore()
        assertSort("Track Name")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)

        selectView("favorites_view_ranking")
        assertRankingSelected()
        // Ranking retains station-provided order, unaffected by the full-list
        // sort and filter.
        assertRowOrder(1, 2)

        restoration.emulateSavedInstanceStateRestore()
        assertRankingSelected()
        assertRowOrder(1, 2)

        selectView("favorites_view_all")
        assertSort("Track Name")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun restoresSortAcrossAdaptiveLayoutChange() {
        val state = mutableStateOf(fixtureState(station))
        val size = mutableStateOf(DpSize(400.dp, 900.dp))
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            DeviceConfigurationOverride(DeviceConfigurationOverride.ForcedSize(size.value)) {
                MaterialTheme {
                    RadioApp(
                        state = state.value,
                        onSelectStation = {},
                        onSelectDestination = {},
                        onPlay = {},
                        onPause = {},
                        onStop = {},
                        onRefreshQueue = {},
                    )
                }
            }
        }

        composeRule.onNodeWithTag("phone_navigation_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("tablet_navigation_rail").assertDoesNotExist()
        assertResetState()
        selectTrackNameSort()
        assertSort("Track Name")
        assertRowOrder(2, 3, 1)
        replaceFilter("target")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)

        composeRule.runOnIdle { size.value = DpSize(900.dp, 600.dp) }
        composeRule.onNodeWithTag("tablet_navigation_rail").assertIsDisplayed()
        composeRule.onNodeWithTag("phone_navigation_bar").assertDoesNotExist()
        assertSort("Track Name")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)

        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithTag("tablet_navigation_rail").assertIsDisplayed()
        assertSort("Track Name")
        assertFilter("target")
        assertRowOrder(2, 1)
        selectView("favorites_view_ranking")
        assertRankingSelected()
        assertRowOrder(1, 2)

        composeRule.runOnIdle { size.value = DpSize(400.dp, 900.dp) }
        composeRule.onNodeWithTag("phone_navigation_bar").assertIsDisplayed()
        composeRule.onNodeWithTag("tablet_navigation_rail").assertDoesNotExist()
        assertRankingSelected()
        assertRowOrder(1, 2)
        restoration.emulateSavedInstanceStateRestore()
        assertRankingSelected()
        assertRowOrder(1, 2)
        selectView("favorites_view_all")
        assertSort("Track Name")
        assertFilter("target")
        assertCount("2 of 3 tracks")
        assertRowOrder(2, 1)

        composeRule.onNodeWithTag("favorite_track_sort").performScrollTo().performClick()
        composeRule.onNodeWithText("Favorites order").performClick()
        assertSort("Favorites order")
        assertRowOrder(1, 2)
        composeRule.runOnIdle { size.value = DpSize(900.dp, 600.dp) }
        composeRule.onNodeWithTag("tablet_navigation_rail").assertIsDisplayed()
        restoration.emulateSavedInstanceStateRestore()
        assertSort("Favorites order")
        assertFilter("target")
        assertRowOrder(1, 2)

        selectTrackNameSort()
        selectView("favorites_view_ranking")
        val secondStation = station.copy(id = StationId("1980s"))
        composeRule.runOnIdle { state.value = fixtureState(secondStation) }
        assertResetState()
        composeRule.runOnIdle { state.value = fixtureState(station) }
        assertResetState()

        selectTrackNameSort()
        replaceFilter("target")
        selectView("favorites_view_ranking")
        composeRule.runOnIdle { state.value = state.value.copy(destination = MainDestination.Queue) }
        composeRule.onNodeWithTag("favorite_tracks_list").assertDoesNotExist()
        composeRule.runOnIdle { state.value = state.value.copy(destination = MainDestination.Favorites) }
        assertResetState()
        restoration.emulateSavedInstanceStateRestore()
        assertResetState()
    }

    private fun fixtureState(selected: Station) = MainUiState(
        stations = listOf(selected),
        selectedStation = selected,
        destination = MainDestination.Favorites,
        auth = AuthState(selected.id, AuthStatus.SignedIn),
        favorites = FavoriteTracksState(
            stationId = selected.id,
            status = FavoriteTracksLoadStatus.Ready,
            tracks = listOf(middle, zulu, alpha),
            ranked = RankedFavoritesState(
                status = RankedFavoritesStatus.Ready,
                tracks = listOf(zulu, alpha),
                loadedPages = 1,
                hasMore = false,
            ),
        ),
    )

    private fun showFavorites(
        state: () -> MainUiState = { fixtureState(station) },
    ): StateRestorationTester {
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme {
                RadioApp(
                    state = state(),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }
        return restoration
    }

    private fun selectTrackNameSort() {
        composeRule.onNodeWithTag("favorite_track_sort")
            .performScrollTo().performClick()
        composeRule.onNodeWithText("Track Name").performClick()
    }

    private fun assertSort(label: String) {
        composeRule.onNodeWithTag("favorite_track_sort").performScrollTo()
        composeRule.onNodeWithText("Sort: $label").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_track_sort").performClick()
        FavoriteTrackSortOrder.entries.forEach { option ->
            val item = composeRule.onNodeWithText(option.label)
            val checkmark = composeRule.onNodeWithTag(
                "favorite_sort_check_${option.name}",
                useUnmergedTree = true,
            )
            if (option.label == label) {
                item.assertIsSelected()
                checkmark.assertIsDisplayed()
            } else {
                item.assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.Selected))
                checkmark.assertDoesNotExist()
            }
        }
        composeRule.onNodeWithText(label).performClick()
    }

    private fun replaceFilter(value: String) {
        composeRule.onNodeWithText("Filter favorites")
            .performScrollTo().performTextReplacement(value)
    }

    private fun assertFilter(value: String) {
        composeRule.onNodeWithText("Filter favorites").performScrollTo().assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.EditableText,
                AnnotatedString(value),
            ),
        )
    }

    private fun assertCount(value: String) {
        composeRule.onNodeWithText(value).performScrollTo().assertIsDisplayed()
    }

    private fun selectView(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
    }

    private fun assertRankingSelected() {
        composeRule.onNodeWithTag("favorites_view_ranking")
            .performScrollTo().assertIsSelected()
    }

    private fun assertResetState() {
        composeRule.onNodeWithTag("favorite_tracks_list")
            .performScrollToNode(hasTestTag("favorites_view_all"))
        composeRule.onNodeWithTag("favorites_view_all")
            .performScrollTo().assertIsSelected()
        assertSort("Favorites order")
        assertFilter("")
        assertCount("3 tracks")
        assertRowOrder(1, 2, 3)
    }

    private fun assertRowOrder(vararg positions: Int) {
        // Check rendered row geometry, not the sorting helper or label alone.
        // Scroll adjacent pairs into view so lazy composition and viewport size
        // do not require the entire fixture to fit at once.
        positions.toList().zipWithNext().forEach { (first, second) ->
            val list = composeRule.onNodeWithTag("favorite_tracks_list")
            list.performScrollToNode(hasTestTag("favorite_track_$first"))
            list.performScrollToNode(hasTestTag("favorite_track_$second"))
            val firstRow = composeRule.onNodeWithTag("favorite_track_$first")
            val secondRow = composeRule.onNodeWithTag("favorite_track_$second")
            firstRow.assertIsDisplayed()
            secondRow.assertIsDisplayed()
            assertTrue(
                "Expected favorite $first above favorite $second",
                firstRow.fetchSemanticsNode().boundsInRoot.top <
                    secondRow.fetchSemanticsNode().boundsInRoot.top,
            )
        }
    }
}
