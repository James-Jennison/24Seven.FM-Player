package com.codeframe78.twentyfourseven.player.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assert
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.HistoryTrack
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.domain.PlaybackRoute
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import com.codeframe78.twentyfourseven.player.domain.SleepTimerState
import com.codeframe78.twentyfourseven.player.domain.QueueLoadStatus
import com.codeframe78.twentyfourseven.player.domain.QueueState
import com.codeframe78.twentyfourseven.player.domain.QueueTrack
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationPage
import com.codeframe78.twentyfourseven.player.domain.StationPageKind
import com.codeframe78.twentyfourseven.player.domain.StreamVariant
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AudioOutputKind
import com.codeframe78.twentyfourseven.player.domain.AudioOutputState
import com.codeframe78.twentyfourseven.player.domain.AbuseReportKind
import com.codeframe78.twentyfourseven.player.domain.AbuseReportSource
import com.codeframe78.twentyfourseven.player.domain.AbuseReportState
import com.codeframe78.twentyfourseven.player.domain.AbuseReportStatus
import com.codeframe78.twentyfourseven.player.domain.AbuseReportSubmission
import com.codeframe78.twentyfourseven.player.domain.AbuseReportTarget
import com.codeframe78.twentyfourseven.player.domain.BlockedCommunityUser
import com.codeframe78.twentyfourseven.player.domain.AgeGateStatus
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationState
import com.codeframe78.twentyfourseven.player.domain.CURRENT_COMMUNITY_TERMS_VERSION
import com.codeframe78.twentyfourseven.player.domain.PLAYER_CONTACT_EMAIL
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatMessagePart
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.RequestableTrack
import com.codeframe78.twentyfourseven.player.domain.PreparedSongRequest
import com.codeframe78.twentyfourseven.player.domain.SongRequestLoadStatus
import com.codeframe78.twentyfourseven.player.domain.SongRequestState
import com.codeframe78.twentyfourseven.player.domain.FavoriteTrack
import com.codeframe78.twentyfourseven.player.domain.FeedbackCategory
import com.codeframe78.twentyfourseven.player.domain.FeedbackSubmission
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksLoadStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksState
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailability
import com.codeframe78.twentyfourseven.player.domain.TrackRequestStatus
import com.codeframe78.twentyfourseven.player.domain.LocalStationPreferences
import com.codeframe78.twentyfourseven.player.domain.StartupStationMode
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityState
import com.codeframe78.twentyfourseven.player.domain.MembershipTier
import com.codeframe78.twentyfourseven.player.domain.RequestHistoryEntry
import com.codeframe78.twentyfourseven.player.domain.RequestReadiness
import androidx.compose.ui.test.hasSetTextAction
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import com.codeframe78.twentyfourseven.player.domain.RequestSearchResult
import com.codeframe78.twentyfourseven.player.domain.RequestSearchTarget
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

class RadioAppTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun destinationsRenderNativeContentAndPersistentMiniPlayer() {
        composeRule.setContent {
            var state by remember { mutableStateOf(sampleState()) }
            MaterialTheme {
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

        composeRule.onNodeWithContentDescription("Chat").performClick()
        composeRule.onNodeWithText("No supported chat connection has been verified for this station yet.")
            .assertIsDisplayed()
        composeRule.onNodeWithText("SST").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Queue").performClick()
        composeRule.onNodeWithText("No supported queue or history source has been verified for this station yet.")
            .assertIsDisplayed()

        composeRule.onNodeWithContentDescription("More").performClick()
        composeRule.onNodeWithText("Account").assertIsDisplayed()

        composeRule.onNodeWithContentDescription("Player").performClick()
        composeRule.onNodeWithText("Tap Play to listen").assertIsDisplayed()
    }

    @Test
    fun tabletWidthUsesNavigationRail() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(800.dp, 1000.dp)) {
                    RadioApp(
                        state = sampleState(),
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

        composeRule.onNodeWithTag("tablet_navigation_rail").assertExists()
    }

    @Test
    fun compactWidthUsesBottomNavigation() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(430.dp, 900.dp)) {
                    RadioApp(
                        state = sampleState(),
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

        composeRule.onNodeWithTag("phone_navigation_bar").assertExists()
        composeRule.onNodeWithTag("tablet_navigation_rail").assertDoesNotExist()
    }

    @Test
    fun cutoutConstrainedCoverWindowHidesAppNavigationAndKeepsPlaybackControlsVisible() {
        val coverStations = listOf(
            station,
            accountStation("1980s", "1980s.FM", "80s"),
            accountStation("afm", "Adagio.FM", "Adagio"),
            accountStation("dfm", "Death.FM", "Death"),
            accountStation("efm", "Entranced.FM", "Entranced"),
        )
        composeRule.setContent {
            MaterialTheme {
                // Keep the synthetic cover window within the Razr's available test host
                // width so the parent constraints reach RadioApp unchanged.
                Box(Modifier.requiredSize(430.dp, 342.dp)) {
                    RadioApp(
                        state = sampleState().copy(stations = coverStations),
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

        composeRule.onNodeWithTag("phone_navigation_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("cover_player_scroll").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("Open navigation").assertDoesNotExist()
        composeRule.onNodeWithTag("primary_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("sleep_timer_open").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_output_open").assertIsDisplayed()
        composeRule.onNodeWithTag("cover_station_selector").assertIsDisplayed()
        // The test host is narrower than this synthetic cover window. Verify that all five
        // selectable stations are composed; physical-cover visibility is covered on-device.
        composeRule.onNodeWithTag("cover_station_sst").assertExists()
        composeRule.onNodeWithTag("cover_station_1980s").assertExists()
        composeRule.onNodeWithTag("cover_station_afm").assertExists()
        composeRule.onNodeWithTag("cover_station_dfm").assertExists()
        composeRule.onNodeWithTag("cover_station_efm").assertExists()
    }

    @Test
    fun navigationAdaptsAcrossWidthChangesWithoutLosingDestination() {
        var containerWidth by mutableStateOf(430.dp)
        val queueState = sampleState().copy(destination = MainDestination.Queue)

        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(containerWidth, 900.dp)) {
                    RadioApp(
                        state = queueState,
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

        composeRule.onNodeWithTag("phone_navigation_bar").assertExists()
        composeRule.onNodeWithText("No supported queue or history source has been verified for this station yet.")
            .assertIsDisplayed()

        composeRule.runOnIdle { containerWidth = 720.dp }

        composeRule.onNodeWithTag("phone_navigation_bar").assertDoesNotExist()
        composeRule.onNodeWithTag("tablet_navigation_rail").assertExists()
        composeRule.onNodeWithText("No supported queue or history source has been verified for this station yet.")
            .assertIsDisplayed()
    }

    @Test
    fun largeFontCompactPlayerKeepsPrimaryControlReachable() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1.5f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(430.dp, 760.dp)) {
                        RadioApp(
                            state = sampleState(),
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
        }

        composeRule.onNodeWithContentDescription("Play live radio").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun normalHeightInnerPlayerKeepsControlsAndStationCarouselVisibleWithoutScrolling() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(411.dp, 1006.dp)) {
                    RadioApp(
                        state = sampleState(),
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

        composeRule.onNodeWithTag("primary_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("station_selector").assertIsDisplayed()
        composeRule.onNodeWithTag("audio_output_open").assertIsDisplayed()
    }

    @Test
    fun maximumFontAndDisplayScaleKeepCompactNavigationAndStationDetailsReachable() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(343.dp, 762.dp)) {
                        RadioApp(
                            state = sampleState(),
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
        }

        listOf("Player", "Favorites", "Chat", "Queue", "More").forEach { destination ->
            composeRule.onNodeWithContentDescription(destination).assertIsDisplayed().assertHasClickAction()
        }
        composeRule.onNodeWithContentDescription("Play live radio").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("station_card_sst").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun maximumFontAndDisplayScaleStackAccountIdentityAboveStatus() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(343.dp, 762.dp)) {
                        RadioApp(
                            state = sampleState().copy(destination = MainDestination.More),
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
        }

        composeRule.onNodeWithTag("account_station_name_sst", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("account_status_sst", useUnmergedTree = true).assertIsDisplayed()
        val nameBounds = composeRule
            .onNodeWithTag("account_station_name_sst", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        val statusBounds = composeRule
            .onNodeWithTag("account_status_sst", useUnmergedTree = true)
            .fetchSemanticsNode()
            .boundsInRoot
        assertTrue(nameBounds.bottom <= statusBounds.top)
    }

    @Test
    fun maximumFontAndDisplayScaleKeepMediumNavigationAndPlayerReachable() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(701.dp, 584.dp)) {
                        RadioApp(
                            state = sampleState(),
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
        }

        // This synthetic 701 dp window exceeds the phone-host viewport at 2x font scale.
        // The navigation rail still must be selected by the window contract and composed.
        composeRule.onNodeWithTag("tablet_navigation_rail").assertExists()
        listOf("Player", "Favorites", "Chat", "Queue", "More").forEach { destination ->
            composeRule.onNodeWithContentDescription(destination).assertExists().assertHasClickAction()
        }
        composeRule.onNodeWithContentDescription("Play live radio").assertExists()
    }

    @Test
    fun foldedPortraitShowsPlayerControlsAndStationCarouselWithoutScrolling() {
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(412.dp, 731.dp)) {
                        RadioApp(
                            state = sampleState().copy(
                                nowPlaying = NowPlayingState(
                                    station.id,
                                    "James Horner - Legends Of The Fall - The Ludlows (5:35)",
                                ),
                            ),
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
        }

        composeRule.onNodeWithTag("primary_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("station_selector").assertIsDisplayed()
    }

    @Test
    fun nowPlayingArtworkRendersOnPlayerAndMiniPlayer() {
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        nowPlaying = NowPlayingState(
                            station.id,
                            "Current track",
                            "https://streamingsoundtracks.com/images/cover/500/B00Q5M2SYS.jpg",
                        ),
                    ),
                )
            }
            MaterialTheme {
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

        composeRule.onNodeWithContentDescription("Album artwork").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Chat").performClick()
        composeRule.onNodeWithContentDescription("Now playing album artwork").assertIsDisplayed()
    }

    @Test
    fun artworkPlayerControlsRemainReachableInShortWideLayout() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(1000.dp, 400.dp)) {
                    RadioApp(
                        state = sampleState().copy(
                            nowPlaying = NowPlayingState(
                                station.id,
                                "Current track",
                                "https://streamingsoundtracks.com/images/cover/500/B00Q5M2SYS.jpg",
                            ),
                        ),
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

        // The synthetic 1000 dp wide layout is wider than the phone-host viewport; confirm
        // that the primary control remains in the short-wide composition.
        composeRule.onNodeWithContentDescription("Play live radio").assertExists()
    }

    @Test
    fun roomyTabletLandscapeUsesImmersivePlayerAndStationDeck() {
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(1200.dp, 800.dp)) {
                    RadioApp(
                        state = sampleState(),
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

        composeRule.onNodeWithTag("expanded_landscape_player").assertExists()
        composeRule.onNodeWithTag("tablet_player_hero").assertExists()
        composeRule.onNodeWithTag("tablet_station_selector").assertExists()
        composeRule.onNodeWithTag("tablet_station_sst").assertExists().assertHasClickAction()
        composeRule.onNodeWithTag("landscape_player").assertDoesNotExist()
    }

    @Test
    fun minimumExpandedTabletViewportKeepsPlayerAndEveryStationVisible() {
        assumeDisplayHolds(1000.dp, 640.dp)
        val stations = tabletStations()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 1.15f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(1000.dp, 640.dp)) {
                        AdaptivePlayerScreen(
                            state = sampleState().copy(
                                stations = stations,
                                selectedStation = stations.first(),
                            ),
                            padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                            onSelectStation = {},
                            onPlay = {},
                            onStop = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("expanded_landscape_player").assertIsDisplayed()
        composeRule.onNodeWithTag("tablet_player_hero").assertIsDisplayed()
        composeRule.onNodeWithTag("primary_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("tablet_station_selector").assertIsDisplayed()
        stations.forEach { station ->
            composeRule.onNodeWithTag("tablet_station_${station.id.value}").assertIsDisplayed()
        }
    }

    @Test
    fun formerExpandedMinimumKeepsEssentialControlsVisibleInCompactFallback() {
        assertCompactLandscapeFallbackVisible(width = 840.dp, height = 600.dp, fontScale = 1.3f)
    }

    @Test
    fun narrowExpandedBoundaryKeepsEssentialControlsVisibleInCompactFallback() {
        assertCompactLandscapeFallbackVisible(width = 999.dp, height = 639.dp, fontScale = 1f)
    }

    @Test
    fun expandedTabletStationAndPlaybackActionsRemainIndependentAndSemantic() {
        val stations = tabletStations()
        val selectedStations = mutableListOf<StationId>()
        var playCount = 0
        var timerDuration = 0L
        var audioOutputCount = 0
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(1200.dp, 800.dp)) {
                    AdaptivePlayerScreen(
                        state = sampleState().copy(
                            stations = stations,
                            selectedStation = stations.first(),
                        ),
                        padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                        onSelectStation = { selectedStations += it },
                        onPlay = { playCount++ },
                        onStop = {},
                        sleepTimerActions = SleepTimerActions(onSet = { timerDuration = it }),
                        audioOutputActions = AudioOutputActions(onOpenChooser = { audioOutputCount++ }),
                    )
                }
            }
        }

        val radioButtonRole = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
        stations.forEachIndexed { index, station ->
            composeRule.onNodeWithTag("tablet_station_${station.id.value}")
                .assertHasClickAction()
                .assert(radioButtonRole)
                .run { if (index == 0) assertIsSelected() else assertIsNotSelected() }
                .performClick()
        }
        composeRule.onNodeWithTag("primary_play_pause").performClick()
        composeRule.onNodeWithTag("audio_output_open").performClick()
        composeRule.onNodeWithTag("sleep_timer_open").performClick()
        composeRule.onNodeWithTag("sleep_timer_preset_15").performClick()

        composeRule.runOnIdle {
            assertEquals(stations.map(Station::id), selectedStations)
            assertEquals(1, playCount)
            assertEquals(15L * 60L * 1_000L, timerDuration)
            assertEquals(1, audioOutputCount)
        }
    }

    @Test
    fun playerControlsDispatchPlaybackAndWrappedStationActions() {
        val selectedStations = mutableListOf<StationId>()
        var playCount = 0
        var stopCount = 0
        val adagio = station.copy(id = StationId("afm"), name = "Adagio.FM", shortName = "Adagio")
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        stations = listOf(station, adagio),
                        selectedStation = station.copy(
                            streams = listOf(StreamVariant("https://example.invalid/live", "Test", 0)),
                        ),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = { id ->
                        selectedStations += id
                        val selected = state.stations.first { it.id == id }
                        state = state.copy(selectedStation = selected.copy(streams = state.selectedStation?.streams.orEmpty()))
                    },
                    onSelectDestination = {},
                    onPlay = {
                        playCount += 1
                        state = state.copy(playback = PlaybackState(state.selectedStation?.id, PlaybackStatus.Playing))
                    },
                    onPause = {},
                    onStop = {
                        stopCount += 1
                        state = state.copy(playback = PlaybackState(state.selectedStation?.id, PlaybackStatus.Idle))
                    },
                    onRefreshQueue = {},
                )
            }
        }

        performStationDialAction("Next station")
        performStationDialAction("Previous station")
        composeRule.onNodeWithContentDescription("Play live radio").performClick()
        composeRule.onNodeWithContentDescription("Stop radio").performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(StationId("afm"), StationId("sst")), selectedStations)
            assertEquals(1, playCount)
            assertEquals(1, stopCount)
        }
    }

    @Test
    fun sleepTimerPresetDisplaysRemainingTimeAndCanBeCancelled() {
        var selectedDuration = 0L
        var cancelCount = 0
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        selectedStation = station.copy(
                            streams = listOf(StreamVariant("https://example.invalid/live", "Test", 0)),
                        ),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    sleepTimerActions = SleepTimerActions(
                        onSet = { duration ->
                            selectedDuration = duration
                            state = state.copy(
                                playback = state.playback.copy(
                                    sleepTimer = SleepTimerState(100_000L, duration),
                                ),
                            )
                        },
                        onCancel = { cancelCount += 1 },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("sleep_timer_open").performClick()
        composeRule.onNodeWithTag("sleep_timer_preset_30").performClick()
        composeRule.onNodeWithTag("sleep_timer_open").performClick()
        composeRule.onNodeWithTag("sleep_timer_cancel").performClick()

        composeRule.runOnIdle {
            assertEquals(30L * 60L * 1_000L, selectedDuration)
            assertEquals(1, cancelCount)
        }
    }

    @Test
    fun audioOutputEmitsChooserAction() {
        var chooserOpenCount = 0
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        playback = PlaybackState(
                            audioOutput = AudioOutputState(
                                displayName = "Razr Buds",
                                kind = AudioOutputKind.Bluetooth,
                            ),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    audioOutputActions = AudioOutputActions(
                        onOpenChooser = { chooserOpenCount += 1 },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("audio_output_open").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Using Razr Buds").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(1, chooserOpenCount) }
    }

    @Test
    fun castEntryPointAndActiveRouteAreVisibleInTheNativePlayer() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        playback = PlaybackState(
                            stationId = station.id,
                            status = PlaybackStatus.Playing,
                            route = PlaybackRoute.Casting,
                            castDeviceName = "Living room",
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithTag("cast_route_button").assertIsDisplayed()
        composeRule.onNodeWithTag("cast_route_status").assertIsDisplayed()
        composeRule.onNodeWithText("Casting to Living room").assertIsDisplayed()
    }

    @Test
    fun networkLossExplainsAutomaticRecoveryAndKeepsStopAvailable() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        selectedStation = station.copy(
                            streams = listOf(StreamVariant("https://example.invalid/live", "Test", 0)),
                        ),
                        playback = PlaybackState(station.id, PlaybackStatus.WaitingForNetwork),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("Waiting for network · resumes by itself").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Stop radio").assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun readyQueueRendersUpcomingAndHistoryNatively() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.Queue,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(supportsQueue = true, supportsHistory = true),
                        ),
                        queue = QueueState(
                            stationId = station.id,
                            status = QueueLoadStatus.Ready,
                            upcoming = listOf(
                                QueueTrack(
                                    position = 1,
                                    displayTitle = "Upcoming track",
                                    artistName = "Upcoming artist",
                                    requesterName = "Listener",
                                    requestMessage = "Enjoy this one",
                                ),
                            ),
                            recentlyPlayed = listOf(
                                HistoryTrack(displayTitle = "Played track", artistName = "Played artist"),
                            ),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("Up next").assertIsDisplayed()
        composeRule.onNodeWithText("Upcoming track").assertIsDisplayed()
        composeRule.onNodeWithText("Requested by Listener").assertIsDisplayed()
        composeRule.onNodeWithText("“Enjoy this one”").assertIsDisplayed()
        composeRule.onNodeWithText("Recently played").assertIsDisplayed()
        composeRule.onNodeWithText("Played track").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun signedOutAccountRendersNativeCredentialFields() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(supportsAuthentication = true),
                        ),
                        auth = AuthState(
                            station.id,
                            AuthStatus.SignedOut,
                            challengeImageUrl = "https://streamingsoundtracks.com/security-code.png",
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("Username").assertExists()
        composeRule.onNodeWithText("Password").assertExists()
        composeRule.onNodeWithText("Security code").assertExists()
        composeRule.onNodeWithText("Sign in to SST").assertExists()
        composeRule.onNodeWithContentDescription("Show password for SST").performClick()
        composeRule.onNodeWithContentDescription("Hide password for SST").assertExists()
    }

    @Test
    fun signedOutAccountRendersTextAntiSpamCheckWithoutWebContent() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(supportsAuthentication = true),
                        ),
                        auth = AuthState(
                            station.id,
                            AuthStatus.SignedOut,
                            antiSpamPrompt = "Anti-spam check: Type the word “sound” below.",
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("Anti-spam check: Type the word “sound” below.").assertExists()
        composeRule.onNodeWithText("Anti-spam answer").assertExists()
        composeRule.onNodeWithText("Security code").assertDoesNotExist()
    }

    @Test
    fun stationAccountsExposeFiveIndependentStatusesAndTargetActions() {
        val refreshed = mutableListOf<StationId>()
        val signedOut = mutableListOf<StationId>()
        val signedIn = mutableListOf<StationId>()
        val stations = listOf(
            accountStation("sst", "StreamingSoundtracks.com", "SST"),
            accountStation("1980s", "1980s.FM", "80s"),
            accountStation("afm", "Adagio.FM", "Adagio"),
            accountStation("dfm", "Death.FM", "Death"),
            accountStation("efm", "Entranced.FM", "Entranced"),
        )
        val accounts = stations.map { accountStation ->
            val auth = when (accountStation.id.value) {
                "sst" -> AuthState(accountStation.id, AuthStatus.SignedIn, displayName = "Listener")
                "afm" -> AuthState(accountStation.id, AuthStatus.Expired, errorMessage = "Session expired")
                "efm" -> AuthState(
                    accountStation.id,
                    AuthStatus.SignedOut,
                    challengeImageUrl = "https://entranced.fm/security-code.png",
                )
                else -> AuthState(accountStation.id)
            }
            StationAccountUiState(accountStation, auth)
        }

        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        stations = stations,
                        selectedStation = stations.first(),
                        auth = accounts.first().auth,
                        accounts = accounts,
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onRefreshAuth = { refreshed += it },
                    onSignIn = { stationId, _, _, _ -> signedIn += stationId },
                    onSignOut = { signedOut += it },
                )
            }
        }

        composeRule.onAllNodesWithTag("account_card_sst").assertCountEquals(1)
        composeRule.onAllNodesWithTag("account_card_1980s").assertCountEquals(0)
        composeRule.onNodeWithTag("toggle_other_station_accounts").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("account_card_1980s").assertCountEquals(1)
        composeRule.onAllNodesWithTag("account_card_afm").assertCountEquals(1)
        composeRule.onAllNodesWithTag("account_card_dfm").assertCountEquals(1)
        composeRule.onAllNodesWithTag("account_card_efm").assertCountEquals(1)
        composeRule.onNodeWithContentDescription("StreamingSoundtracks.com account status: Signed in").assertExists()
        composeRule.onNodeWithContentDescription("Adagio.FM account status: Expired").assertExists()

        composeRule.onNodeWithTag("account_sign_out_sst").performScrollTo().performClick()
        composeRule.onNodeWithTag("account_sign_in_again_afm").performScrollTo().performClick()
        composeRule.onNodeWithTag("account_sign_in_efm").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(listOf(StationId("sst")), signedOut)
            assertEquals(listOf(StationId("afm")), refreshed)
            assertEquals(listOf(StationId("efm")), signedIn)
        }
    }

    @Test
    fun compactMorePrioritizesSelectedAccountAndTogglesDisclosures() {
        val sst = accountStation("sst", "StreamingSoundtracks.com", "SST")
        val adagio = accountStation("afm", "Adagio.FM", "Adagio")
        val accounts = listOf(
            StationAccountUiState(sst, AuthState(sst.id)),
            StationAccountUiState(adagio, AuthState(adagio.id)),
        )

        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        stations = listOf(sst, adagio),
                        selectedStation = adagio,
                        auth = accounts.last().auth,
                        accounts = accounts,
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onAllNodesWithTag("account_card_afm").assertCountEquals(1)
        composeRule.onAllNodesWithTag("account_card_sst").assertCountEquals(0)

        composeRule.onNodeWithContentDescription("Song requests, collapsed").assertExists()
        composeRule.onNodeWithText("Song requests have not been verified for this station.")
            .assertDoesNotExist()
        composeRule.onNodeWithTag("more_song_requests").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Song requests, expanded").assertExists()
        composeRule.onNodeWithText("Song requests have not been verified for this station.")
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("more_song_requests").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Song requests, collapsed").assertExists()
        composeRule.onNodeWithText("Song requests have not been verified for this station.")
            .assertDoesNotExist()

        composeRule.onNodeWithTag("toggle_other_station_accounts").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("account_card_sst").assertCountEquals(1)
        composeRule.onNodeWithTag("toggle_other_station_accounts").performScrollTo().performClick()
        composeRule.onAllNodesWithTag("account_card_sst").assertCountEquals(0)
    }

    @Test
    fun deviceStartupPreferenceIsDistinctAndEmitsExplicitActions() {
        val useLastCalls = mutableListOf<Unit>()
        val fixedStations = mutableListOf<StationId>()
        val adagio = accountStation("afm", "Adagio.FM", "Adagio")
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        stations = listOf(station, adagio),
                        selectedStation = adagio,
                        stationPreferences = LocalStationPreferences(
                            startupMode = StartupStationMode.Fixed,
                            defaultStationId = adagio.id,
                            lastStationId = station.id,
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onUseLastStationAtStartup = { useLastCalls += Unit },
                    onSetStartupStation = { fixedStations += it },
                )
            }
        }

        composeRule.onNodeWithTag("more_device_preferences").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Always start with Adagio.FM").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("startup_use_last_station").performScrollTo().performClick()
        composeRule.onNodeWithTag("startup_use_current_station").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(1, useLastCalls.size)
            assertEquals(listOf(StationId("afm")), fixedStations)
        }
    }

    @Test
    fun verifiedListenerActivityShowsMembershipCooldownAndRequestHistory() {
        var refreshCalls = 0
        val activityStation = station.copy(
            capabilities = StationCapabilities(
                supportsAuthentication = true,
                supportsRequests = true,
                supportsListenerActivity = true,
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        stations = listOf(activityStation),
                        selectedStation = activityStation,
                        auth = AuthState(activityStation.id, AuthStatus.SignedIn, displayName = "Listener"),
                        listenerActivity = ListenerActivityState(
                            stationId = activityStation.id,
                            status = ListenerActivityLoadStatus.Ready,
                            membershipTier = MembershipTier.Vip,
                            requestReadiness = RequestReadiness.Waiting,
                            waitMinutes = 37,
                            recentRequests = listOf(
                                RequestHistoryEntry(
                                    position = 1,
                                    trackSummary = "For The Love Of Spock - Clipped Ears - Nicholas Pike",
                                    requestedAtLabel = "14 Jul 26 - 17:38",
                                ),
                            ),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onRefreshListenerActivity = { refreshCalls++ },
                )
            }
        }

        composeRule.onNodeWithTag("more_request_activity").performScrollTo().performClick()
        composeRule.onNodeWithTag("listener_activity_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Membership: VIP member").assertExists()
        composeRule.onNodeWithContentDescription("Request status: Wait 37 minutes").assertExists()
        composeRule.onNodeWithContentDescription(
            "Request 1: For The Love Of Spock - Clipped Ears - Nicholas Pike; 14 Jul 26 - 17:38",
        ).assertExists()
        composeRule.onNodeWithTag("refresh_listener_activity").performClick()
        composeRule.runOnIdle { assertEquals(1, refreshCalls) }
    }

    @Test
    fun privacyNoticeIsReachableNativelyFromMore() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(destination = MainDestination.More),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithTag("more_privacy").performScrollTo().performClick()
        composeRule.onNodeWithText("Read privacy notice").performScrollTo().performClick()
        composeRule.onNodeWithText("Data handled by the Player").assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun appGuideEntryIsReachableFromMoreAndInvokesHandler() {
        var opened = false
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(destination = MainDestination.More),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onOpenAppGuide = { opened = true },
                )
            }
        }

        composeRule.onNodeWithTag("open_app_guide").performScrollTo().assertIsDisplayed().assertHasClickAction().performClick()
        composeRule.runOnIdle { assertTrue(opened) }
    }

    @Test
    fun diagnosticsPreviewUsesRedactedStateAndEmitsExplicitCopyAndShareActions() {
        var copied: String? = null
        var shared: String? = null
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        playback = PlaybackState(
                            status = PlaybackStatus.Error,
                            errorMessage = "https://private.example/?token=do-not-share",
                            networkAvailable = true,
                            audioOutput = AudioOutputState("James's private JBL", AudioOutputKind.Bluetooth),
                        ),
                        diagnosticTransitions = listOf(
                            DiagnosticTransition(PlaybackStatus.Buffering, true, AudioOutputKind.Device),
                            DiagnosticTransition(PlaybackStatus.Error, true, AudioOutputKind.Bluetooth),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    diagnosticUi = DiagnosticUi(
                        environment = DiagnosticEnvironment(
                            appVersion = "0.1.0-alpha01-debug",
                            versionCode = 2,
                            buildType = "debug",
                            androidRelease = "16",
                            apiLevel = 36,
                            deviceManufacturer = "motorola",
                            deviceModel = "razr plus 2024",
                        ),
                        actions = DiagnosticActions(
                            onCopy = { copied = it },
                            onShare = { shared = it },
                        ),
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("more_diagnostics").performScrollTo().performClick()
        composeRule.onNodeWithText("App version: 0.1.0-alpha01-debug (2)", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Error category: Playback failure", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Audio output: Bluetooth", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithTag("diagnostics_copy").performScrollTo().performClick()
        composeRule.onNodeWithTag("diagnostics_share").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(copied, shared)
            assertTrue(copied?.contains("StreamingSoundtracks.com") == true)
            assertTrue(copied?.contains("private.example") == false)
            assertTrue(copied?.contains("do-not-share") == false)
            assertTrue(copied?.contains("James") == false)
        }
    }

    @Test
    fun feedbackDraftUsesSelectedCategoryAndOnlyIncludesDiagnosticsAfterConsent() {
        val reviewedDrafts = mutableListOf<Pair<FeedbackSubmission, String?>>()
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        playback = PlaybackState(
                            status = PlaybackStatus.Error,
                            errorMessage = "https://private.example/?token=do-not-share",
                            networkAvailable = true,
                            audioOutput = AudioOutputState("James's private JBL", AudioOutputKind.Bluetooth),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    diagnosticUi = DiagnosticUi(
                        environment = DiagnosticEnvironment(
                            appVersion = "0.1.0-alpha08-debug",
                            versionCode = 17,
                            androidRelease = "16",
                            apiLevel = 36,
                            deviceManufacturer = "motorola",
                            deviceModel = "razr plus 2024",
                        ),
                    ),
                    feedbackUi = FeedbackUi(
                        actions = FeedbackActions { submission, diagnostics ->
                            reviewedDrafts += submission to diagnostics
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("more_feedback").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_category").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_category_StationSwitching").performClick()
        composeRule.onNodeWithTag("feedback_description")
            .performScrollTo()
            .performTextInput("Station picker did not return after rotation")
        composeRule.onNodeWithTag("feedback_review_email").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_include_diagnostics").performScrollTo().performClick()
        composeRule.onNodeWithTag("feedback_review_email").performScrollTo().performClick()

        composeRule.runOnIdle {
            assertEquals(2, reviewedDrafts.size)
            assertEquals(FeedbackCategory.StationSwitching, reviewedDrafts[0].first.category)
            assertEquals("Station picker did not return after rotation", reviewedDrafts[0].first.optionalDescription)
            assertEquals(null, reviewedDrafts[0].second)
            assertTrue(reviewedDrafts[1].second?.contains("App version: 0.1.0-alpha08-debug (17)") == true)
            assertTrue(reviewedDrafts[1].second?.contains("StreamingSoundtracks.com") == true)
            assertTrue(reviewedDrafts[1].second?.contains("private.example") == false)
            assertTrue(reviewedDrafts[1].second?.contains("do-not-share") == false)
            assertTrue(reviewedDrafts[1].second?.contains("James") == false)
        }
    }

    @Test
    fun openSourceLicensesArePackagedAndReachableFromMore() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(destination = MainDestination.More),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithTag("more_privacy").performScrollTo().performClick()
        composeRule.onNodeWithText("Open-source licenses").performScrollTo().performClick()
        composeRule.onNodeWithText("third-party software notices", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("jsoup 1.22.2", substring = true, ignoreCase = true).assertIsDisplayed()
        composeRule.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun privacyQuestionsUseTheExistingContactHandoffWithoutABrowserLink() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(destination = MainDestination.More),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithTag("more_privacy").performScrollTo().performClick()
        composeRule.onNodeWithText("Read privacy notice").performScrollTo().performClick()
        composeRule.onNodeWithText(
            "For privacy questions, close this notice and use Contact Us in More.",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(
            "The current Player does not link to VIP/RIP purchase or activation",
            substring = true,
        ).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Open project privacy questions").assertDoesNotExist()
    }

    @Test
    fun verifiedSecondaryContentIsReachableAndEmitsTheSelectedPage() {
        val opened = mutableListOf<StationPage>()
        val contact = StationPage(
            StationPageKind.Contact,
            "Contact Us",
            "Email the monitored 24Seven.FM Player contact",
            "mailto:$PLAYER_CONTACT_EMAIL",
        )
        val contentStation = station.copy(
            capabilities = StationCapabilities(supportsSecondaryContent = true),
            secondaryPages = listOf(contact),
        )
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        stations = listOf(contentStation),
                        selectedStation = contentStation,
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onOpenStationPage = { opened += it },
                )
            }
        }

        composeRule.onNodeWithTag("secondary_content_directory").assertExists()
        composeRule.onNodeWithContentDescription(
            "Email Contact Us for StreamingSoundtracks.com",
        ).performScrollTo().assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertEquals(listOf(contact), opened) }
    }

    @Test
    fun unverifiedSecondaryContentIsOmittedFromCompactMore() {
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(destination = MainDestination.More),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithTag("secondary_content_directory").assertDoesNotExist()
        composeRule.onNodeWithText("Station links").assertDoesNotExist()
    }

    @Test
    fun readyChatRendersMessagesAndEmitsNativeSendAction() {
        val sentMessages = mutableListOf<String>()
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.Chat,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(
                                supportsAuthentication = true,
                                supportsChat = true,
                            ),
                        ),
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
                        chat = ChatState(
                            station.id,
                            ChatLoadStatus.Ready,
                            messages = listOf(
                                ChatMessage("Other listener", "Existing message", "13 Jul 26 - 19:04:56"),
                                ChatMessage(
                                    "MorG",
                                    "heart",
                                    "15 Jul 26 - 17:13:13",
                                    parts = listOf(
                                        ChatMessagePart.Emoticon(
                                            "heart",
                                            "https://streamingsoundtracks.com/modules/ClearChat/common/smilies/default/heart.gif",
                                        ),
                                    ),
                                ),
                            ),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onSendChatMessage = { sentMessages += it },
                )
            }
        }

        composeRule.onNodeWithText("Existing message", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("chat_actions_hint").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("heart emoticon").assertIsDisplayed()
        composeRule.onNodeWithText("Message").performTextInput("Hello chat")
        composeRule.onNodeWithContentDescription("Send").performClick()
        composeRule.runOnIdle { assertEquals(listOf("Hello chat"), sentMessages) }
    }

    @Test
    fun chatOffersAnOnlineNowShortcutOnlyWhereTheStationListsMembers() {
        var opened = 0
        var withMembers by mutableStateOf(true)
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.Chat,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(
                                supportsAuthentication = true,
                                supportsChat = true,
                                supportsMembersList = withMembers,
                            ),
                        ),
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
                        chat = ChatState(
                            station.id,
                            ChatLoadStatus.Ready,
                            messages = listOf(ChatMessage("Other listener", "Existing message", "13 Jul 26 - 19:04:56")),
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    stationExtrasActions = StationExtrasActions(onOpenMembers = { opened++ }),
                )
            }
        }

        composeRule.onNodeWithTag("chat_online_now").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithContentDescription("Who is online now").performClick()
        composeRule.runOnIdle { assertEquals(1, opened) }

        composeRule.runOnUiThread { withMembers = false }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("chat_online_now").assertDoesNotExist()
    }

    @Test
    fun songRequestRequiresExplicitConfirmation() {
        val prepared = mutableListOf<String>()
        val confirmedMessages = mutableListOf<String>()
        val track = RequestableTrack("ALBUM_1", "12345", "Requestable track", "Composer", "3:21", true)
        composeRule.setContent {
            var pending by remember { mutableStateOf(false) }
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(
                                supportsAuthentication = true,
                                supportsRequests = true,
                                supportsRequestMessages = true,
                            ),
                        ),
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
                        requests = SongRequestState(
                            station.id,
                            SongRequestLoadStatus.Ready,
                            albumTitle = "Example album",
                            tracks = listOf(track),
                            pendingRequest = track.takeIf { pending }?.let {
                                PreparedSongRequest(station.id, "Listener", it)
                            },
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onPrepareRequest = {
                        prepared += it
                        pending = true
                    },
                    onConfirmRequest = { confirmedMessages += it },
                )
            }
        }

        composeRule.onNodeWithTag("more_song_requests").performScrollTo().performClick()
        composeRule.onNodeWithTag("library_track_sort").performScrollTo().performClick()
        composeRule.onNodeWithText("Play state").performClick()
        composeRule.onNodeWithText("Sort: Play state").assertIsDisplayed()
        composeRule.onNodeWithText("Request Now").performScrollTo().performClick()
        composeRule.onNodeWithText("Request this track?").assertIsDisplayed()
        composeRule.onNodeWithText("Station: StreamingSoundtracks.com", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Signed in as: Listener", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Message (optional)").performTextInput("Enjoy this one")
        composeRule.onNodeWithText("14/80").assertIsDisplayed()
        composeRule.onNodeWithText("Send request").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("12345"), prepared)
            assertEquals(listOf("Enjoy this one"), confirmedMessages)
        }
    }

    @Test
    fun requestMessageSurvivesRecreationAndCancelIsDisabledWhileSending() {
        val track = RequestableTrack("ALBUM_1", "12345", "Requestable track", "Composer", "3:21", true)
        val requestStation = station.copy(
            capabilities = StationCapabilities(supportsRequests = true, supportsRequestMessages = true),
        )
        var status by mutableStateOf(SongRequestLoadStatus.Ready)
        val restoration = StateRestorationTester(composeRule)
        restoration.setContent {
            MaterialTheme {
                RequestConfirmationDialog(
                    state = sampleState().copy(
                        selectedStation = requestStation,
                        auth = AuthState(requestStation.id, AuthStatus.SignedIn, "Listener"),
                        requests = SongRequestState(
                            requestStation.id,
                            status,
                            tracks = listOf(track),
                            pendingRequest = PreparedSongRequest(requestStation.id, "Listener", track),
                        ),
                    ),
                    onCancelRequest = {},
                    onConfirmRequest = {},
                    onReviewTerms = {},
                )
            }
        }

        composeRule.onNodeWithText("Message (optional)").performTextInput("Enjoy this one")
        restoration.emulateSavedInstanceStateRestore()
        composeRule.onNodeWithText("14/80").assertExists()
        composeRule.onNodeWithText("Cancel").assertIsEnabled()

        composeRule.runOnUiThread { status = SongRequestLoadStatus.Submitting }
        composeRule.onNodeWithText("Cancel").assertIsNotEnabled()
    }

    @Test
    fun searchMessageStaysInlineAndMoreResultsCanBeLoaded() {
        var loads = 0
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.More,
                        selectedStation = station.copy(capabilities = StationCapabilities(supportsRequests = true)),
                        requests = SongRequestState(
                            station.id,
                            SongRequestLoadStatus.Ready,
                            searchResults = listOf(
                                RequestSearchResult(RequestSearchTarget.Album("ALBUM_1"), "Example album"),
                            ),
                            searchTotal = 248,
                            nextSearchStart = 97,
                            errorMessage = "Could not load more results right now.",
                            browseMessage = true,
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onLoadMoreRequestResults = { loads++ },
                )
            }
        }

        composeRule.onNodeWithText("Request status").assertDoesNotExist()
        composeRule.onNodeWithTag("more_song_requests").performScrollTo().performClick()
        composeRule.onNodeWithTag("library_search_load_more").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(1, loads) }
    }

    @Test
    fun requestConfirmationRemainsReachableAtMaximumTextScale() {
        val track = RequestableTrack(
            albumId = "ALBUM_1",
            songId = "12345",
            title = "A deliberately long requestable soundtrack title",
            artist = "A deliberately long composer name",
            eligible = true,
        )
        val requestStation = station.copy(
            capabilities = StationCapabilities(
                supportsAuthentication = true,
                supportsRequests = true,
                supportsRequestMessages = true,
            ),
        )
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(343.dp, 762.dp)) {
                        RequestConfirmationDialog(
                            state = sampleState().copy(
                                selectedStation = requestStation,
                                stations = listOf(requestStation),
                                auth = AuthState(requestStation.id, AuthStatus.SignedIn, "Test Listener"),
                                requests = SongRequestState(
                                    stationId = requestStation.id,
                                    status = SongRequestLoadStatus.Ready,
                                    tracks = listOf(track),
                                    pendingRequest = PreparedSongRequest(
                                        requestStation.id,
                                        "Test Listener",
                                        track,
                                    ),
                                ),
                            ),
                            onCancelRequest = {},
                            onConfirmRequest = {},
                            onReviewTerms = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("request_confirmation_content").assertIsDisplayed()
        composeRule.onNodeWithText("Station: StreamingSoundtracks.com", substring = true)
            .performScrollTo()
            .assertIsDisplayed()
        composeRule.onNodeWithText("Message (optional)").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("Send request").assertIsDisplayed().assertHasClickAction()
        composeRule.onNodeWithText("Cancel").assertIsDisplayed().assertHasClickAction()
    }

    @Test
    fun favoritesShowAccessibleStoplightsAndReuseRequestConfirmation() {
        val availableDescription = "Request Now — track is currently available to request"
        val unavailableDescription = "Track Recently Played — track is not currently available to request"
        val queuedDescription = "Track Recently Played — track is currently in the station queue and cannot be requested again"
        val prepared = mutableListOf<FavoriteTrack>()
        val availableRequest = RequestableTrack("ALBUM_1", "12345", "Available favorite", "Composer", "3:21", true)
        val available = FavoriteTrack(
            position = 1,
            title = "Available favorite",
            album = "Available album",
            artist = "Composer",
            duration = "3:21",
            requestTrack = availableRequest,
        )
        val unavailable = FavoriteTrack(
            position = 2,
            title = "Unavailable favorite",
            album = "Unavailable album",
            artist = "Other composer",
            availabilityMessage = "Last played today; requestable again tomorrow.",
        )
        val queued = FavoriteTrack(
            position = 3,
            title = "Queued favorite",
            album = "Queued album",
            artist = "Queue composer",
            availability = TrackRequestAvailability(
                TrackRequestStatus.InCurrentQueue,
                "This track is currently in the station queue.",
            ),
        )
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(
                                supportsAuthentication = true,
                                supportsFavorites = true,
                                supportsRequests = true,
                            ),
                        ),
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "Listener"),
                        favorites = FavoriteTracksState(
                            station.id,
                            FavoriteTracksLoadStatus.Ready,
                            tracks = listOf(available, unavailable, queued),
                        ),
                        requests = SongRequestState(station.id, SongRequestLoadStatus.Ready),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = { state = state.copy(destination = it) },
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onPrepareFavoriteRequest = {
                        prepared += it
                        state = state.copy(requests = state.requests?.copy(
                            pendingRequest = it.requestTrack?.let { track ->
                                PreparedSongRequest(station.id, "Listener", track)
                            },
                        ))
                    },
                    onConfirmRequest = {
                        state = state.copy(
                            requests = state.requests?.copy(
                                pendingRequest = null,
                                notice = "Your request has successfully been delivered to the DJ application.",
                            ),
                        )
                    },
                )
            }
        }

        composeRule.onNodeWithContentDescription("Favorites").performClick()
        val favoritesList = composeRule.onNodeWithTag("favorite_tracks_list")
        composeRule.onNodeWithContentDescription(availableDescription).assertIsDisplayed()
        composeRule.onNodeWithTag("request_status_green").assertIsDisplayed()
        favoritesList.performScrollToNode(hasContentDescription(unavailableDescription))
        composeRule.onNodeWithContentDescription(unavailableDescription).assertIsDisplayed()
        composeRule.onNodeWithText("Last played today\nrequestable again tomorrow.")
            .performScrollTo()
            .assertIsDisplayed()
        favoritesList.performScrollToNode(hasContentDescription(queuedDescription))
        composeRule.onNodeWithContentDescription(queuedDescription).assertIsDisplayed()
        favoritesList.performScrollToNode(hasContentDescription(availableDescription))
        composeRule.onNodeWithText("Request Now").performScrollTo().performClick()
        composeRule.onNodeWithText("Request this track?").assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(listOf(available), prepared) }
        composeRule.onNodeWithText("Send request").performClick()
        composeRule.onNodeWithTag("favorite_request_notice").assertIsDisplayed()
        composeRule.onNodeWithText("Request sent").assertIsDisplayed()
        composeRule.onAllNodesWithText("Your request has successfully been delivered to the DJ application.")
            .assertCountEquals(1)
        composeRule.onNodeWithText("Request status").assertDoesNotExist()
        composeRule.onNodeWithTag("favorite_tracks_list").assertExists()
    }

    @Test
    fun fullVipFavoritesListRemainsBrowsableAndOffersPlayStateSorting() {
        val tracks = (1..1_500).map { position ->
            val status = when {
                position % 10 == 0 -> TrackRequestStatus.Available
                position % 3 == 0 -> TrackRequestStatus.RecentlyPlayed
                else -> TrackRequestStatus.RequestsUnavailable
            }
            FavoriteTrack(
                position = position,
                title = "Favorite $position",
                album = "Album $position",
                artist = "Artist $position",
                availability = TrackRequestAvailability(status),
            )
        }
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        destination = MainDestination.Favorites,
                        selectedStation = station.copy(
                            capabilities = StationCapabilities(
                                supportsAuthentication = true,
                                supportsFavorites = true,
                                supportsRequests = true,
                            ),
                        ),
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "VIP Listener"),
                        favorites = FavoriteTracksState(
                            station.id,
                            FavoriteTracksLoadStatus.Ready,
                            tracks = tracks,
                        ),
                        requests = SongRequestState(station.id, SongRequestLoadStatus.Ready),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("1500 tracks").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToIndex(1_502)
        composeRule.onNodeWithTag("favorite_track_1500").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToIndex(2)
        composeRule.onNodeWithTag("favorite_track_sort").performScrollTo().performClick()
        listOf("Station order", "Track Name", "Album", "Artist", "Genre", "Year", "Length", "Play state").forEach {
            composeRule.onNodeWithText(it).assertExists()
        }
        composeRule.onNodeWithText("Track Name").performClick()
        composeRule.onNodeWithText("Sort: Track Name").assertIsDisplayed()
        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToIndex(4)
        composeRule.onNodeWithText("Favorite 10").assertIsDisplayed()
    }

    @Test
    fun communityContentRequiresAgeTermsAndSeparateRevealActions() {
        val chatStation = station.copy(capabilities = StationCapabilities(supportsChat = true))
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        selectedStation = chatStation,
                        stations = listOf(chatStation),
                        destination = MainDestination.Chat,
                        communitySafety = CommunitySafetyState(),
                        chat = ChatState(
                            chatStation.id,
                            ChatLoadStatus.Ready,
                            messages = listOf(ChatMessage("Listener", "Visible only after access", "12:00")),
                        ),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    communitySafetyActions = CommunitySafetyActions(
                        onSubmitAgeScreen = { _, _, _ ->
                            state = state.copy(
                                communitySafety = state.communitySafety.copy(ageGateStatus = AgeGateStatus.Adult),
                            )
                        },
                        onAcceptTerms = {
                            state = state.copy(
                                communitySafety = state.communitySafety.copy(
                                    acceptedTermsVersion = CURRENT_COMMUNITY_TERMS_VERSION,
                                ),
                            )
                        },
                        onSetCommunityContentVisible = { visible ->
                            state = state.copy(
                                communitySafety = state.communitySafety.copy(communityContentVisible = visible),
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("Visible only after access", substring = true).assertDoesNotExist()
        composeRule.onNodeWithTag("age_month").performTextInput("1")
        composeRule.onNodeWithTag("age_day").performTextInput("2")
        composeRule.onNodeWithTag("age_year").performTextInput("1990")
        composeRule.onNodeWithTag("submit_age_screen").performClick()
        composeRule.onNodeWithText("Terms required").assertIsDisplayed()
        composeRule.onNodeWithTag("review_community_terms").performClick()
        // The terms offer one "I Agree"; the document's own form lines are not repeated on screen.
        composeRule.onAllNodesWithText("I Agree").assertCountEquals(1)
        composeRule.onNodeWithTag("accept_community_terms").performClick()
        composeRule.onNodeWithText("Mature community content is hidden").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("show_community_content").performScrollTo().performClick()
        composeRule.onNodeWithText("Visible only after access", substring = true).assertIsDisplayed()
    }

    @Test
    fun signedInAdultCanEnableStationScopedChatMentionNotifications() {
        var selectedSetting: Pair<StationId, Boolean>? = null
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        destination = MainDestination.More,
                        auth = AuthState(station.id, AuthStatus.SignedIn, displayName = "MorG"),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    communitySafetyActions = CommunitySafetyActions(
                        onSetChatMentionsEnabled = { stationId, enabled ->
                            selectedSetting = stationId to enabled
                            state = state.copy(
                                communityNotifications = CommunityNotificationState(
                                    if (enabled) setOf(stationId) else emptySet(),
                                ),
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithTag("more_community_notifications").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription(
            "Notify when my station name is mentioned",
        ).assertHasClickAction()
        composeRule.onNodeWithTag("chat_mention_notifications_toggle").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertEquals(station.id to true, selectedSetting)
        }
        composeRule.onNodeWithText("Chat mentions enabled for SST").assertIsDisplayed()
    }

    @Test
    fun chatOffersSeparateReportAndImmediateBlockActions() {
        val chatStation = station.copy(capabilities = StationCapabilities(supportsChat = true))
        composeRule.setContent {
            var state by remember {
                mutableStateOf(
                    sampleState().copy(
                        selectedStation = chatStation,
                        stations = listOf(chatStation),
                        destination = MainDestination.Chat,
                        chat = ChatState(
                            chatStation.id,
                            ChatLoadStatus.Ready,
                            messages = listOf(ChatMessage("Troublemaker", "Reportable text", "12:34")),
                        ),
                    ),
                )
            }
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    communitySafetyActions = CommunitySafetyActions(
                        onBlockUser = { stationId, name ->
                            state = state.copy(
                                chat = state.chat?.copy(messages = emptyList()),
                                communitySafety = state.communitySafety.copy(
                                    blockedUsers = listOf(BlockedCommunityUser(stationId, name)),
                                ),
                            )
                        },
                    ),
                )
            }
        }

        composeRule.onNodeWithText("<Troublemaker> Reportable text", substring = true).performClick()
        composeRule.onNodeWithText("Report content").assertIsDisplayed()
        composeRule.onNodeWithText("Report user").assertIsDisplayed()
        composeRule.onNodeWithText("Block user").assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Reportable text", substring = true).assertDoesNotExist()
    }

    @Test
    fun nativeReportDialogCollectsBoundedDetailsBeforeEmailReview() {
        var submitted: AbuseReportSubmission? = null
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        abuseReport = AbuseReportState(
                            stationId = station.id,
                            target = AbuseReportTarget(
                                AbuseReportKind.Content,
                                AbuseReportSource.Chat,
                                "Troublemaker",
                                "12:34",
                                "Reportable text",
                            ),
                            status = AbuseReportStatus.Ready,
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    communitySafetyActions = CommunitySafetyActions(onSubmitReport = { submitted = it }),
                )
            }
        }

        composeRule.onNodeWithText("Report content").assertIsDisplayed()
        composeRule.onNodeWithTag("reporter_name").performTextInput("Reporter")
        composeRule.onNodeWithTag("report_details").performTextInput("Harmless test details")
        composeRule.onNodeWithTag("submit_abuse_report").performClick()
        composeRule.runOnIdle {
            assertEquals("Reporter", submitted?.reporterName)
            assertEquals("Harmless test details", submitted?.optionalDetails)
        }
    }

    @Test
    fun startedEmailHandoffDialogDoesNotClaimTheReportWasSent() {
        var dismissed = false
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        abuseReport = AbuseReportState(
                            stationId = station.id,
                            target = AbuseReportTarget(
                                AbuseReportKind.User,
                                AbuseReportSource.Chat,
                                "Troublemaker",
                            ),
                            status = AbuseReportStatus.EmailHandoffStarted,
                        ),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    communitySafetyActions = CommunitySafetyActions(onDismissReport = { dismissed = true }),
                )
            }
        }

        composeRule.onNodeWithText("not sent unless", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Try again").assertDoesNotExist()
        composeRule.onNodeWithText("Done").assertIsDisplayed().performClick()
        composeRule.runOnIdle { assertTrue(dismissed) }
    }

    @Test
    fun whatWasTypedOnATabSurvivesAnotherTabAndATurnOfTheDevice() {
        var width by mutableStateOf(400.dp)
        var height by mutableStateOf(800.dp)
        var destination by mutableStateOf(MainDestination.Favorites)
        val favoritesStation = station.copy(capabilities = StationCapabilities(supportsFavorites = true))
        composeRule.setContent {
            MaterialTheme {
                Box(Modifier.requiredSize(width, height)) {
                    RadioApp(
                        state = sampleState().copy(
                            stations = listOf(favoritesStation),
                            selectedStation = favoritesStation,
                            destination = destination,
                            auth = AuthState(station.id, AuthStatus.SignedIn, "Listener"),
                            favorites = FavoriteTracksState(
                                station.id,
                                FavoriteTracksLoadStatus.Ready,
                                tracks = listOf(FavoriteTrack(1, "Opening", "Album", "Composer", songId = "11")),
                            ),
                        ),
                        onSelectStation = {},
                        onSelectDestination = { destination = it },
                        onPlay = {},
                        onPause = {},
                        onStop = {},
                        onRefreshQueue = {},
                    )
                }
            }
        }
        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
        composeRule.onNodeWithText("Filter favorites").performTextInput("Open")

        composeRule.runOnUiThread { destination = MainDestination.Queue }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { destination = MainDestination.Favorites }

        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToNode(hasContentDescription("Clear filter"))

        composeRule.runOnUiThread {
            width = 800.dp
            height = 400.dp
        }

        composeRule.onNodeWithTag("tablet_navigation_rail").assertExists()
        composeRule.onNodeWithTag("favorite_tracks_list").performScrollToNode(hasContentDescription("Clear filter"))
    }

    @Test
    fun anotherStationsChatSaysWhichStationItIsAndOffersTheSelectedOne() {
        var shownSelected = 0
        val death = station.copy(id = StationId("dfm"), name = "Death.FM", shortName = "Death")
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = sampleState().copy(
                        selectedStation = death,
                        otherSelectedStation = station,
                        destination = MainDestination.Chat,
                        playback = PlaybackState(status = PlaybackStatus.Playing),
                    ),
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                    onShowSelectedStationChat = { shownSelected++ },
                )
            }
        }

        composeRule.onNodeWithText(otherStationChatNotice(death.name, station.name, isPlaying = true)).assertIsDisplayed()
        composeRule.onNodeWithTag("show_selected_station_chat").performClick()
        assertEquals(1, shownSelected)
    }

    @Test
    fun aSavedSignInBeingCheckedIsNotShownAsSignedOut() {
        val member = station.copy(
            capabilities = StationCapabilities(
                supportsAuthentication = true,
                supportsFavorites = true,
                supportsChat = true,
                supportsListenerActivity = true,
                supportsPrivateMessages = true,
            ),
        )
        var state by mutableStateOf(
            sampleState().copy(
                stations = listOf(member),
                selectedStation = member,
                auth = AuthState(member.id, AuthStatus.Restoring),
                chat = ChatState(member.id, ChatLoadStatus.Ready),
                destination = MainDestination.Favorites,
            ),
        )
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }

        composeRule.onNodeWithText("Checking sign-in…").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in to see your favorites").assertDoesNotExist()

        composeRule.runOnIdle { state = state.copy(destination = MainDestination.Chat) }
        composeRule.onNodeWithText("Checking sign-in…").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in from More to send messages.").assertDoesNotExist()

        composeRule.runOnIdle { state = state.copy(auth = AuthState(member.id, AuthStatus.SignedOut)) }
        composeRule.onNodeWithText("Sign in from More to send messages.").assertIsDisplayed()
        composeRule.runOnIdle { state = state.copy(destination = MainDestination.Favorites) }
        composeRule.onNodeWithText("Sign in to see your favorites").assertIsDisplayed()
    }

    @Test
    fun whatWasTypedForOneStationDoesNotAppearOnAnother() {
        val first = accountStation("sst", "StreamingSoundtracks.com", "SST").copy(
            capabilities = StationCapabilities(supportsAuthentication = true, supportsFavorites = true),
        )
        val second = accountStation("afm", "Adagio.FM", "Adagio").copy(
            capabilities = StationCapabilities(supportsAuthentication = true, supportsFavorites = true),
        )
        fun signedOut(id: StationId) = AuthState(id, AuthStatus.SignedOut, antiSpamPrompt = "Two plus two")
        fun on(selected: Station, destination: MainDestination, signedIn: Boolean) = sampleState().copy(
            stations = listOf(first, second),
            selectedStation = selected,
            destination = destination,
            accounts = listOf(first, second).map { StationAccountUiState(it, signedOut(it.id)) },
            auth = if (signedIn) {
                AuthState(selected.id, AuthStatus.SignedIn, displayName = "Listener")
            } else {
                signedOut(selected.id)
            },
            favorites = FavoriteTracksState(
                selected.id,
                FavoriteTracksLoadStatus.Ready,
                tracks = listOf(FavoriteTrack(1, "Opening", "Album", "Composer")),
            ),
        )
        var state by mutableStateOf(on(first, MainDestination.Favorites, signedIn = true))
        composeRule.setContent {
            MaterialTheme {
                RadioApp(
                    state = state,
                    onSelectStation = {},
                    onSelectDestination = {},
                    onPlay = {},
                    onPause = {},
                    onStop = {},
                    onRefreshQueue = {},
                )
            }
        }
        fun show(selected: Station, destination: MainDestination, signedIn: Boolean) {
            composeRule.runOnIdle { state = on(selected, MainDestination.Player, signedIn) }
            composeRule.waitForIdle()
            composeRule.runOnIdle { state = on(selected, destination, signedIn) }
            composeRule.waitForIdle()
        }

        composeRule.onNode(hasSetTextAction()).performTextInput("Open")
        show(second, MainDestination.Favorites, signedIn = true)
        composeRule.onNodeWithText("Open").assertDoesNotExist()
        show(first, MainDestination.Favorites, signedIn = true)
        composeRule.onNodeWithText("Open").assertExists()

        show(first, MainDestination.More, signedIn = false)
        composeRule.onNodeWithTag("account_username_sst").performScrollTo().performTextInput("sstname")
        show(second, MainDestination.More, signedIn = false)
        composeRule.onNodeWithText("sstname").assertDoesNotExist()
        show(first, MainDestination.More, signedIn = false)
        composeRule.onNodeWithText("sstname").assertExists()
    }

    private fun sampleState() = MainUiState(
        stations = listOf(station),
        selectedStation = station,
        communitySafety = CommunitySafetyState(
            ageGateStatus = AgeGateStatus.Adult,
            acceptedTermsVersion = CURRENT_COMMUNITY_TERMS_VERSION,
            communityContentVisible = true,
        ),
    )

    private fun accountStation(id: String, name: String, shortName: String) = Station(
        id = StationId(id),
        name = name,
        shortName = shortName,
        description = "$name live radio",
        websiteUrl = "https://$id.example/",
        capabilities = StationCapabilities(supportsAuthentication = true),
    )

    private fun tabletStations() = listOf(
        accountStation("sst", "StreamingSoundtracks.com", "SST"),
        accountStation("1980s", "1980s.FM", "1980s"),
        accountStation("afm", "Adagio.FM", "Adagio"),
        accountStation("dfm", "Death.FM", "Death"),
        accountStation("efm", "Entranced.FM", "Entranced"),
    ).map { station ->
        station.copy(
            streams = listOf(
                StreamVariant("https://example.invalid/${station.id.value}", "Test", 0),
            ),
        )
    }

    /** The artwork offers "Next station" and "Previous station" as accessibility actions in place of the old arrows. */
    private fun performStationDialAction(label: String) {
        val actions = composeRule.onNodeWithTag("station_dial").fetchSemanticsNode().config[SemanticsActions.CustomActions]
        val action = actions.first { it.label == label }
        composeRule.runOnUiThread { action.action() }
        composeRule.waitForIdle()
    }

    /** A pinned viewport wider than the display is centred and clipped, so the test needs a tablet-sized display. */
    private fun assumeDisplayHolds(width: androidx.compose.ui.unit.Dp, height: androidx.compose.ui.unit.Dp) {
        val configuration = InstrumentationRegistry.getInstrumentation().targetContext.resources.configuration
        val longest = maxOf(configuration.screenWidthDp, configuration.screenHeightDp)
        val shortest = minOf(configuration.screenWidthDp, configuration.screenHeightDp)
        Assume.assumeTrue(
            "needs a ${width.value.toInt()}x${height.value.toInt()} dp display, this one is ${longest}x$shortest dp",
            longest >= width.value && shortest >= height.value,
        )
    }

    private fun assertCompactLandscapeFallbackVisible(
        width: androidx.compose.ui.unit.Dp,
        height: androidx.compose.ui.unit.Dp,
        fontScale: Float,
    ) {
        assumeDisplayHolds(width, height)
        val stations = tabletStations()
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = fontScale),
            ) {
                MaterialTheme {
                    Box(Modifier.requiredSize(width, height)) {
                        AdaptivePlayerScreen(
                            state = sampleState().copy(
                                stations = stations,
                                selectedStation = stations.first(),
                            ),
                            padding = androidx.compose.foundation.layout.PaddingValues(0.dp),
                            onSelectStation = {},
                            onPlay = {},
                            onStop = {},
                        )
                    }
                }
            }
        }

        composeRule.onNodeWithTag("expanded_landscape_player").assertDoesNotExist()
        composeRule.onNodeWithTag("landscape_player").assertIsDisplayed()
        composeRule.onNodeWithTag("primary_play_pause").assertIsDisplayed()
        composeRule.onNodeWithTag("landscape_station_selector").assertIsDisplayed()
        stations.forEach { station ->
            composeRule.onNodeWithTag("landscape_station_${station.id.value}").assertIsDisplayed()
        }
    }

    private companion object {
        val station = Station(
            id = StationId("sst"),
            name = "StreamingSoundtracks.com",
            shortName = "SST",
            description = "Movie, game, TV and anime scores",
            websiteUrl = "https://www.streamingsoundtracks.com/",
        )
    }
}
