package com.codeframe78.twentyfourseven.player.ui

import kotlinx.coroutines.flow.flowOf
import com.codeframe78.twentyfourseven.player.domain.UnavailableStationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.StationExtrasState
import com.codeframe78.twentyfourseven.player.domain.StationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.OnlineMember
import com.codeframe78.twentyfourseven.player.domain.MembersStatus
import com.codeframe78.twentyfourseven.player.domain.MembersState
import com.codeframe78.twentyfourseven.player.domain.MemberSummary
import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsStatus
import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsState
import com.codeframe78.twentyfourseven.player.domain.AlbumReview
import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.data.InMemoryStationPreferencesRepository
import com.codeframe78.twentyfourseven.player.data.InMemoryCommunitySafetyRepository
import com.codeframe78.twentyfourseven.player.data.NetworkSongRequestRepository
import com.codeframe78.twentyfourseven.player.data.RequestSearchPage
import com.codeframe78.twentyfourseven.player.data.SongRequestRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.UnavailableAuthRepository
import com.codeframe78.twentyfourseven.player.data.UnavailableChatRepository
import com.codeframe78.twentyfourseven.player.data.UnavailableSongRequestRepository
import com.codeframe78.twentyfourseven.player.data.UnavailableFavoriteTracksRepository
import com.codeframe78.twentyfourseven.player.data.UnavailableListenerActivityRepository
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.ChatMessage
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.SentChatMessage
import androidx.lifecycle.SavedStateHandle
import com.codeframe78.twentyfourseven.player.data.ExtrasRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.FavoriteTracksPage
import com.codeframe78.twentyfourseven.player.data.NetworkStationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.ProfileEditForm
import com.codeframe78.twentyfourseven.player.domain.ProfileEditStatus
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesStatus
import com.codeframe78.twentyfourseven.player.domain.MemberListSort
import java.time.LocalDate
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMentionSnapshot
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationState
import com.codeframe78.twentyfourseven.player.domain.AuthRepository
import com.codeframe78.twentyfourseven.player.domain.AgeGateStatus
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.CURRENT_COMMUNITY_TERMS_VERSION
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.PlaybackController
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.domain.NowPlayingRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.QueueLoadStatus
import com.codeframe78.twentyfourseven.player.domain.QueueRepository
import com.codeframe78.twentyfourseven.player.domain.QueueState
import com.codeframe78.twentyfourseven.player.domain.QueueTrack
import com.codeframe78.twentyfourseven.player.domain.FavoriteTrack
import com.codeframe78.twentyfourseven.player.domain.FavoriteActionStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteActionState
import com.codeframe78.twentyfourseven.player.domain.UnavailableTrackActionsRepository
import com.codeframe78.twentyfourseven.player.domain.TrackActionsState
import com.codeframe78.twentyfourseven.player.domain.TrackActionsRepository
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksLoadStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksRepository
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksState
import com.codeframe78.twentyfourseven.player.domain.RequestableTrack
import com.codeframe78.twentyfourseven.player.domain.TrackRequestStatus
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.LocalStationPreferences
import com.codeframe78.twentyfourseven.player.domain.StartupStationMode
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityRepository
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityState
import com.codeframe78.twentyfourseven.player.domain.MembershipTier
import com.codeframe78.twentyfourseven.player.domain.RequestHistoryEntry
import com.codeframe78.twentyfourseven.player.domain.RequestReadiness
import com.codeframe78.twentyfourseven.player.domain.RequestConfirmationContext
import com.codeframe78.twentyfourseven.player.domain.RequestSearchField
import com.codeframe78.twentyfourseven.player.domain.RequestSearchTarget
import com.codeframe78.twentyfourseven.player.domain.RequestSuggestionMode
import com.codeframe78.twentyfourseven.player.domain.SongRequestRepository
import com.codeframe78.twentyfourseven.player.domain.SongRequestState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `selection and playback actions are delegated through domain contracts`() = runTest(dispatcher) {
        val stations = BootstrapStationRepository()
        val playback = FakePlaybackController()
        val queue = FakeQueueRepository()
        val viewModel = MainViewModel(
            stations,
            playback,
            FakeNowPlayingRepository(),
            queue,
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        advanceUntilIdle()

        assertEquals("sst", playback.selectedStation?.id?.value)

        viewModel.selectStation(StationId("afm"))
        viewModel.play()
        viewModel.pause()
        viewModel.stop()
        viewModel.setSleepTimer(30L * 60L * 1_000L)
        viewModel.cancelSleepTimer()
        viewModel.refreshQueue()
        advanceUntilIdle()

        assertEquals("afm", playback.selectedStation?.id?.value)
        assertEquals(1, playback.playCalls)
        assertEquals(1, playback.pauseCalls)
        assertEquals(1, playback.stopCalls)
        assertEquals(listOf(30L * 60L * 1_000L), playback.sleepTimerDurations)
        assertEquals(1, playback.cancelSleepTimerCalls)
        assertEquals(StationId("afm"), queue.refreshedStation)
    }

    @Test
    fun `now playing title updates remain scoped to the selected station`() = runTest(dispatcher) {
        val nowPlaying = FakeNowPlayingRepository()
        val playback = FakePlaybackController()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            playback,
            nowPlaying,
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        nowPlaying.state.value = NowPlayingState(StationId("sst"), "First raw title")
        advanceUntilIdle()
        assertEquals("First raw title", viewModel.uiState.value.nowPlaying.displayTitle)
        assertEquals("First raw title", playback.nowPlaying.displayTitle)

        nowPlaying.state.value = NowPlayingState(StationId("sst"), "Updated raw title")
        advanceUntilIdle()
        assertEquals("Updated raw title", viewModel.uiState.value.nowPlaying.displayTitle)

        viewModel.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertNull(viewModel.uiState.value.nowPlaying.displayTitle)
    }

    @Test
    fun `destination selection is exposed as immutable ui state`() = runTest(dispatcher) {
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(MainDestination.Player, viewModel.uiState.value.destination)

        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()

        assertEquals(MainDestination.Chat, viewModel.uiState.value.destination)
    }

    @Test
    fun `startup preference actions update immutable state without switching playback`() = runTest(dispatcher) {
        val preferences = InMemoryStationPreferencesRepository()
        val playback = FakePlaybackController()
        val viewModel = MainViewModel(
            BootstrapStationRepository(preferences),
            playback,
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.setStartupStation(StationId("dfm"))
        advanceUntilIdle()

        assertEquals(StartupStationMode.Fixed, viewModel.uiState.value.stationPreferences.startupMode)
        assertEquals(StationId("dfm"), viewModel.uiState.value.stationPreferences.defaultStationId)
        assertEquals(StationId("sst"), viewModel.uiState.value.selectedStation?.id)
        assertEquals(listOf(StationId("sst")), playback.selectedStations)

        viewModel.selectStation(StationId("afm"))
        viewModel.useLastStationAtStartup()
        advanceUntilIdle()

        assertEquals(StartupStationMode.LastSelected, viewModel.uiState.value.stationPreferences.startupMode)
        assertEquals(StationId("afm"), viewModel.uiState.value.stationPreferences.lastStationId)
        assertEquals(null, viewModel.uiState.value.stationPreferences.defaultStationId)
    }

    @Test
    fun `fixed startup station is the first and only station delivered to playback`() = runTest(dispatcher) {
        val preferences = InMemoryStationPreferencesRepository(
            LocalStationPreferences(
                startupMode = StartupStationMode.Fixed,
                defaultStationId = StationId("dfm"),
            ),
        )
        val playback = FakePlaybackController()

        MainViewModel(
            BootstrapStationRepository(preferences),
            playback,
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        advanceUntilIdle()

        assertEquals(listOf(StationId("dfm")), playback.selectedStations)
    }

    @Test
    fun `all station accounts restore and remain independently visible`() = runTest(dispatcher) {
        val auth = FakeAuthRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(
            listOf("1980s", "afm", "dfm", "efm", "sst"),
            viewModel.uiState.value.accounts.map { it.station.id.value },
        )
        assertEquals(
            setOf("sst", "1980s", "afm", "dfm", "efm"),
            auth.restoredStations.map { it.value }.toSet(),
        )

        auth.emit(AuthState(StationId("sst"), AuthStatus.SignedIn, displayName = "SST listener"))
        auth.emit(AuthState(StationId("afm"), AuthStatus.Expired, errorMessage = "Expired"))
        advanceUntilIdle()

        assertEquals(AuthStatus.SignedIn, viewModel.uiState.value.auth?.status)
        assertEquals(
            AuthStatus.Expired,
            viewModel.uiState.value.accounts.first { it.station.id == StationId("afm") }.auth.status,
        )

        viewModel.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertEquals(AuthStatus.Expired, viewModel.uiState.value.auth?.status)
        assertEquals(
            AuthStatus.SignedIn,
            viewModel.uiState.value.accounts.first { it.station.id == StationId("sst") }.auth.status,
        )
    }

    @Test
    fun `account actions target explicit station without changing another session`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            emit(AuthState(StationId("sst"), AuthStatus.SignedIn, displayName = "SST listener"))
            emit(AuthState(StationId("afm"), AuthStatus.SignedIn, displayName = "Adagio listener"))
        }
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.refreshAuth(StationId("dfm"))
        viewModel.signIn(StationId("efm"), "Listener", "transient", "A1B2C3")
        viewModel.signOut(StationId("sst"))
        advanceUntilIdle()

        assertEquals(listOf(StationId("dfm")), auth.refreshedStations)
        assertEquals(listOf(StationId("efm")), auth.signedInStations)
        assertEquals(listOf(StationId("sst")), auth.signedOutStations)
        assertEquals(
            AuthStatus.SignedIn,
            viewModel.uiState.value.accounts.first { it.station.id == StationId("afm") }.auth.status,
        )
    }

    @Test
    fun `expired session clears only that station protected memory state`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val auth = FakeAuthRepository().apply {
            emit(AuthState(stationId, AuthStatus.SignedIn, displayName = "Listener"))
            emit(AuthState(StationId("afm"), AuthStatus.SignedIn, displayName = "Other listener"))
        }
        val favorites = FakeFavoriteTracksRepository(
            FavoriteTracksState(
                stationId,
                FavoriteTracksLoadStatus.Ready,
                tracks = listOf(FavoriteTrack(1, "Protected favorite", "Album", "Artist")),
            ),
        )
        val listenerActivity = FakeListenerActivityRepository().apply {
            emit(
                ListenerActivityState(
                    stationId,
                    ListenerActivityLoadStatus.Ready,
                    membershipTier = MembershipTier.Vip,
                ),
            )
        }
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            listenerActivity,
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        auth.emit(AuthState(stationId, AuthStatus.Expired, errorMessage = "Expired"))
        advanceUntilIdle()

        assertEquals(listOf(stationId), favorites.clearedStations)
        assertEquals(listOf(stationId), listenerActivity.clearedStations)
        assertEquals(AuthStatus.SignedIn, auth.observeAuth(StationId("afm")).first().status)
    }

    @Test
    fun `listener activity is refreshed only for the signed-in station and observed for the selected one`() = runTest(dispatcher) {
        val auth = FakeAuthRepository().apply {
            emit(AuthState(StationId("sst"), AuthStatus.SignedIn, displayName = "Listener"))
        }
        val listenerActivity = FakeListenerActivityRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            listenerActivity,
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.selectDestination(MainDestination.More)
        advanceUntilIdle()

        assertEquals(StationId("sst"), listenerActivity.observedStation)
        assertEquals(listOf(StationId("sst")), listenerActivity.refreshedStations)
        assertEquals(1, listenerActivity.activeObservations)

        listenerActivity.emit(
            ListenerActivityState(
                stationId = StationId("sst"),
                status = ListenerActivityLoadStatus.Ready,
                membershipTier = MembershipTier.Vip,
                requestReadiness = RequestReadiness.Ready,
                recentRequests = listOf(RequestHistoryEntry(1, "Album - Track - Artist", "14 Jul 26 - 17:38")),
            ),
        )
        advanceUntilIdle()
        assertEquals(MembershipTier.Vip, viewModel.uiState.value.listenerActivity?.membershipTier)

        // Every station carries request activity, so the More tab observes the newly selected station too, but a
        // refresh is only ever sent for a station the listener is signed in to.
        viewModel.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertEquals(StationId("afm"), listenerActivity.observedStation)
        assertEquals(1, listenerActivity.activeObservations)
        assertEquals(StationId("afm"), viewModel.uiState.value.listenerActivity?.stationId)
        assertEquals(listOf(StationId("sst")), listenerActivity.refreshedStations)

        viewModel.signOut(StationId("sst"))
        advanceUntilIdle()
        assertEquals(listOf(StationId("sst")), listenerActivity.clearedStations)
    }

    @Test
    fun `request confirmation opens Queue and refreshes it after submission`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val queue = FakeQueueRepository().apply {
            emit(QueueState(stationId, QueueLoadStatus.Ready))
        }
        val auth = FakeAuthRepository().apply {
            emit(AuthState(stationId, AuthStatus.SignedIn, "Test Listener"))
        }
        val activity = FakeListenerActivityRepository().apply {
            emit(
                ListenerActivityState(
                    stationId = stationId,
                    status = ListenerActivityLoadStatus.Ready,
                    membershipTier = MembershipTier.Standard,
                    requestReadiness = RequestReadiness.Ready,
                ),
            )
        }
        val requests = RecordingSongRequestRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            queue,
            auth,
            UnavailableChatRepository(),
            requests,
            UnavailableFavoriteTracksRepository(),
            activity,
            enabledSafetyRepository(),
        )

        viewModel.confirmSongRequest("One request")
        advanceUntilIdle()

        assertEquals(stationId, queue.refreshedStation)
        assertEquals(listOf(stationId), activity.refreshedStations)
        assertEquals(stationId, requests.confirmedStation)
        assertEquals("One request", requests.confirmedMessage)
        assertEquals(AuthStatus.SignedIn, requests.confirmedContext?.auth?.status)
        assertEquals("Test Listener", requests.confirmedContext?.auth?.displayName)
        assertEquals(QueueLoadStatus.Ready, requests.confirmedContext?.queue?.status)
        assertEquals(RequestReadiness.Ready, requests.confirmedContext?.listenerActivity?.requestReadiness)
        assertEquals(true, requests.confirmedContext?.requiresListenerActivity)
    }

    @Test
    fun `queue state follows selected station and stays immutable`() = runTest(dispatcher) {
        val queue = FakeQueueRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            queue,
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(StationId("sst"), viewModel.uiState.value.queue?.stationId)
        assertEquals(StationId("sst"), viewModel.uiState.value.auth?.stationId)

        viewModel.selectDestination(MainDestination.Queue)
        advanceUntilIdle()
        assertEquals(StationId("sst"), queue.observedStation)
        assertEquals(1, queue.activeObservations)

        viewModel.selectStation(StationId("dfm"))
        advanceUntilIdle()

        assertEquals(StationId("dfm"), viewModel.uiState.value.queue?.stationId)
        assertEquals(StationId("dfm"), viewModel.uiState.value.auth?.stationId)
        assertEquals(QueueLoadStatus.Unavailable, viewModel.uiState.value.queue?.status)
        assertEquals(StationId("dfm"), queue.observedStation)
        assertEquals(1, queue.activeObservations)

        viewModel.selectDestination(MainDestination.Player)
        advanceUntilIdle()
        assertEquals(0, queue.activeObservations)
    }

    @Test
    fun `chat state is station scoped and observed only on chat destination`() = runTest(dispatcher) {
        val chat = FakeChatRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(StationId("sst"), viewModel.uiState.value.chat?.stationId)
        assertEquals(0, chat.activeObservations)

        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()
        assertEquals(StationId("sst"), chat.observedStation)
        assertEquals(1, chat.activeObservations)

        viewModel.refreshChat()
        viewModel.sendChatMessage("Hello")
        advanceUntilIdle()
        assertEquals(StationId("sst"), chat.refreshedStation)
        assertEquals(StationId("sst"), chat.sentStation)
        assertEquals("Hello", chat.sentMessage)

        viewModel.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertEquals(StationId("afm"), viewModel.uiState.value.chat?.stationId)
        assertEquals(StationId("afm"), chat.observedStation)
        assertEquals(1, chat.activeObservations)

        viewModel.selectDestination(MainDestination.Player)
        advanceUntilIdle()
        assertEquals(0, chat.activeObservations)
    }

    @Test
    fun `chat draft stays across screens until the station shows the message`() = runTest(dispatcher) {
        val chat = FakeChatRepository()
        val savedState = SavedStateHandle()
        fun viewModel() = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
            savedState = savedState,
        )
        val viewModel = viewModel()
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()

        viewModel.setChatDraft(StationId("sst"), "Half typed")
        viewModel.selectDestination(MainDestination.Player)
        viewModel.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.chatDraft)
        viewModel.selectStation(StationId("sst"))
        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()
        assertEquals("Half typed", viewModel.uiState.value.chatDraft)

        // A send the station has not shown leaves the text where it is.
        viewModel.sendChatMessage("Half typed")
        advanceUntilIdle()
        assertEquals("Half typed", viewModel.uiState.value.chatDraft)

        // A recreated screen starts from the saved text.
        val recreated = viewModel()
        backgroundScope.launch { recreated.uiState.collect() }
        advanceUntilIdle()
        assertEquals("Half typed", recreated.uiState.value.chatDraft)

        chat.emit(
            ChatState(StationId("sst"), ChatLoadStatus.Ready, lastSent = SentChatMessage(1, "Half typed")),
        )
        advanceUntilIdle()
        assertEquals("", viewModel.uiState.value.chatDraft)

        // Each send clears once: the same words typed again stay.
        viewModel.setChatDraft(StationId("sst"), "Half typed")
        viewModel.selectDestination(MainDestination.Player)
        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()
        assertEquals("Half typed", viewModel.uiState.value.chatDraft)
    }

    @Test
    fun `community content stays unobserved and cannot be posted before the complete access flow`() = runTest(dispatcher) {
        val chat = FakeChatRepository()
        val safety = InMemoryCommunitySafetyRepository(today = { java.time.LocalDate.of(2026, 7, 15) })
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            safety,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Chat)
        viewModel.refreshChat()
        viewModel.sendChatMessage("Blocked before consent")
        advanceUntilIdle()

        assertEquals(0, chat.activeObservations)
        assertNull(chat.refreshedStation)
        assertNull(chat.sentMessage)

        viewModel.submitCommunityAgeScreen(1990, 1, 2)
        viewModel.acceptCommunityTerms()
        viewModel.setCommunityContentVisible(true)
        advanceUntilIdle()
        viewModel.sendChatMessage("Allowed after consent")
        advanceUntilIdle()

        assertEquals(1, chat.activeObservations)
        assertEquals("Allowed after consent", chat.sentMessage)
        assertEquals(true, viewModel.uiState.value.communitySafety.canContributeCommunityContent)
    }

    @Test
    fun `blocking a station user immediately hides chat and request attribution`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val chat = FakeChatRepository().apply {
            emit(
                ChatState(
                    stationId,
                    messages = listOf(
                        ChatMessage("Blocked Listener", "unsafe text", "12:00"),
                        ChatMessage("Visible Listener", "ordinary text", "12:01"),
                    ),
                ),
            )
        }
        val queue = FakeQueueRepository()
        val safety = enabledSafetyRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            queue,
            UnavailableAuthRepository(),
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            safety,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Chat)
        advanceUntilIdle()
        assertEquals(2, viewModel.uiState.value.chat?.messages?.size)

        viewModel.blockCommunityUser(stationId, "  blocked listener ")
        advanceUntilIdle()
        assertEquals(listOf("Visible Listener"), viewModel.uiState.value.chat?.messages?.map { it.authorDisplayName })

        viewModel.selectDestination(MainDestination.Queue)
        queue.emit(
            QueueState(
                stationId,
                QueueLoadStatus.Ready,
                upcoming = listOf(
                    QueueTrack(1, "One", requesterName = "Blocked Listener", requestMessage = "hidden"),
                    QueueTrack(2, "Two", requesterName = "Visible Listener", requestMessage = "visible"),
                ),
            ),
        )
        advanceUntilIdle()

        assertNull(viewModel.uiState.value.queue?.upcoming?.first()?.requesterName)
        assertNull(viewModel.uiState.value.queue?.upcoming?.first()?.requestMessage)
        assertEquals("Visible Listener", viewModel.uiState.value.queue?.upcoming?.last()?.requesterName)
        assertEquals("visible", viewModel.uiState.value.queue?.upcoming?.last()?.requestMessage)
    }

    @Test
    fun `ready chat sends station block identities to notification contract`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val auth = FakeAuthRepository().apply {
            emit(AuthState(stationId, AuthStatus.SignedIn, displayName = "MorG"))
        }
        val chat = FakeChatRepository()
        val safety = enabledSafetyRepository().apply { blockUser(stationId, "Blocked Listener") }
        val notifications = FakeCommunityNotificationRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            safety,
            notifications,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Chat)
        chat.emit(
            ChatState(
                stationId,
                com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus.Ready,
                listOf(
                    ChatMessage("Blocked Listener", "MorG should not see this", "12:00"),
                    ChatMessage("Visible Listener", "Hello MorG", "12:01"),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(listOf("Blocked Listener", "Visible Listener"), notifications.snapshots.last().messages.map(ChatMessage::authorDisplayName))
        assertEquals(setOf("Blocked Listener"), notifications.snapshots.last().blockedAuthorDisplayNames)
        assertEquals("MorG", notifications.snapshots.last().signedInDisplayName)
    }

    @Test
    fun `favorites retain station-provided requestability when queue changes`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val queue = FakeQueueRepository()
        val favoriteRequest = RequestableTrack(
            albumId = "ALBUM_1",
            songId = "12345",
            title = "Example Track",
            artist = "Example Artist",
            eligible = true,
            albumTitle = "Example Album",
        )
        val favorites = FakeFavoriteTracksRepository(
            FavoriteTracksState(
                stationId,
                FavoriteTracksLoadStatus.Ready,
                tracks = listOf(
                    FavoriteTrack(
                        position = 1,
                        title = "Example Track",
                        album = "Example Album",
                        artist = "Example Artist",
                        requestTrack = favoriteRequest,
                    ),
                ),
            ),
        )
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            queue,
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Favorites)
        queue.emit(QueueState(stationId, QueueLoadStatus.Ready))
        advanceUntilIdle()
        assertEquals(TrackRequestStatus.Available, viewModel.uiState.value.favorites?.tracks?.single()?.availability?.status)

        queue.emit(
            QueueState(
                stationId,
                QueueLoadStatus.Ready,
                upcoming = listOf(
                    QueueTrack(
                        1,
                        "Example Track",
                        albumId = "ALBUM_1",
                        artistName = "Example Artist",
                        albumTitle = "Example Album",
                    ),
                ),
            ),
        )
        advanceUntilIdle()

        assertEquals(TrackRequestStatus.Available, viewModel.uiState.value.favorites?.tracks?.single()?.availability?.status)
        assertEquals(1, queue.activeObservations)
    }

    @Test
    fun `unrelated metadata updates preserve a full favorites list instance`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val sourceTracks = (1..1_500).map { position ->
            FavoriteTrack(position, "Favorite $position", "Album $position", "Artist $position")
        }
        val favorites = FakeFavoriteTracksRepository(
            FavoriteTracksState(
                stationId,
                FavoriteTracksLoadStatus.Ready,
                tracks = sourceTracks,
            ),
        )
        val nowPlaying = FakeNowPlayingRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            nowPlaying,
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Favorites)
        advanceUntilIdle()
        val beforeMetadataUpdate = viewModel.uiState.value.favorites?.tracks

        nowPlaying.state.value = NowPlayingState(stationId, "A newly reported track")
        advanceUntilIdle()

        assertSame(sourceTracks, beforeMetadataUpdate)
        assertSame(beforeMetadataUpdate, viewModel.uiState.value.favorites?.tracks)
    }

    @Test
    fun `the station's current track is shown before Play and yields to playback's own track`() = runTest(dispatcher) {
        val station = StationId("sst")
        val playback = FakePlaybackController()
        val nowPlaying = FakeNowPlayingRepository()
        val onAir = FakeNowPlayingDetails(NowPlayingState(station, "Composer Two - Opening", track = "Opening"))
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            playback,
            nowPlaying,
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
            nowPlayingDetails = onAir,
            elapsedRealtimeMillis = { 0L },
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        runCurrent()

        assertEquals("Composer Two - Opening", viewModel.uiState.value.nowPlaying.displayTitle)
        assertEquals(listOf(station), onAir.requests)
        // The preview never reaches the media session; only playback's own track does.
        assertEquals(null, playback.nowPlaying.displayTitle)

        advanceTimeBy(31_000)
        runCurrent()
        assertEquals(2, onAir.requests.size)

        (playback.state as MutableStateFlow<PlaybackState>).value = PlaybackState(status = PlaybackStatus.Playing)
        runCurrent()
        // Until playback reports its own track, the last on-air reading stays on screen.
        assertEquals("Composer Two - Opening", viewModel.uiState.value.nowPlaying.displayTitle)

        nowPlaying.state.value = NowPlayingState(station, "Composer Three - Finale")
        runCurrent()
        assertEquals("Composer Three - Finale", viewModel.uiState.value.nowPlaying.displayTitle)

        advanceTimeBy(300_000)
        runCurrent()
        assertEquals(2, onAir.requests.size)
    }

    @Test
    fun `an album page opens for a valid album and closes when a request is confirmed`() = runTest(dispatcher) {
        val requests = RecordingSongRequestRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            requests,
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.openAlbum("not an album", null, null)
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.album)

        viewModel.openAlbum("B000000001", "Album Two", null)
        advanceUntilIdle()
        assertEquals("B000000001", viewModel.uiState.value.album?.albumId)
        assertEquals("Album Two", viewModel.uiState.value.album?.title)
        assertEquals(listOf<RequestSearchTarget>(RequestSearchTarget.Album("B000000001")), requests.openedTargets)

        viewModel.confirmSongRequest("")
        advanceUntilIdle()
        assertEquals(null, viewModel.uiState.value.album)
        assertEquals(MainDestination.Queue, viewModel.uiState.value.destination)
    }

    @Test
    fun `returning to More reads request activity again once it has aged`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        var now = 100_000L
        val auth = FakeAuthRepository().apply { emit(AuthState(stationId, AuthStatus.SignedIn, "Listener")) }
        val activity = FakeListenerActivityRepository().apply {
            emit(ListenerActivityState(stationId, ListenerActivityLoadStatus.Ready, loadedAtElapsedMillis = now))
        }
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            activity,
            enabledSafetyRepository(),
            elapsedRealtimeMillis = { now },
        )

        viewModel.selectDestination(MainDestination.More)
        advanceUntilIdle()
        assertEquals(emptyList<StationId>(), activity.refreshedStations)

        now += 60_000L
        viewModel.selectDestination(MainDestination.More)
        advanceUntilIdle()
        assertEquals(listOf(stationId), activity.refreshedStations)
    }

    @Test
    fun `switching station does not wait for a search in flight`() = runTest(dispatcher) {
        val gate = CompletableDeferred<Unit>()
        val remote = object : SongRequestRemoteDataSource {
            override suspend fun search(
                stationId: StationId,
                query: String,
                field: RequestSearchField,
                start: Int,
            ): RequestSearchPage {
                gate.await()
                return RequestSearchPage(emptyList())
            }

            override suspend fun loadArtistAlbums(stationId: StationId, artistName: String) = error("unused")
            override suspend fun suggest(stationId: StationId, mode: RequestSuggestionMode) = error("unused")
            override suspend fun loadAlbum(stationId: StationId, albumId: String) = error("unused")
            override suspend fun submit(stationId: StationId, track: RequestableTrack, message: String) = error("unused")
        }
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            NetworkSongRequestRepository(remote),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()
        viewModel.searchRequests("Example", RequestSearchField.Title)
        runCurrent()

        viewModel.selectStation(StationId("afm"))
        runCurrent()

        assertEquals(StationId("afm"), viewModel.uiState.value.selectedStation?.id)
        gate.complete(Unit)
        advanceUntilIdle()
    }

    @Test
    fun `reviews and member lists follow blocks and community access, and a request closes them`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        fun member(name: String) = MemberSummary(name, null, null, null, null, null, null, 1, isOnline = false, isVip = false)
        val extras = FakeExtrasRepository(
            StationExtrasState(
                stationId,
                albumReviews = AlbumReviewsState(
                    "B000000001",
                    AlbumReviewsStatus.Ready,
                    listOf(
                        AlbumReview("One", "Blocked Listener", null, null, "unsafe review", null),
                        AlbumReview("Two", "Visible Listener", null, null, "ordinary review", null),
                    ),
                ),
                members = MembersState(
                    status = MembersStatus.Ready,
                    online = listOf(
                        OnlineMember("Blocked Listener", "1", null),
                        OnlineMember("Blocked Liste...", "1", null, isNameTruncated = true),
                        OnlineMember("Visible Listener", "2", null),
                    ),
                    members = listOf(member("Blocked Listener"), member("Visible Listener")),
                ),
            ),
        )
        val safety = enabledSafetyRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            UnavailableAuthRepository(),
            UnavailableChatRepository(),
            RecordingSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            safety,
            extras = extras,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.blockCommunityUser(stationId, "Blocked Listener")
        advanceUntilIdle()

        val blocked = viewModel.uiState.value.extras!!
        assertEquals(listOf("Visible Listener"), blocked.albumReviews.reviews.map { it.author })
        assertEquals(listOf("Visible Listener"), blocked.members.online.map { it.username })
        assertEquals(listOf("Visible Listener"), blocked.members.members.map { it.username })
        assertEquals(1, blocked.members.hiddenBlockedMembers)

        viewModel.confirmSongRequest("")
        advanceUntilIdle()
        assertEquals(1, extras.historyCloses)
        assertEquals(1, extras.memberCloses)

        viewModel.setCommunityContentVisible(false)
        advanceUntilIdle()
        val hidden = viewModel.uiState.value.extras!!
        assertEquals(emptyList<AlbumReview>(), hidden.albumReviews.reviews)
        assertEquals(emptyList<OnlineMember>(), hidden.members.online)
        assertEquals(emptyList<MemberSummary>(), hidden.members.members)
    }

    @Test
    fun `a mention opens that station's chat and leaves the selected station and its audio alone`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val dfm = StationId("dfm")
        val stations = BootstrapStationRepository().apply { selectStation(sst) }
        val playback = FakePlaybackController()
        val chat = FakeChatRepository()
        val auth = FakeAuthRepository().apply {
            emit(AuthState(sst, AuthStatus.SignedIn, "Listener"))
            emit(AuthState(dfm, AuthStatus.SignedIn, "Metalhead"))
        }
        val extras = FakeExtrasRepository(StationExtrasState(sst))
        val viewModel = MainViewModel(
            stations,
            playback,
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            chat,
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
            extras = extras,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.openStationChat(dfm)
        advanceUntilIdle()

        assertEquals(listOf(sst), playback.selectedStations)
        assertEquals(sst, stations.observeSelectedStation().first().id)
        assertEquals(0, playback.stopCalls + playback.playCalls + playback.pauseCalls)
        val shown = viewModel.uiState.value
        assertEquals(MainDestination.Chat, shown.destination)
        assertEquals(dfm, shown.selectedStation?.id)
        assertEquals(sst, shown.otherSelectedStation?.id)
        assertEquals("Metalhead", shown.auth?.displayName)
        assertEquals(dfm, shown.chat?.stationId)
        assertEquals(1, shown.chatOpenRequest)
        // The screens that were covering Chat are closed, on the station left and the one shown.
        assertEquals(2, extras.historyCloses)
        assertEquals(2, extras.memberCloses)

        viewModel.sendChatMessage("hello")
        advanceUntilIdle()
        assertEquals(dfm, chat.sentStation)

        viewModel.selectDestination(MainDestination.Player)
        advanceUntilIdle()
        assertEquals(sst, viewModel.uiState.value.selectedStation?.id)
        assertNull(viewModel.uiState.value.otherSelectedStation)
        assertEquals(listOf(sst), playback.selectedStations)
    }

    @Test
    fun `a mention for the selected station opens its chat without a second station, and choosing a station ends it`() =
        runTest(dispatcher) {
            val stations = BootstrapStationRepository().apply { selectStation(StationId("sst")) }
            val viewModel = MainViewModel(
                stations,
                FakePlaybackController(),
                FakeNowPlayingRepository(),
                FakeQueueRepository(),
                FakeAuthRepository(),
                FakeChatRepository(),
                UnavailableSongRequestRepository(),
                UnavailableFavoriteTracksRepository(),
                UnavailableListenerActivityRepository(),
                enabledSafetyRepository(),
            )
            backgroundScope.launch { viewModel.uiState.collect() }

            // A cold start: the tap arrives before anything has been observed.
            viewModel.openStationChat(StationId("sst"))
            advanceUntilIdle()
            assertEquals(MainDestination.Chat, viewModel.uiState.value.destination)
            assertNull(viewModel.uiState.value.otherSelectedStation)

            viewModel.openStationChat(StationId("dfm"))
            advanceUntilIdle()
            viewModel.selectStation(StationId("afm"))
            advanceUntilIdle()
            assertEquals("afm", viewModel.uiState.value.selectedStation?.id?.value)
            assertNull(viewModel.uiState.value.otherSelectedStation)
        }

    @Test
    fun `a station chosen outside the screens takes Chat with it after a mention`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val stations = BootstrapStationRepository().apply { selectStation(sst) }
        val viewModel = MainViewModel(
            stations,
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            FakeAuthRepository(),
            FakeChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        // A mention for the station already selected, then a launcher shortcut for another.
        viewModel.openStationChat(sst)
        advanceUntilIdle()
        stations.selectStation(StationId("dfm"))
        advanceUntilIdle()
        assertEquals("dfm", viewModel.uiState.value.selectedStation?.id?.value)
        assertNull(viewModel.uiState.value.otherSelectedStation)

        // A mention for another station, then a station chosen in the car or by a shortcut.
        viewModel.openStationChat(sst)
        advanceUntilIdle()
        assertEquals("sst", viewModel.uiState.value.selectedStation?.id?.value)
        stations.selectStation(StationId("afm"))
        advanceUntilIdle()
        assertEquals("afm", viewModel.uiState.value.selectedStation?.id?.value)
        assertNull(viewModel.uiState.value.otherSelectedStation)
    }

    @Test
    fun `request activity loads when the station or the sign-in changes while More is shown`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val dfm = StationId("dfm")
        val stations = BootstrapStationRepository().apply { selectStation(sst) }
        val auth = FakeAuthRepository().apply { emit(AuthState(dfm, AuthStatus.SignedIn, "Listener")) }
        val activity = FakeListenerActivityRepository()
        val viewModel = MainViewModel(
            stations,
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            activity,
            enabledSafetyRepository(),
        )
        viewModel.selectDestination(MainDestination.More)
        advanceUntilIdle()
        assertEquals(emptyList<StationId>(), activity.refreshedStations)

        // The session is restored after More was opened.
        auth.emit(AuthState(sst, AuthStatus.SignedIn, "Listener"))
        advanceUntilIdle()
        assertEquals(listOf(sst), activity.refreshedStations)

        // A shortcut or the widget changes the station while More stays up.
        stations.selectStation(dfm)
        advanceUntilIdle()
        assertEquals(listOf(sst, dfm), activity.refreshedStations)
    }

    @Test
    fun `sign-out and an expired session drop the signed-in profile form and member favorites`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val stations = BootstrapStationRepository().apply { selectStation(sst) }
        val auth = FakeAuthRepository().apply { emit(AuthState(sst, AuthStatus.SignedIn, "Listener")) }
        val extras = NetworkStationExtrasRepository(SignedInExtrasRemote())
        val viewModel = MainViewModel(
            stations,
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            UnavailableListenerActivityRepository(),
            enabledSafetyRepository(),
            extras = extras,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        val ends = listOf<Triple<() -> Unit, ProfileEditStatus, MemberFavoritesStatus>>(
            Triple({ viewModel.signOut(sst) }, ProfileEditStatus.Closed, MemberFavoritesStatus.Closed),
            // The station ended this one, so what was open says why it is gone.
            Triple(
                { auth.emit(AuthState(sst, AuthStatus.Expired, errorMessage = "Expired")) },
                ProfileEditStatus.SignInRequired,
                MemberFavoritesStatus.SignInRequired,
            ),
        )
        ends.forEach { (end, profileStatus, favoritesStatus) ->
            auth.emit(AuthState(sst, AuthStatus.SignedIn, "Listener"))
            extras.openProfileEditor(sst)
            extras.updateProfileDraft(sst, SignedInExtrasRemote.PROFILE.copy(realName = "Unsaved"))
            extras.openMemberFavorites(sst, "Friend", "7")
            advanceUntilIdle()
            assertEquals("Unsaved", viewModel.uiState.value.extras?.profileEdit?.draft?.realName)

            end()
            advanceUntilIdle()

            val shown = viewModel.uiState.value.extras
            assertEquals(profileStatus, shown?.profileEdit?.status)
            assertEquals(null, shown?.profileEdit?.form)
            assertEquals(null, shown?.profileEdit?.draft)
            assertEquals(favoritesStatus, shown?.memberFavorites?.status)
        }
    }

    private class SignedInExtrasRemote : ExtrasRemoteDataSource {
        override suspend fun profileEditForm(stationId: StationId) =
            ProfileEditForm("/form", emptyList(), PROFILE, emptyList())
        override suspend fun memberFavorites(stationId: StationId, memberNumber: String, page: Int) =
            FavoriteTracksPage(emptyList(), null, null)
        override suspend fun saveProfile(stationId: StationId, form: ProfileEditForm, edited: EditableProfile) = form
        override suspend fun profile(stationId: StationId, username: String) = error("not used")
        override suspend fun history(stationId: StationId, date: LocalDate, startHour: Int) = error("not used")
        override suspend fun news(stationId: StationId) = error("not used")
        override suspend fun recentlyAdded(stationId: StationId) = error("not used")
        override suspend fun albumReviews(stationId: StationId, albumId: String) = error("not used")
        override suspend fun onlineNow(stationId: StationId) = error("not used")
        override suspend fun members(stationId: StationId, query: String, sort: MemberListSort, start: Int) =
            error("not used")
        override suspend fun calendar(stationId: StationId) = error("not used")

        companion object {
            val PROFILE = EditableProfile()
        }
    }

    private class FakeExtrasRepository(
        private val state: StationExtrasState,
    ) : StationExtrasRepository by UnavailableStationExtrasRepository {
        var historyCloses = 0
        var memberCloses = 0

        override fun observeExtras(stationId: StationId): Flow<StationExtrasState> =
            flowOf(if (stationId == state.stationId) state else StationExtrasState(stationId))

        override suspend fun closeHistory(stationId: StationId) {
            historyCloses++
        }

        override suspend fun closeMembers(stationId: StationId) {
            memberCloses++
        }
    }

    private class FakeNowPlayingDetails(private val current: NowPlayingState?) : NowPlayingDetailsRepository {
        val requests = mutableListOf<StationId>()

        override suspend fun fetchNowPlaying(stationId: StationId): NowPlayingState? {
            requests += stationId
            return current
        }
    }

    private fun enabledSafetyRepository() = InMemoryCommunitySafetyRepository(
        CommunitySafetyState(
            ageGateStatus = AgeGateStatus.Adult,
            acceptedTermsVersion = CURRENT_COMMUNITY_TERMS_VERSION,
            communityContentVisible = true,
        ),
    )

    @Test
    fun `a successful sign-in clears the earlier favorites sign-in error`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val favorites = FakeFavoriteTracksRepository(
            FavoriteTracksState(stationId, FavoriteTracksLoadStatus.Error),
        )
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            FakeAuthRepository(),
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            FakeListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.signIn(stationId, "Listener", "secret", "1234")
        advanceUntilIdle()

        assertEquals(listOf(stationId), favorites.clearedStations)
        assertEquals(FavoriteTracksLoadStatus.Idle, favorites.observeFavorites(stationId).first().status)
    }

    @Test
    fun `sign-in and sign-out forget earlier chat send outcomes and a refused sign-in does not`() = runTest(dispatcher) {
        val stationId = StationId("sst")
        val auth = FakeAuthRepository()
        val chat = FakeChatRepository()
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            chat,
            UnavailableSongRequestRepository(),
            FakeFavoriteTracksRepository(FavoriteTracksState(stationId)),
            FakeListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        advanceUntilIdle()

        viewModel.signIn(stationId, "Listener", "secret", "1234")
        advanceUntilIdle()
        viewModel.signOut(stationId)
        advanceUntilIdle()
        assertEquals(listOf(stationId to true, stationId to false), chat.clearedSendStates)

        chat.clearedSendStates.clear()
        auth.refusesSignIn = true
        viewModel.signIn(stationId, "Listener", "wrong", "1234")
        advanceUntilIdle()
        assertTrue(chat.clearedSendStates.isEmpty())
    }

    @Test
    fun `favorites load for a station selected from outside the app and after sign-in`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val afm = StationId("afm")
        val stations = BootstrapStationRepository()
        val auth = FakeAuthRepository().apply { emit(AuthState(afm, AuthStatus.SignedIn, displayName = "Listener")) }
        val favorites = FakeFavoriteTracksRepository(FavoriteTracksState(sst))
        val viewModel = MainViewModel(
            stations,
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            FakeListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        viewModel.selectDestination(MainDestination.Favorites)
        advanceUntilIdle()
        // Signed out: nothing is read, so no sign-in error is left behind.
        assertEquals(emptyList<StationId>(), favorites.refreshedStations)

        // As a launcher or car selection does, without going through the tab.
        stations.selectStation(afm)
        advanceUntilIdle()
        assertEquals(listOf(afm), favorites.refreshedStations)

        stations.selectStation(sst)
        auth.emit(AuthState(sst, AuthStatus.SignedIn, displayName = "Listener"))
        advanceUntilIdle()
        assertEquals(listOf(afm, sst), favorites.refreshedStations)
    }

    @Test
    fun `adding the playing track to favorites marks the lists to be read again`() = runTest(dispatcher) {
        val sst = StationId("sst")
        val auth = FakeAuthRepository().apply { emit(AuthState(sst, AuthStatus.SignedIn, displayName = "Listener")) }
        val favorites = FakeFavoriteTracksRepository(FavoriteTracksState(sst, FavoriteTracksLoadStatus.Ready))
        val nowPlaying = FakeNowPlayingRepository().apply {
            state.value = NowPlayingState(sst, "Composer - Opening", track = "Opening")
        }
        val trackActions = object : TrackActionsRepository by UnavailableTrackActionsRepository {
            val state = MutableStateFlow(TrackActionsState(sst))

            override fun observeTrackActions(stationId: StationId) = state

            override suspend fun addCurrentTrackToFavorites(
                stationId: StationId,
                trackTitle: String,
                artist: String?,
                albumId: String?,
            ) {
                state.value = TrackActionsState(sst, FavoriteActionState(FavoriteActionStatus.Added, trackTitle))
            }
        }
        val viewModel = MainViewModel(
            BootstrapStationRepository(),
            FakePlaybackController(),
            nowPlaying,
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            favorites,
            FakeListenerActivityRepository(),
            enabledSafetyRepository(),
            trackActions = trackActions,
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        viewModel.addCurrentTrackToFavorites()
        advanceUntilIdle()

        assertEquals(listOf(sst), favorites.invalidatedStations)
    }

    @Test
    fun `a slow station does not delay restoring the others`() = runTest(dispatcher) {
        val slow = CompletableDeferred<Unit>()
        val auth = FakeAuthRepository()
        val stations = BootstrapStationRepository()
        auth.pendingRestores[stations.observeStations().first().first().id] = slow
        val viewModel = MainViewModel(
            stations,
            FakePlaybackController(),
            FakeNowPlayingRepository(),
            FakeQueueRepository(),
            auth,
            UnavailableChatRepository(),
            UnavailableSongRequestRepository(),
            UnavailableFavoriteTracksRepository(),
            FakeListenerActivityRepository(),
            enabledSafetyRepository(),
        )
        backgroundScope.launch { viewModel.uiState.collect() }
        advanceUntilIdle()

        assertEquals(stations.observeStations().first().map { it.id }, auth.restoredStations)
        slow.complete(Unit)
    }

    private class FakeNowPlayingRepository : NowPlayingRepository {
        val state = MutableStateFlow(NowPlayingState())

        override fun observeNowPlaying() = state
    }

    private class FakeAuthRepository : AuthRepository {
        private val states = mutableMapOf<StationId, MutableStateFlow<AuthState>>()
        val restoredStations = mutableListOf<StationId>()
        val refreshedStations = mutableListOf<StationId>()
        val signedInStations = mutableListOf<StationId>()
        val signedOutStations = mutableListOf<StationId>()
        val pendingRestores = mutableMapOf<StationId, CompletableDeferred<Unit>>()
        var refusesSignIn = false

        override fun observeAuth(stationId: StationId): Flow<AuthState> = state(stationId)

        override suspend fun restoreSession(stationId: StationId) {
            restoredStations += stationId
            pendingRestores[stationId]?.await()
        }

        override suspend fun refreshChallenge(stationId: StationId) {
            refreshedStations += stationId
        }

        override suspend fun signIn(
            stationId: StationId,
            username: String,
            password: String,
            securityCode: String,
        ) {
            signedInStations += stationId
            if (refusesSignIn) return
            state(stationId).value = AuthState(stationId, AuthStatus.SignedIn, displayName = username)
        }

        override suspend fun signOut(stationId: StationId) {
            signedOutStations += stationId
            state(stationId).value = AuthState(stationId)
        }

        fun emit(auth: AuthState) {
            state(auth.stationId).value = auth
        }

        private fun state(stationId: StationId) = states.getOrPut(stationId) {
            MutableStateFlow(AuthState(stationId))
        }
    }

    private class FakePlaybackController : PlaybackController {
        override val state: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState())
        var selectedStation: Station? = null
        var playCalls = 0
        var pauseCalls = 0
        var stopCalls = 0
        val sleepTimerDurations = mutableListOf<Long>()
        var cancelSleepTimerCalls = 0
        val selectedStations = mutableListOf<StationId>()
        var nowPlaying = NowPlayingState()

        override fun selectStation(station: Station) {
            selectedStation = station
            selectedStations += station.id
        }

        override fun updateNowPlaying(nowPlaying: NowPlayingState) {
            this.nowPlaying = nowPlaying
        }

        override fun play() {
            playCalls++
        }

        override fun pause() {
            pauseCalls++
        }

        override fun stop() {
            stopCalls++
        }

        override fun setSleepTimer(durationMillis: Long) {
            sleepTimerDurations += durationMillis
        }

        override fun cancelSleepTimer() {
            cancelSleepTimerCalls++
        }
    }

    private class FakeQueueRepository : QueueRepository {
        var refreshedStation: StationId? = null
        var observedStation: StationId? = null
        var activeObservations = 0
        private val states = mutableMapOf<StationId, MutableStateFlow<QueueState>>()

        override fun observeQueue(stationId: StationId): Flow<QueueState> {
            observedStation = stationId
            return flow {
                activeObservations++
                try {
                    state(stationId).collect { emit(it) }
                } finally {
                    activeObservations--
                }
            }
        }

        override suspend fun refresh(stationId: StationId) {
            refreshedStation = stationId
        }

        override suspend fun currentQueue(stationId: StationId): QueueState = state(stationId).value

        fun emit(queue: QueueState) {
            state(queue.stationId).value = queue
        }

        private fun state(stationId: StationId) = states.getOrPut(stationId) {
            MutableStateFlow(QueueState(stationId))
        }
    }

    private class FakeFavoriteTracksRepository(initial: FavoriteTracksState) : FavoriteTracksRepository {
        private val state = MutableStateFlow(initial)
        val clearedStations = mutableListOf<StationId>()
        val refreshedStations = mutableListOf<StationId>()
        val invalidatedStations = mutableListOf<StationId>()
        override fun observeFavorites(stationId: StationId): Flow<FavoriteTracksState> = state
        override suspend fun refresh(stationId: StationId) {
            refreshedStations += stationId
        }
        override suspend fun loadMore(stationId: StationId) = Unit
        override suspend fun setRequestableOnly(stationId: StationId, requestableOnly: Boolean) = Unit
        override suspend fun refreshRanked(stationId: StationId) = Unit
        override suspend fun loadMoreRanked(stationId: StationId) = Unit
        override suspend fun changeFavorite(
            stationId: StationId,
            songId: String,
            change: com.codeframe78.twentyfourseven.player.domain.FavoriteChange,
        ) = Unit
        override suspend fun changeRankedFavorite(
            stationId: StationId,
            track: FavoriteTrack,
            change: com.codeframe78.twentyfourseven.player.domain.FavoriteChange,
        ) = Unit
        override suspend fun invalidate(stationId: StationId) {
            invalidatedStations += stationId
        }
        override suspend fun clear(stationId: StationId) {
            clearedStations += stationId
            state.value = FavoriteTracksState(stationId)
        }
    }

    private class RecordingSongRequestRepository : SongRequestRepository {
        private val states = mutableMapOf<StationId, MutableStateFlow<SongRequestState>>()
        var confirmedStation: StationId? = null
        var confirmedContext: RequestConfirmationContext? = null
        var confirmedMessage: String? = null

        override fun observeRequests(stationId: StationId): Flow<SongRequestState> =
            states.getOrPut(stationId) { MutableStateFlow(SongRequestState(stationId)) }

        override suspend fun search(stationId: StationId, query: String, field: RequestSearchField) = Unit
        override suspend fun loadMoreResults(stationId: StationId) = Unit
        override suspend fun suggest(stationId: StationId, mode: RequestSuggestionMode) = Unit
        val openedTargets = mutableListOf<RequestSearchTarget>()

        override suspend fun openSearchResult(stationId: StationId, target: RequestSearchTarget) {
            openedTargets += target
        }

        override suspend fun prepareRequest(stationId: StationId, songId: String, accountDisplayName: String) = Unit
        override suspend fun prepareRequest(stationId: StationId, track: RequestableTrack, accountDisplayName: String) = Unit
        override suspend fun cancelRequest(stationId: StationId) = Unit
        override suspend fun clear(stationId: StationId) = Unit

        override suspend fun confirmRequest(
            stationId: StationId,
            context: RequestConfirmationContext,
            message: String,
        ) {
            confirmedStation = stationId
            confirmedContext = context
            confirmedMessage = message
        }
    }

    private class FakeListenerActivityRepository : ListenerActivityRepository {
        private val states = mutableMapOf<StationId, MutableStateFlow<ListenerActivityState>>()
        var observedStation: StationId? = null
        var activeObservations = 0
        val refreshedStations = mutableListOf<StationId>()
        val clearedStations = mutableListOf<StationId>()

        override fun observeActivity(stationId: StationId): Flow<ListenerActivityState> {
            observedStation = stationId
            return flow {
                activeObservations++
                try {
                    state(stationId).collect { emit(it) }
                } finally {
                    activeObservations--
                }
            }
        }

        override suspend fun refresh(stationId: StationId) {
            refreshedStations += stationId
        }

        override suspend fun clear(stationId: StationId) {
            clearedStations += stationId
            state(stationId).value = ListenerActivityState(stationId)
        }

        fun emit(activity: ListenerActivityState) {
            state(activity.stationId).value = activity
        }

        private fun state(stationId: StationId) = states.getOrPut(stationId) {
            MutableStateFlow(ListenerActivityState(stationId))
        }
    }

    private class FakeChatRepository : ChatRepository {
        var observedStation: StationId? = null
        var activeObservations = 0
        var refreshedStation: StationId? = null
        var sentStation: StationId? = null
        var sentMessage: String? = null
        private val states = mutableMapOf<StationId, MutableStateFlow<ChatState>>()

        override fun observeChat(stationId: StationId): Flow<ChatState> {
            observedStation = stationId
            return flow {
                activeObservations++
                try {
                    state(stationId).collect { emit(it) }
                } finally {
                    activeObservations--
                }
            }
        }

        override fun observeCachedChat(stationId: StationId): Flow<ChatState> = state(stationId)

        override suspend fun refresh(stationId: StationId) {
            refreshedStation = stationId
        }

        override suspend fun sendMessage(stationId: StationId, message: String) {
            sentStation = stationId
            sentMessage = message
        }

        override suspend fun loadEmoticons(stationId: StationId) {
            emoticonsStation = stationId
        }

        val clearedSendStates = mutableListOf<Pair<StationId, Boolean>>()

        override fun clearSendState(stationId: StationId, keepUnconfirmed: Boolean) {
            clearedSendStates += stationId to keepUnconfirmed
        }

        var emoticonsStation: StationId? = null

        fun emit(chat: ChatState) {
            state(chat.stationId).value = chat
        }

        private fun state(stationId: StationId) = states.getOrPut(stationId) {
            MutableStateFlow(ChatState(stationId))
        }
    }

    private class FakeCommunityNotificationRepository : CommunityNotificationRepository {
        private val settings = MutableStateFlow(CommunityNotificationState())
        val snapshots = mutableListOf<ChatMentionSnapshot>()

        override fun observeSettings(): Flow<CommunityNotificationState> = settings

        override suspend fun setChatMentionsEnabled(stationId: StationId, enabled: Boolean) {
            settings.value = CommunityNotificationState(
                if (enabled) setOf(stationId) else emptySet(),
            )
        }

        override fun processChatSnapshot(snapshot: ChatMentionSnapshot) {
            snapshots += snapshot
        }
    }
}
