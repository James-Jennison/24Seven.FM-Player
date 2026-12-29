package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.codeframe78.twentyfourseven.player.domain.AlbumRatingOption
import com.codeframe78.twentyfourseven.player.domain.AlbumRatingState
import com.codeframe78.twentyfourseven.player.domain.AlbumRatingStatus
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.TrackActionsState
import org.junit.Rule
import org.junit.Test

/** Dialogs whose content can outgrow a short window or large text must scroll to their last control. */
class DialogScrollTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun setLargeTextContent(content: @Composable () -> Unit) {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale = 2f)) {
                MaterialTheme { content() }
            }
        }
    }

    @Test
    fun theLastAlbumRatingCanBeScrolledTo() {
        val stationId = StationId("sst")
        val rating = AlbumRatingState(
            status = AlbumRatingStatus.Ready,
            albumId = "ALBUM_1",
            albumTitle = "Album",
            options = (1..20).map { AlbumRatingOption("$it", "Rating $it") },
        )
        setLargeTextContent {
            AlbumRatingDialog(
                MainUiState(trackActions = TrackActionsState(stationId, rating = rating)),
                TrackActions(),
            )
        }

        composeRule.onNodeWithTag("album_rating_option_20").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun theCustomSleepTimerFieldCanBeScrolledTo() {
        setLargeTextContent { SleepTimerDialog(isAdjusting = false, onSet = {}, onDismiss = {}) }

        composeRule.onNodeWithTag("sleep_timer_custom_minutes").performScrollTo().assertIsDisplayed()
    }
}
