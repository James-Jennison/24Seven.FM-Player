package com.codeframe78.twentyfourseven.player.ui

import androidx.test.filters.SdkSuppress
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.ui.theme.TwentyFourSevenTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AppGuideTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val guideStations = listOf(
        Station(StationId("one"), "Station One", "One", "First test station", websiteUrl = "https://one.example"),
        Station(StationId("two"), "Station Two", "Two", "Second test station", websiteUrl = "https://two.example"),
    )

    @Test
    fun guideCanBeSkippedFromFirstStep() {
        var dismissed = false
        composeRule.setContent {
            TwentyFourSevenTheme {
                AppGuideDialog(
                    stations = guideStations,
                    selectedStationId = null,
                    onSelectStation = {},
                    onDismiss = { dismissed = true },
                    onComplete = {},
                )
            }
        }

        composeRule.onNodeWithTag("app_guide_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("app_guide_title").assertIsDisplayed()
        composeRule.onNodeWithTag("app_guide_skip").performClick()
        assertTrue(dismissed)
    }

    @Test
    fun guideButtonsStayInViewWhenTheStationsDoNotFit() {
        composeRule.setContent {
            TwentyFourSevenTheme {
                AppGuideDialog(
                    stations = List(20) { guideStations[0].copy(id = StationId("many$it"), name = "Station $it") },
                    selectedStationId = null,
                    onSelectStation = {},
                    onDismiss = {},
                    onComplete = {},
                )
            }
        }

        composeRule.onNodeWithTag("app_guide_skip").assertIsDisplayed()
        composeRule.onNodeWithTag("app_guide_complete").assertIsDisplayed()
    }

    @Test
    fun guideListsStationsAndCompletesWithTheChosenOne() {
        var completed = false
        var chosen: StationId? = null
        composeRule.setContent {
            TwentyFourSevenTheme {
                AppGuideDialog(
                    stations = guideStations,
                    selectedStationId = guideStations.first().id,
                    onSelectStation = { chosen = it },
                    onDismiss = {},
                    onComplete = { completed = true },
                )
            }
        }

        composeRule.onNodeWithTag("app_guide_station_one").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("app_guide_station_two").assertIsDisplayed().performClick()
        assertEquals(guideStations[1].id, chosen)
        assertFalse(completed)

        composeRule.onNodeWithTag("app_guide_complete").assertIsDisplayed().performClick()
        assertTrue(completed)
    }

    // The test library can read a dialog's pixels only from Android 9.
    @SdkSuppress(minSdkVersion = 28)
    @Test
    fun guideTitleAndBodyUseReadableContentColorInDarkTheme() {
        assertTextUsesReadableContentColor(darkTheme = true)
    }

    @SdkSuppress(minSdkVersion = 28)
    @Test
    fun guideTitleAndBodyUseReadableContentColorInLightTheme() {
        assertTextUsesReadableContentColor(darkTheme = false)
    }

    private fun assertTextUsesReadableContentColor(darkTheme: Boolean) {
        var expectedTextColor = Color.Unspecified
        var expectedSurfaceColor = Color.Unspecified
        composeRule.setContent {
            TwentyFourSevenTheme(darkTheme = darkTheme) {
                expectedTextColor = MaterialTheme.colorScheme.onSurface
                expectedSurfaceColor = MaterialTheme.colorScheme.surfaceContainerHigh
                AppGuideDialog(
                    stations = guideStations,
                    selectedStationId = null,
                    onSelectStation = {},
                    onDismiss = {},
                    onComplete = {},
                )
            }
        }

        composeRule.waitForIdle()
        assertUsesExpectedTextColor("app_guide_title", expectedTextColor)
        assertUsesExpectedTextColor("app_guide_body", expectedTextColor)
        assertMinimumContrast(expectedTextColor, expectedSurfaceColor)
    }

    private fun assertUsesExpectedTextColor(tag: String, expected: Color) {
        val pixels = composeRule.onNodeWithTag(tag).captureToImage().toPixelMap()
        val pixelCount = pixels.width * pixels.height
        val expectedPixelCount = (pixelCount * 0.01f).toInt().coerceAtLeast(12)
        var matchingPixelCount = 0
        for (y in 0 until pixels.height) {
            for (x in 0 until pixels.width) {
                val pixel = pixels[x, y]
                if (
                    kotlin.math.abs(pixel.red - expected.red) <= 0.08f &&
                    kotlin.math.abs(pixel.green - expected.green) <= 0.08f &&
                    kotlin.math.abs(pixel.blue - expected.blue) <= 0.08f
                ) {
                    matchingPixelCount += 1
                }
            }
        }
        assertTrue(
            "Expected $tag to render $expected; matched $matchingPixelCount of $pixelCount pixels",
            matchingPixelCount >= expectedPixelCount,
        )
    }

    private fun assertMinimumContrast(foreground: Color, surface: Color) {
        val worstCaseBackdrop = if (foreground.luminance() > 0.5f) Color.White else Color.Black
        val compositedSurface = surface.copy(alpha = 0.94f).compositeOver(worstCaseBackdrop)
        val lighter = maxOf(foreground.luminance(), compositedSurface.luminance())
        val darker = minOf(foreground.luminance(), compositedSurface.luminance())
        val contrastRatio = (lighter + 0.05f) / (darker + 0.05f)
        assertTrue(
            "Expected text-to-surface contrast >= 4.5:1, was $contrastRatio:1",
            contrastRatio >= 4.5f,
        )
    }
}
