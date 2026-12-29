package com.codeframe78.twentyfourseven.player

import android.app.Application
import android.os.Build
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.gif.AnimatedImageDecoder
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import coil3.serviceLoaderEnabled
import com.codeframe78.twentyfourseven.player.data.BootstrapStationRepository
import com.codeframe78.twentyfourseven.player.data.InMemoryNowPlayingRepository
import com.codeframe78.twentyfourseven.player.data.PollingQueueRepository
import com.codeframe78.twentyfourseven.player.data.NetworkAuthRepository
import com.codeframe78.twentyfourseven.player.data.AndroidKeystoreAuthSessionStore
import com.codeframe78.twentyfourseven.player.data.AndroidCommunityNotificationRepository
import com.codeframe78.twentyfourseven.player.data.PollingChatRepository
import com.codeframe78.twentyfourseven.player.data.SharedPreferencesAppGuideRepository
import com.codeframe78.twentyfourseven.player.data.StationAuthRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.StationAuthSessionCoordinator
import com.codeframe78.twentyfourseven.player.data.StationChatRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.NetworkSongRequestRepository
import com.codeframe78.twentyfourseven.player.data.NetworkFavoriteTracksRepository
import com.codeframe78.twentyfourseven.player.data.StationFavoriteTracksRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.StationSongRequestRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.StationRequestQueueVerifier
import com.codeframe78.twentyfourseven.player.data.StationNowPlayingArtworkRepository
import com.codeframe78.twentyfourseven.player.data.SharedPreferencesStationPreferencesRepository
import com.codeframe78.twentyfourseven.player.data.SharedPreferencesCommunitySafetyRepository
import com.codeframe78.twentyfourseven.player.data.NetworkListenerActivityRepository
import com.codeframe78.twentyfourseven.player.data.StationListenerActivityRemoteDataSource
import com.codeframe78.twentyfourseven.player.domain.NowPlayingArtworkRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingPublisher
import com.codeframe78.twentyfourseven.player.domain.NowPlayingRepository
import com.codeframe78.twentyfourseven.player.domain.SongRequestRepository
import com.codeframe78.twentyfourseven.player.domain.FavoriteTracksRepository
import com.codeframe78.twentyfourseven.player.domain.ListenerActivityRepository
import com.codeframe78.twentyfourseven.player.domain.TrackActionsRepository
import com.codeframe78.twentyfourseven.player.data.HttpStationPages
import com.codeframe78.twentyfourseven.player.data.NetworkTrackActionsRepository
import com.codeframe78.twentyfourseven.player.data.StationTrackActionsRemoteDataSource
import com.codeframe78.twentyfourseven.player.data.NetworkPrivateMessagesRepository
import com.codeframe78.twentyfourseven.player.data.StationPrivateMessagesRemoteDataSource
import com.codeframe78.twentyfourseven.player.domain.PrivateMessagesRepository
import com.codeframe78.twentyfourseven.player.data.NetworkStationExtrasRepository
import com.codeframe78.twentyfourseven.player.data.StationExtrasRemoteDataSource
import com.codeframe78.twentyfourseven.player.domain.StationExtrasRepository
import com.codeframe78.twentyfourseven.player.domain.PlaybackController
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.playback.ListenerControls
import com.codeframe78.twentyfourseven.player.playback.Media3PlaybackController
import com.codeframe78.twentyfourseven.player.playback.surfacePlaybackState
import com.codeframe78.twentyfourseven.player.shortcuts.StationShortcuts
import com.codeframe78.twentyfourseven.player.widget.NowPlayingWidget
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File
import kotlin.concurrent.thread

class RadioApplication : Application(), SingletonImageLoader.Factory {
    val appContainer by lazy { AppContainer(this) }

    /**
     * Animated pictures play as the station's own page plays them from Android 9. The only GIF decoder for older
     * versions redraws the whole screen on every frame for as long as a GIF is visible, so there GIFs stand still. That
     * decoder registers itself, so the loader's parts are listed here instead.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader = ImageLoader.Builder(context)
        .serviceLoaderEnabled(false)
        .components {
            add(OkHttpNetworkFetcherFactory())
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                add(AnimatedImageDecoder.Factory())
            }
        }
        // Member avatars, flags and badges are shown from memory only, as the privacy notice says.
        .diskCache { null }
        .build()

    override fun onCreate() {
        super.onCreate()
        // Versions up to 1.0.3 kept downloaded pictures in this folder.
        thread { File(cacheDir, "coil3_disk_cache").deleteRecursively() }
        NowPlayingWidget.observe(this, appContainer)
        StationShortcuts.observe(this, appContainer)
    }
}

class AppContainer(application: Application) {
    private val nowPlayingStore = InMemoryNowPlayingRepository()
    private val authSessionStore = AndroidKeystoreAuthSessionStore(application)
    private val authSessions = StationAuthSessionCoordinator(authSessionStore)
    private val stationPages = HttpStationPages(authSessions)
    private val stationPreferences = SharedPreferencesStationPreferencesRepository(application)
    val appGuideRepository = SharedPreferencesAppGuideRepository(
        application,
        application.packageManager.getPackageInfo(application.packageName, 0),
    )
    val communitySafetyRepository = SharedPreferencesCommunitySafetyRepository(application)
    val communityNotificationRepository = AndroidCommunityNotificationRepository(application)

    val stationRepository = BootstrapStationRepository(stationPreferences)
    val nowPlayingRepository: NowPlayingRepository = nowPlayingStore
    val nowPlayingPublisher: NowPlayingPublisher = nowPlayingStore
    private val stationNowPlayingRepository = StationNowPlayingArtworkRepository()
    val nowPlayingArtworkRepository: NowPlayingArtworkRepository = stationNowPlayingRepository
    val nowPlayingDetailsRepository: NowPlayingDetailsRepository = stationNowPlayingRepository
    private val createdPlaybackController = MutableStateFlow<PlaybackController?>(null)
    val playbackController: PlaybackController by lazy {
        Media3PlaybackController(application, nowPlayingDetailsRepository, nowPlayingPublisher)
            .also { createdPlaybackController.value = it }
    }

    /** What the playback service is doing, written by the service whether or not the app has a controller. */
    val servicePlaybackState = MutableStateFlow(PlaybackState())

    /** Playback state for surfaces that must not start the playback service just to read it. */
    fun observePlaybackState(): Flow<PlaybackState> =
        surfacePlaybackState(createdPlaybackController, servicePlaybackState)

    /** Play, stop and station changes for the widget, the Quick Settings tile and the launcher shortcuts. */
    val listenerControls = ListenerControls(stationRepository, playback = { playbackController })
    val queueRepository = PollingQueueRepository()
    val authRepository = NetworkAuthRepository(
        StationAuthRemoteDataSource(sessionStore = authSessionStore, sessions = authSessions),
    )
    val chatRepository = PollingChatRepository(
        StationChatRemoteDataSource(sessionStore = authSessionStore, sessions = authSessions),
    )
    val songRequestRepository: SongRequestRepository = NetworkSongRequestRepository(
        StationSongRequestRemoteDataSource(
            sessionStore = authSessionStore,
            sessions = authSessions,
            // The check reads the whole queue, so the Queue screen shows that read.
            requestQueueVerifier = StationRequestQueueVerifier(onQueueRead = queueRepository::publish),
        ),
    )
    val favoriteTracksRepository: FavoriteTracksRepository = NetworkFavoriteTracksRepository(
        StationFavoriteTracksRemoteDataSource(sessionStore = authSessionStore, sessions = authSessions),
    )
    val listenerActivityRepository: ListenerActivityRepository = NetworkListenerActivityRepository(
        StationListenerActivityRemoteDataSource(sessionStore = authSessionStore, sessions = authSessions),
        // The same clock the screen counts the request wait down with; it keeps running while the device sleeps.
        elapsedRealtimeMillis = android.os.SystemClock::elapsedRealtime,
    )
    val trackActionsRepository: TrackActionsRepository = NetworkTrackActionsRepository(
        StationTrackActionsRemoteDataSource(stationPages),
    )
    val privateMessagesRepository: PrivateMessagesRepository = NetworkPrivateMessagesRepository(
        StationPrivateMessagesRemoteDataSource(stationPages),
    )
    val stationExtrasRepository: StationExtrasRepository = NetworkStationExtrasRepository(
        StationExtrasRemoteDataSource(stationPages),
    )
}
