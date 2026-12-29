package com.codeframe78.twentyfourseven.player.ui

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.codeframe78.twentyfourseven.player.domain.normalizedCommunityIdentity
import com.codeframe78.twentyfourseven.player.domain.OnlineMember
import com.codeframe78.twentyfourseven.player.domain.MembersState
import com.codeframe78.twentyfourseven.player.domain.AlbumReviewsState
import com.codeframe78.twentyfourseven.player.domain.Station
import com.codeframe78.twentyfourseven.player.domain.StationCapabilities
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.StationRepository
import com.codeframe78.twentyfourseven.player.domain.PlaybackController
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingRepository
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.QueueRepository
import com.codeframe78.twentyfourseven.player.domain.QueueState
import com.codeframe78.twentyfourseven.player.domain.AuthRepository
import com.codeframe78.twentyfourseven.player.domain.AuthState
import com.codeframe78.twentyfourseven.player.domain.AuthStatus
import com.codeframe78.twentyfourseven.player.domain.ChatRepository
import com.codeframe78.twentyfourseven.player.domain.ChatLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ChatMentionSnapshot
import com.codeframe78.twentyfourseven.player.domain.ChatState
import com.codeframe78.twentyfourseven.player.domain.SentChatMessage
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.CommunityNotificationState
import com.codeframe78.twentyfourseven.player.domain.UnavailableCommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.domain.RequestSearchField
import com.codeframe78.twentyfourseven.player.domain.RequestSearchTarget
import com.codeframe78.twentyfourseven.player.domain.RequestSuggestionMode
import com.codeframe78.twentyfourseven.player.domain.SongRequestRepository
import com.codeframe78.twentyfourseven.player.domain.SongRequestState
import com.codeframe78.twentyfourseven.player.domain.FavoriteTrack
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksLoadStatus
import com.codeframe78.twentyfourseven.player.domain.EditableProfile
import com.codeframe78.twentyfourseven.player.domain.FavoriteChange
import com.codeframe78.twentyfourseven.player.domain.FavoriteActionStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteChangeStatus
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksRepository
import com.codeframe78.twentyfourseven.player.domain.MemberListSort
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksState
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailability
import com.codeframe78.twentyfourseven.player.domain.TrackRequestAvailabilityResolver
import com.codeframe78.twentyfourseven.player.domain.TrackRequestCandidate
import com.codeframe78.twentyfourseven.player.domain.TrackRequestStatus
import com.codeframe78.twentyfourseven.player.domain.RequestConfirmationContext
import com.codeframe78.twentyfourseven.player.domain.RequestTransactionBlock
import com.codeframe78.twentyfourseven.player.domain.LocalStationPreferences
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityLoadStatus
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityRepository
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityState
import com.codeframe78.twentyfourseven.player.domain.AbuseReportState
import com.codeframe78.twentyfourseven.player.domain.AbuseReportSubmission
import com.codeframe78.twentyfourseven.player.domain.AbuseReportTarget
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyRepository
import com.codeframe78.twentyfourseven.player.domain.CommunitySafetyState
import com.codeframe78.twentyfourseven.player.domain.TrackActionsRepository
import com.codeframe78.twentyfourseven.player.domain.TrackActionsState
import com.codeframe78.twentyfourseven.player.domain.UnavailableTrackActionsRepository
import com.codeframe78.twentyfourseven.player.domain.PrivateMessageFolder
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesRepository
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesState
import com.codeframe78.twentyfourseven.player.domain.UnavailablePrivateMessagesRepository
import com.codeframe78.twentyfourseven.player.domain.MemberFavoritesState
import com.codeframe78.twentyfourseven.player.domain.MemberProfileState
import com.codeframe78.twentyfourseven.player.domain.StationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.StationExtrasState
import com.codeframe78.twentyfourseven.player.domain.UnavailableStationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.currentPlayedHistoryBlock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val FAVORITES_MAY_HAVE_CHANGED =
    setOf(FavoriteActionStatus.Added, FavoriteActionStatus.AlreadyFavorite, FavoriteActionStatus.Unconfirmed)

enum class MainDestination { Player, Favorites, Chat, Queue, More }

/** The album whose page is open over the current screen, with what the tapped item already knew about it. */
data class AlbumBrowserState(
    val stationId: StationId,
    val albumId: String,
    val title: String? = null,
    val artworkUrl: String? = null,
)

data class MainUiState(
    val stations: List<Station> = emptyList(),
    val selectedStation: Station? = null,
    val playback: PlaybackState = PlaybackState(),
    val nowPlaying: NowPlayingState = NowPlayingState(),
    val queue: QueueState? = null,
    val auth: AuthState? = null,
    val accounts: List<StationAccountUiState> = emptyList(),
    val chat: ChatState? = null,
    /** The unsent chat text for the selected station. */
    val chatDraft: String = "",
    val requests: SongRequestState? = null,
    val favorites: FavoriteTracksState? = null,
    val listenerActivity: ListenerActivityState? = null,
    val communitySafety: CommunitySafetyState = CommunitySafetyState(),
    val abuseReport: AbuseReportState = AbuseReportState(),
    val communityNotifications: CommunityNotificationState = CommunityNotificationState(),
    val stationPreferences: LocalStationPreferences = LocalStationPreferences(),
    val diagnosticTransitions: List<DiagnosticTransition> = emptyList(),
    val destination: MainDestination = MainDestination.Player,
    val trackActions: TrackActionsState? = null,
    val privateMessages: PrivateMessagesState? = null,
    val extras: StationExtrasState? = null,
    val album: AlbumBrowserState? = null,
    /**
     * Set only while Chat shows a station other than the selected one, after a mention tap. [selectedStation] is then
     * the station whose chat is shown, and this is the station that playback still follows.
     */
    val otherSelectedStation: Station? = null,
    /** Counts mention taps, so screens the UI holds itself can close for each one. */
    val chatOpenRequest: Int = 0,
)

data class StationAccountUiState(
    val station: Station,
    val auth: AuthState,
)

@OptIn(ExperimentalCoroutinesApi::class)
class MainViewModel(
    private val stations: StationRepository,
    private val playback: PlaybackController,
    private val nowPlaying: NowPlayingRepository,
    private val queue: QueueRepository,
    private val auth: AuthRepository,
    private val chat: ChatRepository,
    private val requests: SongRequestRepository,
    private val favorites: FavoriteTracksRepository,
    private val listenerActivity: ListenerActivityRepository,
    private val communitySafety: CommunitySafetyRepository,
    private val communityNotifications: CommunityNotificationRepository = UnavailableCommunityNotificationRepository,
    private val trackActions: TrackActionsRepository = UnavailableTrackActionsRepository,
    private val privateMessages: PrivateMessagesRepository = UnavailablePrivateMessagesRepository,
    private val extras: StationExtrasRepository = UnavailableStationExtrasRepository,
    private val nowPlayingDetails: NowPlayingDetailsRepository? = null,
    private val elapsedRealtimeMillis: () -> Long = { android.os.SystemClock.elapsedRealtime() },
    private val savedState: SavedStateHandle = SavedStateHandle(),
) : ViewModel() {
    /** Unsent chat text per station, kept across screens and recreation. */
    private val chatDrafts = MutableStateFlow(
        savedState.keys()
            .filter { it.startsWith(CHAT_DRAFT_KEY_PREFIX) }
            .associate { StationId(it.removePrefix(CHAT_DRAFT_KEY_PREFIX)) to savedState.get<String>(it).orEmpty() },
    )
    private val clearedSends = mutableMapOf<StationId, Int>()

    private val observedSessionStations = mutableSetOf<StationId>()
    private val destination = MutableStateFlow(MainDestination.Player)
    private val albumBrowser = MutableStateFlow<AlbumBrowserState?>(null)

    /** The station whose chat a mention tap opened; null when Chat follows the selected station. */
    private val chatStationOverride = MutableStateFlow<StationId?>(null)
    private val chatOpenRequests = MutableStateFlow(0)

    /** The station the screens are about. It differs from the selected, playing station only on a mention's chat. */
    private val shownStation: Flow<Station> = combine(
        stations.observeSelectedStation(),
        chatStationOverride,
    ) { selected, chatStationId -> stationFor(chatStationId) ?: selected }
        .distinctUntilChanged()

    /**
     * [shownStation] read once, for an action. It does not suspend between the two sources as the combined flow
     * would, so actions taken one after another still happen in that order.
     */
    private suspend fun currentShownStation(): Station =
        stationFor(chatStationOverride.value) ?: stations.observeSelectedStation().first()

    private fun stationFor(id: StationId?): Station? =
        id?.let { wanted -> stations.availableStations().firstOrNull { it.id == wanted } }

    @Volatile
    private var latestOnAir: NowPlayingState? = null

    /**
     * What the selected station is playing while this device is not playing it, so the Player is never blank. It is
     * read only while the screen is being shown, about once per track, and is never published to the media session.
     */
    private val onAirPreview: Flow<NowPlayingState?> = combine(
        stations.observeSelectedStation().map { it.id }.distinctUntilChanged(),
        playback.state.map { it.status.showsOnAirPreview }.distinctUntilChanged(),
    ) { stationId, wanted -> stationId to wanted }
        .transformLatest { (stationId, wanted) ->
            val details = nowPlayingDetails ?: return@transformLatest
            if (!wanted) {
                // Once playback has had time to report its own track, the last reading is too old to fall back on.
                delay(ON_AIR_STALE_AFTER_MILLIS)
                latestOnAir = null
                emit(null)
                return@transformLatest
            }
            while (true) {
                val current = try {
                    details.fetchNowPlaying(stationId)
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Exception) {
                    null
                }
                if (current != null) {
                    latestOnAir = current
                    emit(current)
                }
                delay(onAirRefreshDelayMillis(current, elapsedRealtimeMillis()))
            }
        }
        .onStart { emit(null) }

    private val screenContent = combine(destination, albumBrowser, onAirPreview, ::ScreenContent)
    private val diagnosticTransitions = MutableStateFlow<List<DiagnosticTransition>>(emptyList())
    private val playbackContent = combine(
        playback.state,
        diagnosticTransitions,
        ::PlaybackContent,
    )

    private val stationSelection = combine(
        stations.observeStations(),
        stations.observeSelectedStation(),
        stations.observeStationPreferences(),
        chatStationOverride,
        chatOpenRequests,
    ) { all, selected, preferences, chatStationId, chatOpenRequest ->
        StationSelectionContent(all, selected, preferences, stationFor(chatStationId) ?: selected, chatOpenRequest)
    }

    private val selectedQueue = combine(
        shownStation,
        destination,
    ) { station, selectedDestination -> station to selectedDestination }
        .flatMapLatest { (station, selectedDestination) ->
            if (selectedDestination in setOf(MainDestination.Queue, MainDestination.Favorites, MainDestination.More)) {
                queue.observeQueue(station.id)
            } else {
                flowOf(QueueState(station.id))
            }
        }

    private val accounts = stations.observeStations()
        .flatMapLatest { all ->
            if (all.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(all.map { station -> auth.observeAuth(station.id) }) { states ->
                    all.mapIndexed { index, station -> StationAccountUiState(station, states[index]) }
                }
            }
        }

    private val selectedAuth = combine(
        shownStation,
        accounts,
    ) { selected, accountStates ->
        accountStates.firstOrNull { it.station.id == selected.id }?.auth ?: AuthState(selected.id)
    }

    private val authContent = combine(selectedAuth, accounts, ::AuthContent)

    private val selectedListenerActivity = combine(
        shownStation,
        destination,
    ) { station, selectedDestination -> station to selectedDestination }
        .flatMapLatest { (station, selectedDestination) ->
            if (selectedDestination == MainDestination.More && station.capabilities.supportsListenerActivity) {
                listenerActivity.observeActivity(station.id)
            } else {
                flowOf(ListenerActivityState(station.id))
            }
        }

    private val accountContent = combine(authContent, selectedListenerActivity, ::AccountContent)

    private val safetyState = communitySafety.observeSafety()

    private val selectedChat = combine(
        shownStation,
        destination,
        safetyState,
        selectedAuth,
    ) { station, selectedDestination, safety, authState ->
        SelectedChatContext(station, selectedDestination, safety, authState)
    }
        .flatMapLatest { (station, selectedDestination, safety, authState) ->
            if (selectedDestination == MainDestination.Chat && safety.canViewCommunityContent) {
                chat.observeChat(station.id).map { state ->
                    clearSentDraft(station.id, state.lastSent)
                    val filtered = state.copy(
                        messages = state.messages.filterNot { message ->
                            safety.isBlocked(station.id, message.authorDisplayName)
                        },
                    )
                    val displayName = authState.displayName
                    if (
                        filtered.status == ChatLoadStatus.Ready &&
                        authState.status == AuthStatus.SignedIn &&
                        !displayName.isNullOrBlank()
                    ) {
                        communityNotifications.processChatSnapshot(
                            ChatMentionSnapshot(
                                stationId = station.id,
                                stationName = station.name,
                                signedInDisplayName = displayName,
                                messages = state.messages,
                                blockedAuthorDisplayNames = safety.blockedUsers
                                    .asSequence()
                                    .filter { it.stationId == station.id }
                                    .map { it.displayName }
                                    .toSet(),
                            ),
                        )
                    }
                    filtered
                }
            } else {
                flowOf(ChatState(station.id))
            }
        }

    private val selectedChatWithDraft = combine(selectedChat, chatDrafts) { state, drafts ->
        SelectedChat(state, drafts[state.stationId].orEmpty())
    }

    private val selectedRequests = shownStation
        .flatMapLatest { station -> requests.observeRequests(station.id) }

    private val selectedFavorites = combine(
        shownStation,
        destination,
    ) { station, selectedDestination -> station to selectedDestination }
        .flatMapLatest { (station, selectedDestination) ->
            if (selectedDestination == MainDestination.Favorites) {
                favorites.observeFavorites(station.id)
            } else {
                flowOf(FavoriteTracksState(station.id))
            }
        }

    private val resolvedFavorites = combine(
        selectedFavorites,
        selectedQueue,
        selectedRequests,
    ) { favoriteState, queueState, requestState ->
        ResolvedFavoritesContent(
            favorites = favoriteState.resolveAvailability(
                favoriteState.stationId,
                queueState,
                requestState.transactionBlocks,
            ),
            queue = queueState,
        )
    }

    private val requestContent = combine(
        selectedRequests,
        resolvedFavorites,
    ) { requestState, favoriteContent ->
        RequestContent(
            requests = requestState,
            favorites = favoriteContent.favorites,
            queue = favoriteContent.queue,
        )
    }

    private val selectedTrackActions = shownStation
        .flatMapLatest { station -> trackActions.observeTrackActions(station.id) }

    private val selectedPrivateMessages = shownStation
        .flatMapLatest { station -> privateMessages.observeMessages(station.id) }

    private val selectedExtras = shownStation
        .flatMapLatest { station -> extras.observeExtras(station.id) }

    private val listenerActions =
        combine(selectedTrackActions, selectedPrivateMessages, selectedExtras, ::ListenerActionsContent)

    private val stationContent = combine(
        nowPlaying.observeNowPlaying(),
        accountContent,
        selectedChatWithDraft,
        requestContent,
        listenerActions,
    ) { nowPlayingState, accountState, chatState, requestsState, listenerActionsState ->
        StationContent(
            nowPlaying = nowPlayingState,
            queue = requestsState.queue,
            account = accountState,
            chat = chatState,
            requestContent = requestsState,
            trackActions = listenerActionsState.trackActions,
            privateMessages = listenerActionsState.privateMessages,
            extras = listenerActionsState.extras,
        )
    }

    private val safetyContent = combine(
        safetyState,
        communitySafety.observeReport(),
        communityNotifications.observeSettings(),
        ::SafetyContent,
    )

    val uiState: StateFlow<MainUiState> = combine(
        stationSelection,
        playbackContent,
        stationContent,
        screenContent,
        safetyContent,
    ) { selection, playbackContent, content, screen, safety ->
        val selected = selection.shown
        val playing = selection.selected
        val selectedDestination = screen.destination
        val selectedQueueState = content.queue.takeIf { it.stationId == selected.id }
            ?: QueueState(selected.id)
        val selectedAuthState = content.account.auth.selected.takeIf { it.stationId == selected.id }
        val resolvedRequests = content.requestContent.requests
            .takeIf { it.stationId == selected.id }
            ?.resolveAvailability(
                selected.id,
                selectedQueueState,
                selectedAuthState?.status == AuthStatus.SignedIn,
                content.requestContent.requests.transactionBlocks,
            )
        val resolvedFavorites = content.requestContent.favorites
            .takeIf { it.stationId == selected.id }
        MainUiState(
            stations = selection.all,
            selectedStation = selected,
            playback = playbackContent.state,
            nowPlaying = shownNowPlaying(content.nowPlaying, screen.onAir, playing.id, playbackContent.state.status)
                .withCommunityVisibility(playing.id, safety.safety),
            queue = selectedQueueState.withCommunityVisibility(selected.id, safety.safety),
            auth = selectedAuthState,
            accounts = content.account.auth.accounts,
            chat = content.chat.state.takeIf { it.stationId == selected.id },
            chatDraft = content.chat.draft.takeIf { content.chat.state.stationId == selected.id }.orEmpty(),
            requests = resolvedRequests,
            favorites = resolvedFavorites,
            listenerActivity = content.account.listenerActivity.takeIf { it.stationId == selected.id },
            communitySafety = safety.safety,
            abuseReport = safety.report,
            communityNotifications = safety.notifications,
            stationPreferences = selection.preferences,
            diagnosticTransitions = playbackContent.transitions,
            destination = selectedDestination,
            trackActions = content.trackActions.takeIf { it.stationId == selected.id },
            privateMessages = content.privateMessages.takeIf { it.stationId == selected.id }
                ?.withCommunityVisibility(selected.id, safety.safety),
            extras = content.extras.takeIf { it.stationId == selected.id }
                ?.withCommunityVisibility(selected.id, safety.safety),
            album = screen.album?.takeIf { it.stationId == selected.id },
            otherSelectedStation = playing.takeIf { it.id != selected.id },
            chatOpenRequest = selection.chatOpenRequest,
        )
    }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), MainUiState())

    init {
        viewModelScope.launch {
            nowPlaying.observeNowPlaying()
                .distinctUntilChanged()
                .collect(playback::updateNowPlaying)
        }
        viewModelScope.launch {
            playback.state
                .map { state ->
                    DiagnosticTransition(
                        playbackStatus = state.status,
                        networkAvailable = state.networkAvailable,
                        audioOutputKind = state.audioOutput.kind,
                    )
                }
                .distinctUntilChanged()
                .collect { transition ->
                    diagnosticTransitions.value = (diagnosticTransitions.value + transition).takeLast(5)
                }
        }
        viewModelScope.launch {
            stations.observeSelectedStation().collect(playback::selectStation)
        }
        viewModelScope.launch {
            // A station chosen anywhere, a launcher shortcut or the car included, ends a mention's chat.
            stations.observeSelectedStation()
                .map { it.id }
                .distinctUntilChanged()
                .drop(1)
                .collect { chatStationOverride.value = null }
        }
        viewModelScope.launch {
            // A sign-in, a restored session, or a station switch is a moment to learn the unread count.
            selectedAuth
                .map { state -> state.stationId to state.status }
                .distinctUntilChanged()
                .collect { (_, status) -> if (status == AuthStatus.SignedIn) refreshUnreadPrivateMessages() }
        }
        viewModelScope.launch {
            // The Favorites tab loads whenever it shows a signed-in station whose list has not been read, however
            // the station, the tab, or the sign-in came about.
            combine(shownStation, destination, selectedAuth, ::Triple)
                .flatMapLatest { (station, selectedDestination, account) ->
                    val shown = selectedDestination == MainDestination.Favorites &&
                        station.capabilities.supportsFavorites &&
                        account.stationId == station.id && account.status == AuthStatus.SignedIn
                    if (shown) {
                        favorites.observeFavorites(station.id)
                            .map { station.id to (it.status == FavoriteTracksLoadStatus.Idle) }
                    } else {
                        flowOf(station.id to false)
                    }
                }
                .distinctUntilChanged()
                .collect { (stationId, unread) ->
                    if (unread) {
                        launch {
                            if (auth.observeAuth(stationId).first().status == AuthStatus.SignedIn) {
                                favorites.refresh(stationId)
                            }
                        }
                    }
                }
        }
        viewModelScope.launch {
            // Request activity loads whenever More shows a signed-in station, however the station, the tab, or the
            // sign-in came about.
            combine(shownStation, destination, selectedAuth) { station, selectedDestination, account ->
                station.id to (
                    selectedDestination == MainDestination.More &&
                        station.capabilities.supportsListenerActivity &&
                        account.stationId == station.id && account.status == AuthStatus.SignedIn
                    )
            }
                .distinctUntilChanged()
                .collect { (stationId, shown) -> if (shown) launch { refreshListenerActivityIfStale(stationId) } }
        }
        viewModelScope.launch {
            stations.observeStations().collect { all ->
                all.forEach { station ->
                    if (observedSessionStations.add(station.id)) {
                        // Each station is checked on its own, so one slow station does not delay the others.
                        launch { auth.restoreSession(station.id) }
                        launch {
                            auth.observeAuth(station.id)
                                .map { state -> state.status }
                                .distinctUntilChanged()
                                .collect { status ->
                                    if (status == AuthStatus.Expired) {
                                        favorites.clear(station.id)
                                        listenerActivity.clear(station.id)
                                        requests.clear(station.id)
                                        trackActions.clear(station.id)
                                        privateMessages.clear(station.id)
                                        extras.expireSignedInState(station.id)
                                    }
                                }
                        }
                    }
                }
            }
        }
    }

    fun selectStation(id: StationId) = viewModelScope.launch {
        val current = currentShownStation()
        if (current.id != id) requests.cancelRequest(current.id)
        chatStationOverride.value = null
        stations.selectStation(id)
    }

    /**
     * Shows a station's chat, as a mention notification asks, without changing the selected station or its audio.
     * Screens covering Chat are closed. The profile editor and the message composer keep what was typed: they are
     * left as they are, and show again with their own station.
     */
    fun openStationChat(id: StationId) = viewModelScope.launch {
        val target = stationFor(id) ?: return@launch
        val current = currentShownStation()
        // The selected station's chat needs no override; with one, choosing another station would leave Chat behind.
        chatStationOverride.value = target.id.takeIf { it != stations.observeSelectedStation().first().id }
        destination.value = MainDestination.Chat
        chatOpenRequests.update { it + 1 }
        albumBrowser.value = null
        setOf(current.id, target.id).forEach { closeStationScreens(it) }
        refreshUnreadPrivateMessages()
    }

    /** Leaves a mention's chat for the selected station's. */
    fun showSelectedStationChat() {
        chatStationOverride.value = null
    }

    private fun closeStationScreens(stationId: StationId) {
        // Each closes on its own, so one station request still in flight does not hold up the others.
        viewModelScope.launch { requests.cancelRequest(stationId) }
        viewModelScope.launch { extras.closeProfile(stationId) }
        viewModelScope.launch { extras.closeMemberFavorites(stationId) }
        viewModelScope.launch { extras.closeHistory(stationId) }
        viewModelScope.launch { extras.closeMembers(stationId) }
        viewModelScope.launch { extras.closeAlbumReviews(stationId) }
        viewModelScope.launch { trackActions.closeAlbumRating(stationId) }
        viewModelScope.launch { privateMessages.closeMessage(stationId) }
    }

    fun reconcileChatMonitor() = viewModelScope.launch {
        communityNotifications.reconcileForegroundChatMonitor()
    }

    fun useLastStationAtStartup() = viewModelScope.launch { stations.useLastStationAtStartup() }
    fun setStartupStation(id: StationId) = viewModelScope.launch { stations.setStartupStation(id) }
    fun play() = playback.play()
    fun pause() = playback.pause()
    fun stop() = playback.stop()
    fun refreshAudioOutput() = playback.refreshAudioOutput()
    fun setSleepTimer(durationMillis: Long) = playback.setSleepTimer(durationMillis)
    fun cancelSleepTimer() = playback.cancelSleepTimer()
    fun selectDestination(destination: MainDestination) {
        val reselected = this.destination.value == destination
        if (destination != MainDestination.Chat) chatStationOverride.value = null
        this.destination.value = destination
        refreshUnreadPrivateMessages()
        // Arriving on More is handled where it is observed; tapping it again is only seen here.
        if (reselected && destination == MainDestination.More) {
            viewModelScope.launch {
                val station = currentShownStation()
                if (station.capabilities.supportsListenerActivity) refreshListenerActivityIfStale(station.id)
            }
        }
    }

    private suspend fun refreshListenerActivityIfStale(stationId: StationId) {
        if (
            auth.observeAuth(stationId).first().status == AuthStatus.SignedIn &&
            isStale(listenerActivity.observeActivity(stationId).first())
        ) {
            listenerActivity.refresh(stationId)
        }
    }

    /** Request activity is read again on returning to More once it has had time to change. */
    private fun isStale(activity: ListenerActivityState): Boolean = when (activity.status) {
        ListenerActivityLoadStatus.Loading -> false
        ListenerActivityLoadStatus.Idle, ListenerActivityLoadStatus.Error -> true
        ListenerActivityLoadStatus.Ready -> activity.loadedAtElapsedMillis
            ?.let { elapsedRealtimeMillis() - it >= LISTENER_ACTIVITY_MAX_AGE_MILLIS } ?: true
    }

    fun refreshQueue() = viewModelScope.launch {
        queue.refreshWhenAllowed(currentShownStation().id)
    }

    fun refreshAuth(stationId: StationId) = viewModelScope.launch {
        auth.refreshChallenge(stationId)
    }

    fun refreshChat() = viewModelScope.launch {
        if (!communitySafety.observeSafety().first().canViewCommunityContent) return@launch
        chat.refreshFromUser(currentShownStation().id)
    }

    fun refreshFavorites() = viewModelScope.launch {
        favorites.refresh(currentShownStation().id)
    }

    fun refreshListenerActivity() = viewModelScope.launch {
        listenerActivity.refresh(currentShownStation().id)
    }

    fun sendChatMessage(message: String) = viewModelScope.launch {
        if (!communitySafety.observeSafety().first().canContributeCommunityContent) return@launch
        val stationId = currentShownStation().id
        chat.sendMessage(stationId, message)
        clearSentDraft(stationId, chat.observeCachedChat(stationId).first().lastSent)
    }

    fun setChatDraft(stationId: StationId, text: String) {
        val key = CHAT_DRAFT_KEY_PREFIX + stationId.value
        if (text.isEmpty()) savedState.remove<String>(key) else savedState[key] = text
        chatDrafts.update { if (text.isEmpty()) it - stationId else it + (stationId to text) }
    }

    /** Clears the draft the station's chat has shown, once per send, and leaves anything typed since. */
    private fun clearSentDraft(stationId: StationId, sent: SentChatMessage?) {
        if (sent == null || clearedSends.put(stationId, sent.sequence) == sent.sequence) return
        if (chatDrafts.value[stationId]?.trim() == sent.text) setChatDraft(stationId, "")
    }

    fun loadChatEmoticons() = viewModelScope.launch {
        if (!communitySafety.observeSafety().first().canContributeCommunityContent) return@launch
        chat.loadEmoticons(currentShownStation().id)
    }

    fun submitCommunityAgeScreen(year: Int, month: Int, day: Int) = viewModelScope.launch {
        communitySafety.submitAgeScreen(year, month, day)
    }

    fun acceptCommunityTerms() = viewModelScope.launch {
        communitySafety.acceptTerms()
    }

    fun setCommunityContentVisible(visible: Boolean) = viewModelScope.launch {
        communitySafety.setCommunityContentVisible(visible)
    }

    fun acknowledgeMessageActionsHint() = viewModelScope.launch {
        communitySafety.acknowledgeMessageActionsHint()
    }

    fun setChatMentionNotificationsEnabled(stationId: StationId, enabled: Boolean) = viewModelScope.launch {
        communityNotifications.setChatMentionsEnabled(stationId, enabled)
    }

    fun setForegroundChatMentionMonitorEnabled(stationId: StationId, enabled: Boolean) = viewModelScope.launch {
        communityNotifications.setForegroundChatMonitorEnabled(stationId, enabled)
    }

    fun blockCommunityUser(stationId: StationId, displayName: String) = viewModelScope.launch {
        communitySafety.blockUser(stationId, displayName)
    }

    fun unblockCommunityUser(stationId: StationId, displayName: String) = viewModelScope.launch {
        communitySafety.unblockUser(stationId, displayName)
    }

    fun beginAbuseReport(target: AbuseReportTarget) = viewModelScope.launch {
        communitySafety.beginReport(currentShownStation().id, target)
    }

    fun retryAbuseReport() = viewModelScope.launch {
        val current = communitySafety.observeReport().first()
        val stationId = current.stationId ?: return@launch
        val target = current.target ?: return@launch
        communitySafety.beginReport(stationId, target)
    }

    fun submitAbuseReport(submission: AbuseReportSubmission) = viewModelScope.launch {
        communitySafety.submitReport(submission)
    }

    fun reportEmailComposerResult(opened: Boolean) {
        communitySafety.reportEmailComposerResult(opened)
    }

    fun dismissAbuseReport() = communitySafety.dismissReport()

    fun signIn(stationId: StationId, username: String, password: String, securityCode: String) = viewModelScope.launch {
        auth.signIn(stationId, username, password, securityCode)
        if (auth.observeAuth(stationId).first().status != AuthStatus.SignedIn) return@launch
        // A "signed out" send error is out of date; an unconfirmed send stays until the chat has been checked.
        chat.clearSendState(stationId, keepUnconfirmed = true)
        // A "sign in to see your favorites" answer from before this sign-in no longer applies.
        favorites.clear(stationId)
        // On More, the signed-in station's activity is loaded by the observer of that screen.
        if (destination.value == MainDestination.More && currentShownStation().id == stationId) return@launch
        if (stations.observeStations().first().firstOrNull { it.id == stationId }?.capabilities?.supportsListenerActivity == true) {
            listenerActivity.refresh(stationId)
        }
    }

    fun signOut(stationId: StationId) = viewModelScope.launch {
        setChatDraft(stationId, "")
        chat.clearSendState(stationId)
        auth.signOut(stationId)
        favorites.clear(stationId)
        listenerActivity.clear(stationId)
        requests.clear(stationId)
        trackActions.clear(stationId)
        privateMessages.clear(stationId)
        extras.clearSignedInState(stationId)
    }

    /** Keeps the unread badge current. The repository limits how often the station is actually asked. */
    fun refreshUnreadPrivateMessages() = viewModelScope.launch {
        val station = privateMessageStation() ?: return@launch
        privateMessages.refreshUnreadCount(station.id)
    }

    fun openMemberProfile(username: String) = viewModelScope.launch {
        val station = currentShownStation()
        val safety = communitySafety.observeSafety().first()
        if (
            !station.capabilities.supportsMemberProfiles ||
            !safety.canViewCommunityContent ||
            safety.isBlocked(station.id, username)
        ) {
            return@launch
        }
        extras.openProfile(station.id, username)
    }

    fun closeMemberProfile() = viewModelScope.launch {
        extras.closeProfile(currentShownStation().id)
    }

    /** Opens the public favorites list of the member whose profile card is showing. */
    fun openMemberFavorites() = viewModelScope.launch {
        val station = currentShownStation()
        val safety = communitySafety.observeSafety().first()
        val profile = extras.observeExtras(station.id).first().profile.profile ?: return@launch
        val memberNumber = profile.memberNumber ?: return@launch
        if (
            !station.capabilities.supportsMemberFavorites ||
            profile.publicFavoritesBadge == null ||
            !safety.canViewCommunityContent ||
            safety.isBlocked(station.id, profile.username) ||
            auth.observeAuth(station.id).first().status != AuthStatus.SignedIn
        ) {
            return@launch
        }
        extras.openMemberFavorites(station.id, profile.username, memberNumber)
    }

    fun loadMoreMemberFavorites() = viewModelScope.launch {
        val station = signedInStation { it.supportsMemberFavorites } ?: return@launch
        extras.loadMoreMemberFavorites(station.id)
    }

    fun closeMemberFavorites() = viewModelScope.launch {
        extras.closeMemberFavorites(currentShownStation().id)
    }

    fun openPlayedHistory() {
        val (date, startHour) = currentPlayedHistoryBlock()
        loadPlayedHistory(date, startHour)
    }

    fun loadPlayedHistory(date: java.time.LocalDate, startHour: Int) = viewModelScope.launch {
        val station = currentShownStation()
        if (!station.capabilities.supportsPlayedHistoryArchive) return@launch
        extras.loadHistory(station.id, date, startHour)
    }

    fun closePlayedHistory() = viewModelScope.launch {
        extras.closeHistory(currentShownStation().id)
    }

    fun refreshStationNews() = viewModelScope.launch {
        val station = currentShownStation()
        if (!station.capabilities.supportsStationNews) return@launch
        extras.refreshNews(station.id)
    }

    fun refreshPrivateMessages(folder: PrivateMessageFolder, page: Int) = viewModelScope.launch {
        val station = privateMessageStation() ?: return@launch
        privateMessages.refresh(station.id, folder, page)
    }

    fun openPrivateMessage(messageId: String) = viewModelScope.launch {
        val station = privateMessageStation() ?: return@launch
        privateMessages.openMessage(station.id, messageId)
    }

    fun closePrivateMessage() = viewModelScope.launch {
        privateMessages.closeMessage(currentShownStation().id)
    }

    fun replyToPrivateMessage() = viewModelScope.launch {
        val station = privateMessageStation(sending = true) ?: return@launch
        privateMessages.beginReply(station.id)
    }

    fun beginPrivateMessage(recipient: String) = viewModelScope.launch {
        val station = privateMessageStation(sending = true) ?: return@launch
        privateMessages.beginMessage(station.id, recipient)
    }

    fun sendPrivateMessage(subject: String, body: String) = viewModelScope.launch {
        val station = privateMessageStation(sending = true) ?: return@launch
        privateMessages.send(station.id, subject, body)
    }

    fun updatePrivateMessageDraft(subject: String, body: String, reviewing: Boolean) = viewModelScope.launch {
        privateMessages.updateDraft(currentShownStation().id, subject, body, reviewing)
    }

    fun editUnsentPrivateMessage() = viewModelScope.launch {
        val station = privateMessageStation(sending = true) ?: return@launch
        privateMessages.editAgain(station.id)
    }

    fun cancelPrivateMessage() = viewModelScope.launch {
        privateMessages.cancelCompose(currentShownStation().id)
    }

    /**
     * The selected station when private messages may be used on it: the capability is certified, the listener is
     * signed in, and community access allows viewing, or contributing when [sending].
     */
    private suspend fun privateMessageStation(sending: Boolean = false): Station? {
        val safety = communitySafety.observeSafety().first()
        if (!safety.canViewCommunityContent || (sending && !safety.canContributeCommunityContent)) return null
        return signedInStation { capabilities ->
            capabilities.supportsPrivateMessages && (!sending || capabilities.supportsPrivateMessageSending)
        }
    }

    fun addCurrentTrackToFavorites() = viewModelScope.launch {
        val station = signedInStation { it.supportsNowPlayingFavorite } ?: return@launch
        val playing = currentStationTrack(station.id) ?: return@launch
        val track = playing.track ?: return@launch
        trackActions.addCurrentTrackToFavorites(station.id, track, playing.artist, playing.albumId)
        val outcome = trackActions.observeTrackActions(station.id).first().favorite.status
        if (outcome in FAVORITES_MAY_HAVE_CHANGED) favorites.invalidate(station.id)
    }

    fun openAlbumRating() = viewModelScope.launch {
        val station = signedInStation { it.supportsAlbumRating } ?: return@launch
        val albumId = currentStationTrack(station.id)?.albumId ?: return@launch
        trackActions.openAlbumRating(station.id, albumId)
    }

    fun submitAlbumRating(value: String) = viewModelScope.launch {
        val station = signedInStation { it.supportsAlbumRating } ?: return@launch
        trackActions.submitAlbumRating(station.id, value)
    }

    fun closeAlbumRating() = viewModelScope.launch {
        trackActions.closeAlbumRating(currentShownStation().id)
    }

    /** The selected station when it has the capability and the listener is signed in to it. */
    private suspend fun signedInStation(hasCapability: (StationCapabilities) -> Boolean): Station? {
        val station = currentShownStation()
        val signedIn = auth.observeAuth(station.id).first().status == AuthStatus.SignedIn
        return station.takeIf { hasCapability(it.capabilities) && signedIn }
    }

    /** The track the Player is showing for this station, which is what the favorite and rating buttons act on. */
    private suspend fun currentStationTrack(stationId: StationId): NowPlayingState? = shownNowPlaying(
        nowPlaying.observeNowPlaying().first(),
        latestOnAir,
        stationId,
        playback.state.value.status,
    ).takeIf { it.displayTitle != null }

    /** Opens an album's page: its tracks, their request status, and the album rating. */
    fun openAlbum(albumId: String, title: String?, artworkUrl: String?) = viewModelScope.launch {
        val station = currentShownStation()
        if (!station.capabilities.supportsRequests || !albumId.matches(ALBUM_ID)) return@launch
        albumBrowser.value = AlbumBrowserState(station.id, albumId, title, artworkUrl)
        if (station.capabilities.supportsAlbumReviews) launch { extras.openAlbumReviews(station.id, albumId) }
        requests.openSearchResult(station.id, RequestSearchTarget.Album(albumId))
    }

    fun closeAlbum() {
        albumBrowser.value = null
        viewModelScope.launch { extras.closeAlbumReviews(currentShownStation().id) }
    }

    fun reloadAlbumReviews() = viewModelScope.launch {
        val station = currentShownStation()
        val albumId = albumBrowser.value?.albumId ?: return@launch
        if (!station.capabilities.supportsAlbumReviews) return@launch
        extras.openAlbumReviews(station.id, albumId)
    }

    fun refreshRecentlyAdded() = viewModelScope.launch {
        val station = currentShownStation()
        if (!station.capabilities.supportsRecentlyAdded) return@launch
        extras.refreshRecentlyAdded(station.id)
    }

    fun openMembers() = viewModelScope.launch {
        val station = communityStation { it.supportsMembersList } ?: return@launch
        extras.openMembers(station.id)
    }

    fun searchMembers(query: String, sort: MemberListSort) = viewModelScope.launch {
        val station = communityStation { it.supportsMembersList } ?: return@launch
        extras.searchMembers(station.id, query, sort)
    }

    fun loadMoreMembers() = viewModelScope.launch {
        val station = communityStation { it.supportsMembersList } ?: return@launch
        extras.loadMoreMembers(station.id)
    }

    fun closeMembers() = viewModelScope.launch {
        extras.closeMembers(currentShownStation().id)
    }

    fun refreshCalendar() = viewModelScope.launch {
        val station = currentShownStation()
        if (!station.capabilities.supportsCalendar) return@launch
        extras.refreshCalendar(station.id)
    }

    fun openProfileEditor() = viewModelScope.launch {
        val station = signedInStation { it.supportsProfileEditing } ?: return@launch
        extras.openProfileEditor(station.id)
    }

    fun updateProfileDraft(profile: EditableProfile) = viewModelScope.launch {
        extras.updateProfileDraft(currentShownStation().id, profile)
    }

    fun saveProfile(profile: EditableProfile) = viewModelScope.launch {
        val station = signedInStation { it.supportsProfileEditing } ?: return@launch
        extras.saveProfile(station.id, profile)
    }

    fun closeProfileEditor() = viewModelScope.launch {
        extras.closeProfileEditor(currentShownStation().id)
    }

    fun refreshRankedFavorites() = viewModelScope.launch {
        val station = signedInStation { it.supportsFavorites && it.supportsFavoriteManagement } ?: return@launch
        favorites.refreshRanked(station.id)
    }

    fun loadMoreFavorites() = viewModelScope.launch {
        val station = signedInStation { it.supportsFavorites } ?: return@launch
        favorites.loadMore(station.id)
    }

    fun setFavoritesRequestableOnly(requestableOnly: Boolean) = viewModelScope.launch {
        val station = signedInStation { it.supportsFavorites } ?: return@launch
        favorites.setRequestableOnly(station.id, requestableOnly)
    }

    fun loadMoreRankedFavorites() = viewModelScope.launch {
        val station = signedInStation { it.supportsFavorites && it.supportsFavoriteManagement } ?: return@launch
        favorites.loadMoreRanked(station.id)
    }

    /** Moves or removes one of the signed-in member's own favorites; the list is read again afterwards. */
    fun changeFavorite(track: FavoriteTrack, change: FavoriteChange) = viewModelScope.launch {
        val station = signedInStation { it.supportsFavorites && it.supportsFavoriteManagement } ?: return@launch
        val songId = track.songId
        if (songId != null) {
            favorites.changeFavorite(station.id, songId, change)
        } else if (track.albumId != null) {
            // A ranked track that cannot be requested now: the station's feed names no song number for it.
            favorites.changeRankedFavorite(station.id, track, change)
        } else {
            return@launch
        }
        // The removed track may be the one playing, whose heart must not stay filled.
        if (
            change == FavoriteChange.Remove &&
            favorites.observeFavorites(station.id).first().change.status != FavoriteChangeStatus.SignInRequired
        ) {
            trackActions.resetFavorite(station.id)
        }
    }

    /** The selected station when it has the capability and community content may be shown. */
    private suspend fun communityStation(hasCapability: (StationCapabilities) -> Boolean): Station? {
        val station = currentShownStation()
        val safety = communitySafety.observeSafety().first()
        return station.takeIf { hasCapability(it.capabilities) && safety.canViewCommunityContent }
    }

    fun rateAlbum(albumId: String) = viewModelScope.launch {
        val station = signedInStation { it.supportsAlbumRating } ?: return@launch
        if (!albumId.matches(ALBUM_ID)) return@launch
        trackActions.openAlbumRating(station.id, albumId)
    }

    fun searchRequests(query: String, field: RequestSearchField) = viewModelScope.launch {
        requests.search(currentShownStation().id, query, field)
    }

    fun suggestRequest(mode: RequestSuggestionMode) = viewModelScope.launch {
        requests.suggest(currentShownStation().id, mode)
    }

    fun loadMoreRequestResults() = viewModelScope.launch {
        requests.loadMoreResults(currentShownStation().id)
    }

    fun openRequestSearchResult(target: RequestSearchTarget) = viewModelScope.launch {
        requests.openSearchResult(currentShownStation().id, target)
    }

    fun prepareSongRequest(songId: String) = viewModelScope.launch {
        val station = currentShownStation()
        val account = auth.observeAuth(station.id).first()
        if (station.capabilities.supportsRequests && account.status == AuthStatus.SignedIn && !account.displayName.isNullOrBlank()) {
            requests.prepareRequest(station.id, songId, account.displayName)
        }
    }

    fun prepareFavoriteRequest(track: FavoriteTrack) = viewModelScope.launch {
        val station = currentShownStation()
        val account = auth.observeAuth(station.id).first()
        if (station.capabilities.supportsRequests && account.status == AuthStatus.SignedIn && !account.displayName.isNullOrBlank()) {
            track.requestTrack?.let { requests.prepareRequest(station.id, it, account.displayName) }
        }
    }

    fun cancelSongRequest() = viewModelScope.launch {
        requests.cancelRequest(currentShownStation().id)
    }

    fun confirmSongRequest(message: String) = viewModelScope.launch {
        if (!communitySafety.observeSafety().first().canContributeCommunityContent) return@launch
        val station = currentShownStation()
        val stationId = station.id
        // Queue is the confirmation surface. Navigate immediately; the result remains
        // station-authoritative and the refresh below renders the final queue state.
        // On a mention's chat the listener stays there, where the result shows: the Queue would be another station's.
        if (chatStationOverride.value == null) destination.value = MainDestination.Queue
        // A request made from an album page or a member's favorites list leaves it, so the Queue is what the
        // listener sees.
        albumBrowser.value = null
        extras.closeMemberFavorites(stationId)
        extras.closeProfile(stationId)
        extras.closeHistory(stationId)
        extras.closeMembers(stationId)
        requests.confirmRequest(
            stationId,
            RequestConfirmationContext(
                auth = auth.observeAuth(stationId).first(),
                queue = queue.currentQueue(stationId),
                listenerActivity = listenerActivity.observeActivity(stationId).first(),
                requiresListenerActivity = station.capabilities.supportsListenerActivity,
            ),
            message,
        )
        // The request clock and the request history have just changed. Read them alongside the Queue.
        if (
            station.capabilities.supportsListenerActivity &&
            auth.observeAuth(stationId).first().status == AuthStatus.SignedIn
        ) {
            launch { listenerActivity.refresh(stationId) }
        }
        queue.refresh(stationId)
    }

    class Factory(
        private val stations: StationRepository,
        private val playback: PlaybackController,
        private val nowPlaying: NowPlayingRepository,
        private val queue: QueueRepository,
        private val auth: AuthRepository,
        private val chat: ChatRepository,
        private val requests: SongRequestRepository,
        private val favorites: FavoriteTracksRepository,
        private val listenerActivity: ListenerActivityRepository,
        private val communitySafety: CommunitySafetyRepository,
        private val communityNotifications: CommunityNotificationRepository,
        private val trackActions: TrackActionsRepository,
        private val privateMessages: PrivateMessagesRepository,
        private val extras: StationExtrasRepository,
        private val nowPlayingDetails: NowPlayingDetailsRepository,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>, extras: CreationExtras): T =
            MainViewModel(
                stations,
                playback,
                nowPlaying,
                queue,
                auth,
                chat,
                requests,
                favorites,
                listenerActivity,
                communitySafety,
                communityNotifications,
                trackActions,
                privateMessages,
                this.extras,
                nowPlayingDetails,
                savedState = extras.createSavedStateHandle(),
            ) as T
    }

    private companion object {
        const val LISTENER_ACTIVITY_MAX_AGE_MILLIS = 60_000L
        const val CHAT_DRAFT_KEY_PREFIX = "chat_draft_"
        const val ON_AIR_STALE_AFTER_MILLIS = 60_000L
        val ALBUM_ID = Regex("[A-Za-z0-9_.-]{1,64}")
    }
}

private data class ScreenContent(
    val destination: MainDestination,
    val album: AlbumBrowserState?,
    val onAir: NowPlayingState?,
)

/** Playback states in which this device has no track of its own to show. */
internal val PlaybackStatus.showsOnAirPreview: Boolean
    get() = this == PlaybackStatus.Idle || this == PlaybackStatus.Paused || this == PlaybackStatus.Error

/**
 * The track to show for [stationId]. While this device is playing, that is the track playback reported; before it
 * has reported one, and while the device is not playing, it is what the station says is on air.
 */
internal fun shownNowPlaying(
    live: NowPlayingState,
    onAir: NowPlayingState?,
    stationId: StationId,
    status: PlaybackStatus,
): NowPlayingState {
    val liveHere = live.takeIf { it.stationId == stationId }
    val onAirHere = onAir?.takeIf { it.stationId == stationId }
    val preferred = if (status.showsOnAirPreview) {
        onAirHere ?: liveHere
    } else {
        liveHere?.takeIf { it.displayTitle != null } ?: onAirHere ?: liveHere
    }
    return preferred ?: NowPlayingState(stationId = stationId)
}

/** Asks again a few seconds after the current track should end, and never more often than every fifteen seconds. */
internal fun onAirRefreshDelayMillis(current: NowPlayingState?, nowElapsedRealtimeMillis: Long): Long {
    val length = current?.trackLengthMillis
    val started = current?.trackStartedElapsedRealtimeMillis
    if (length == null || started == null) return 30_000L
    return (started + length - nowElapsedRealtimeMillis + 3_000L).coerceIn(15_000L, 60_000L)
}

private data class StationContent(
    val nowPlaying: NowPlayingState,
    val queue: QueueState,
    val account: AccountContent,
    val chat: SelectedChat,
    val requestContent: RequestContent,
    val trackActions: TrackActionsState,
    val privateMessages: PrivateMessagesState,
    val extras: StationExtrasState,
)

private data class ListenerActionsContent(
    val trackActions: TrackActionsState,
    val privateMessages: PrivateMessagesState,
    val extras: StationExtrasState,
)

private data class StationSelectionContent(
    val all: List<Station>,
    val selected: Station,
    val preferences: LocalStationPreferences,
    val shown: Station,
    val chatOpenRequest: Int,
)

private data class AuthContent(
    val selected: AuthState,
    val accounts: List<StationAccountUiState>,
)

private data class AccountContent(
    val auth: AuthContent,
    val listenerActivity: ListenerActivityState,
)

private data class RequestContent(
    val requests: SongRequestState,
    val favorites: FavoriteTracksState,
    val queue: QueueState,
)

private data class ResolvedFavoritesContent(
    val favorites: FavoriteTracksState,
    val queue: QueueState,
)

private data class SafetyContent(
    val safety: CommunitySafetyState,
    val report: AbuseReportState,
    val notifications: CommunityNotificationState,
)

private data class SelectedChat(val state: ChatState, val draft: String)

private data class SelectedChatContext(
    val station: Station,
    val destination: MainDestination,
    val safety: CommunitySafetyState,
    val auth: AuthState,
)

private data class PlaybackContent(
    val state: PlaybackState,
    val transitions: List<DiagnosticTransition>,
)

private fun NowPlayingState.withCommunityVisibility(
    stationId: StationId,
    safety: CommunitySafetyState,
): NowPlayingState {
    val hide = !safety.canViewCommunityContent || safety.isBlocked(stationId, requesterName)
    return if (hide) copy(requesterName = null, requestMessage = null) else this
}

/** Private messages are community content: hidden without access, and never shown from a blocked member. */
private fun PrivateMessagesState.withCommunityVisibility(
    stationId: StationId,
    safety: CommunitySafetyState,
): PrivateMessagesState = when {
    !safety.canViewCommunityContent -> PrivateMessagesState(stationId)
    folder == PrivateMessageFolder.Sent -> this
    else -> copy(
        messages = messages.filterNot { safety.isBlocked(stationId, it.correspondent) },
        openMessage = openMessage?.takeUnless { safety.isBlocked(stationId, it.sender) },
    )
}

/** A profile card is community content, and a history row's requester follows the same rules as the Queue. */
private fun StationExtrasState.withCommunityVisibility(
    stationId: StationId,
    safety: CommunitySafetyState,
): StationExtrasState = copy(
    profile = profile.takeIf {
        safety.canViewCommunityContent && !safety.isBlocked(stationId, it.requestedName)
    } ?: MemberProfileState(),
    memberFavorites = memberFavorites.takeIf {
        safety.canViewCommunityContent && !safety.isBlocked(stationId, it.memberName)
    } ?: MemberFavoritesState(),
    history = history.copy(
        entries = history.entries.map { entry ->
            val hide = !safety.canViewCommunityContent || safety.isBlocked(stationId, entry.requesterName)
            if (hide) entry.copy(requesterName = null, requestMessage = null) else entry
        },
    ),
    // A story's byline is a member name, so it follows the same rule as other member names.
    news = if (safety.canViewCommunityContent) {
        news
    } else {
        news.copy(stories = news.stories.map { it.copy(author = null) })
    },
    // Reviews are members' own writing: hidden without community access, and never shown from a blocked member.
    albumReviews = if (safety.canViewCommunityContent) {
        val shown = albumReviews.reviews.filterNot { safety.isBlocked(stationId, it.author) }
        albumReviews.copy(reviews = shown, hiddenBlockedReviews = albumReviews.reviews.size - shown.size)
    } else {
        AlbumReviewsState()
    },
    members = if (safety.canViewCommunityContent) {
        val online = members.online.filterNot { safety.blocks(stationId, it) }
        val listed = members.members.filterNot { safety.isBlocked(stationId, it.username) }
        members.copy(
            online = online,
            members = listed,
            hiddenBlockedOnline = members.online.size - online.size,
            hiddenBlockedMembers = members.members.size - listed.size,
        )
    } else {
        MembersState()
    },
    recentlyAdded = recentlyAdded.copy(
        batches = recentlyAdded.batches.map { batch ->
            val hide = !safety.canViewCommunityContent || safety.isBlocked(stationId, batch.author)
            if (hide) batch.copy(author = null) else batch
        },
    ),
)

/** A blocked member is also recognised under the shortened name the station sometimes prints. */
private fun CommunitySafetyState.blocks(stationId: StationId, member: OnlineMember): Boolean {
    if (!member.isNameTruncated) return isBlocked(stationId, member.username)
    val shortened = member.username.removeSuffix("...").normalizedCommunityIdentity()
    return blockedUsers.any { it.stationId == stationId && it.normalizedIdentity.startsWith(shortened) }
}

private fun QueueState.withCommunityVisibility(
    stationId: StationId,
    safety: CommunitySafetyState,
): QueueState = copy(
    upcoming = upcoming.map { track ->
        val hide = !safety.canViewCommunityContent || safety.isBlocked(stationId, track.requesterName)
        if (hide) track.copy(requesterName = null, requestMessage = null) else track
    },
    recentlyPlayed = recentlyPlayed.map { track ->
        val hide = !safety.canViewCommunityContent || safety.isBlocked(stationId, track.requesterName)
        if (hide) track.copy(requesterName = null, requestMessage = null) else track
    },
)

private fun SongRequestState.resolveAvailability(
    stationId: StationId,
    queue: QueueState,
    signedIn: Boolean,
    blocks: List<RequestTransactionBlock>,
): SongRequestState = copy(
    tracks = tracks.map { track -> track.resolveAvailability(stationId, queue, signedIn, blocks) },
    pendingRequest = pendingRequest?.let { prepared ->
        prepared.copy(track = prepared.track.resolveAvailability(stationId, queue, signedIn, blocks))
    },
)

private fun com.codeframe78.twentyfourseven.player.domain.RequestableTrack.resolveAvailability(
    stationId: StationId,
    queue: QueueState,
    signedIn: Boolean,
    blocks: List<RequestTransactionBlock>,
): com.codeframe78.twentyfourseven.player.domain.RequestableTrack {
        val queueAvailability = TrackRequestAvailabilityResolver.resolve(
            stationId,
            identity,
            availability,
            queue,
        )
        val resolved = blocks.firstOrNull { block ->
            block.identity == null || TrackRequestAvailabilityResolver.matches(identity, block.identity)
        }?.availability ?: if (
            !signedIn && queueAvailability.status !in setOf(
                TrackRequestStatus.StationUnavailable,
                TrackRequestStatus.RequestsUnavailable,
                TrackRequestStatus.Unknown,
            )
        ) {
            TrackRequestAvailability(TrackRequestStatus.AuthenticationRequired)
        } else {
            queueAvailability
        }
        return copy(eligible = resolved.canRequest, availability = resolved)
}

private fun FavoriteTracksState.resolveAvailability(
    stationId: StationId,
    queue: QueueState,
    blocks: List<RequestTransactionBlock>,
): FavoriteTracksState {
    val resolvedAvailability = TrackRequestAvailabilityResolver.resolveAll(
        stationId,
        tracks.map { TrackRequestCandidate(it.identity, it.availability) },
        queue,
    )
    var updatedTracks: MutableList<FavoriteTrack>? = null
    tracks.forEachIndexed { index, track ->
        val queueResolved = resolvedAvailability[index]
        val blocked = blocks.firstOrNull { block ->
            block.identity == null || TrackRequestAvailabilityResolver.matches(track.identity, block.identity)
        }?.availability
        val resolved = blocked ?: queueResolved
        val requestTrack = track.requestTrack
        val requestNeedsUpdate = requestTrack != null && (
            requestTrack.eligible != resolved.canRequest ||
                requestTrack.albumTitle != track.album ||
                requestTrack.availability != resolved
            )
        val resolvedRequestTrack = if (requestNeedsUpdate) {
            requestTrack?.copy(
                eligible = resolved.canRequest,
                albumTitle = track.album,
                availability = resolved,
            )
        } else {
            requestTrack
        }
        if (track.availability != resolved || track.requestTrack != resolvedRequestTrack) {
            if (updatedTracks == null) updatedTracks = tracks.toMutableList()
            updatedTracks[index] = track.copy(availability = resolved, requestTrack = resolvedRequestTrack)
        }
    }
    return updatedTracks?.let { copy(tracks = it) } ?: this
}
