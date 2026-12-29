package com.codeframe78.twentyfourseven.player.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Metadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.extractor.metadata.icy.IcyInfo
import androidx.media3.session.CommandButton
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionError
import androidx.media3.session.SessionResult
import com.codeframe78.twentyfourseven.player.MainActivity
import com.codeframe78.twentyfourseven.player.RadioApplication
import com.codeframe78.twentyfourseven.player.domain.NowPlayingPublisher
import com.codeframe78.twentyfourseven.player.domain.NowPlayingDetailsRepository
import com.codeframe78.twentyfourseven.player.domain.NowPlayingState
import com.codeframe78.twentyfourseven.player.domain.PlaybackState
import com.codeframe78.twentyfourseven.player.domain.StationId
import com.codeframe78.twentyfourseven.player.domain.normalizeTrailingTheArticle
import com.google.common.util.concurrent.Futures
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
class RadioPlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private lateinit var mediaSession: MediaLibrarySession
    private val nowPlayingPublisher: NowPlayingPublisher by lazy {
        (application as RadioApplication).appContainer.nowPlayingPublisher
    }
    private val nowPlayingDetails: NowPlayingDetailsRepository by lazy {
        (application as RadioApplication).appContainer.nowPlayingDetailsRepository
    }
    private val stationRepository by lazy {
        (application as RadioApplication).appContainer.stationRepository
    }
    private val automotiveCatalog by lazy {
        AutomotiveMediaCatalog(stationRepository.availableStations())
    }
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sleepTimerJob: Job? = null
    private var sleepTimerButtonVisible = false
    private val liveTrack by lazy {
        LiveTrackSession(
            scope = serviceScope,
            details = nowPlayingDetails,
            isStillPlaying = { stationId -> player.currentMediaItem?.stationId() == stationId },
            onUpdate = { nowPlaying ->
                updateSessionMetadata(nowPlaying)
                nowPlayingPublisher.publish(nowPlaying)
            },
        )
    }
    private var activeMediaId: String? = null
    private val sleepTimerPreferences by lazy {
        getSharedPreferences(SLEEP_TIMER_PREFERENCES_NAME, Context.MODE_PRIVATE)
    }
    private val cancelSleepTimerButton by lazy {
        CommandButton.Builder(CommandButton.ICON_MINUS_CIRCLE_FILLED)
            .setSessionCommand(SleepTimerSessionContract.cancelCommand)
            .setDisplayName("Cancel sleep timer")
            .setSlots(CommandButton.SLOT_OVERFLOW)
            .build()
    }
    private val sessionPlayer by lazy {
        StationSessionPlayer(
            player,
            isReconnecting = {
                recovery.phase == RecoveryPhase.Reconnecting || recovery.phase == RecoveryPhase.WaitingForNetwork
            },
            isStopped = { recovery.isStopped },
            onStop = ::onLocalPlaybackStopped,
        )
    }
    private lateinit var recovery: LiveStreamRecovery
    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectivityManager by lazy { getSystemService(ConnectivityManager::class.java) }
    private var sleepTimerDeadline: Long? = null
    private var sleepTimerRemaining = 0L
    private var selectedStationId: StationId? = null
    private val queueRepository by lazy {
        (application as RadioApplication).appContainer.queueRepository
    }
    private var upNextJob: Job? = null
    private val livePlayer = object : LivePlayer {
        override val playWhenReady get() = player.playWhenReady
        override val isIdle get() = player.playbackState == Player.STATE_IDLE

        override fun reconnect() {
            // Stop releases the finished or stale period, so preparing again opens a new connection.
            player.stop()
            player.seekToDefaultPosition(0)
            player.prepare()
        }

        override fun release() = player.stop()
    }
    // ExoPlayer holds nothing while it is idle between retries. Every hold has a time limit.
    private val reconnectWakeLock = object : ReconnectWakeLock {
        private val lock by lazy {
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "24SevenPlayer:reconnect")
                .apply { setReferenceCounted(false) }
        }

        override fun keepAwake(millis: Long) = lock.acquire(millis)

        override fun allowSleep() {
            if (lock.isHeld) lock.release()
        }
    }
    private val recoveryListener = object : Player.Listener {
        private var lastPlaybackState = Player.STATE_IDLE

        override fun onPlayerError(error: PlaybackException) {
            recovery.onStreamError(
                recoverable = isRecoverableStreamError(error.errorCode),
                hasFallback = player.hasNextMediaItem(),
            ) {
                // A fallback stream is switched to without starting audio the listener has paused.
                player.seekToNextMediaItem()
                player.prepare()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val previous = lastPlaybackState
            lastPlaybackState = playbackState
            when (playbackState) {
                Player.STATE_BUFFERING -> if (previous == Player.STATE_IDLE) recovery.onLoadStarted()
                Player.STATE_ENDED -> recovery.onStreamFailure(recoverable = true)
                else -> Unit
            }
        }

        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) =
            recovery.onPlayWhenReadyChanged(playWhenReady)

        override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) =
            recovery.onSuppressionChanged(playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)

        override fun onIsPlayingChanged(isPlaying: Boolean) = recovery.onPlayingChanged(isPlaying)
    }
    private val surfaceStateListener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publishSurfaceState()
    }
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onCapabilitiesChanged(network: Network, networkCapabilities: NetworkCapabilities) {
            val usable = networkCapabilities.hasValidatedInternet()
            mainHandler.post { recovery.onNetworkStateChanged(usable) }
        }

        override fun onLost(network: Network) {
            mainHandler.post { recovery.onNetworkStateChanged(false) }
        }
    }
    private val metadataListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            val incomingMediaId = mediaItem?.mediaId
            if (!shouldClearNowPlaying(activeMediaId, incomingMediaId)) {
                // The same station loaded again carries station-only details; put the track on air back on it.
                if (shouldReapplyNowPlaying(reason)) liveTrack.reapply()
                return
            }
            if (isStationChange(activeMediaId, incomingMediaId)) recovery.onStationChanged()
            liveTrack.clear()
            activeMediaId = incomingMediaId
            nowPlayingPublisher.clear(mediaItem?.stationId())
            upNextJob?.cancel()
            sessionPlayer.setUpNext(emptyList())
        }

        override fun onMetadata(metadata: Metadata) {
            val stationId = player.currentMediaItem?.stationId() ?: return
            val nowPlaying = metadata.toNowPlayingState(stationId) ?: return
            // Set first: showing the track replaces the media item, which reports a transition. A repeated title
            // is for the item already recorded here.
            activeMediaId = player.currentMediaItem?.mediaId
            if (!liveTrack.onStreamTitle(nowPlaying)) return
            refreshUpNext(stationId, nowPlaying.displayTitle)
        }
    }
    private val sessionCallback = object : MediaLibrarySession.Callback {
        override fun onConnect(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): MediaSession.ConnectionResult {
            val access = MediaSessionControllerPolicy.access(controller, packageName)
            val base = super.onConnect(session, controller)
            if (!base.isAccepted) return base
            return MediaSession.ConnectionResult.accept(
                MediaSessionControllerPolicy.sessionCommands(base.availableSessionCommands, access),
                MediaSessionControllerPolicy.playerCommands(base.availablePlayerCommands, access),
            )
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: List<MediaItem>,
        ) = resolveMediaItems(controller, mediaItems) {
            super.onAddMediaItems(mediaSession, controller, mediaItems)
        }

        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?,
        ) = Futures.immediateFuture(LibraryResult.ofItem(automotiveCatalog.rootItem(), automotiveCatalog.rootParams()))

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String,
        ) = automotiveCatalog.item(mediaId)
            ?.let { item -> Futures.immediateFuture(LibraryResult.ofItem(item, null)) }
            ?: Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ) = automotiveCatalog.children(parentId, page, pageSize)
            ?.let { items -> Futures.immediateFuture(LibraryResult.ofItemList(items, params)) }
            ?: Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?,
        ): com.google.common.util.concurrent.ListenableFuture<LibraryResult<Void>> {
            // A media browser, including Android Auto, asks for results only once it has been told there are some.
            val matches = automotiveCatalog.search(query, 0, Int.MAX_VALUE)?.size ?: 0
            session.notifySearchResultChanged(browser, query, matches, params)
            return Futures.immediateFuture(LibraryResult.ofVoid(params))
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?,
        ) = automotiveCatalog.search(query, page, pageSize)
            ?.let { items -> Futures.immediateFuture(LibraryResult.ofItemList(items, params)) }
            ?: Futures.immediateFuture(LibraryResult.ofError(SessionError.ERROR_BAD_VALUE))

        override fun onCustomCommand(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            customCommand: SessionCommand,
            args: Bundle,
        ) = when (customCommand) {
            SleepTimerSessionContract.setCommand -> {
                val access = MediaSessionControllerPolicy.access(controller, packageName)
                if (!MediaSessionControllerPolicy.maySetSleepTimer(access)) {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                } else {
                    val durationMillis = SleepTimerSessionContract.durationMillis(args)
                    if (durationMillis == null) {
                        Futures.immediateFuture(SessionResult(SessionError.ERROR_BAD_VALUE))
                    } else {
                        startSleepTimer(durationMillis)
                        Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                    }
                }
            }

            SleepTimerSessionContract.cancelCommand -> {
                val access = MediaSessionControllerPolicy.access(controller, packageName)
                if (!MediaSessionControllerPolicy.mayCancelSleepTimer(access)) {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                } else {
                    cancelSleepTimer()
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }

            CastHandoffSessionContract.stopLocalPlaybackCommand -> {
                val access = MediaSessionControllerPolicy.access(controller, packageName)
                if (!MediaSessionControllerPolicy.mayHandOffToCast(access)) {
                    Futures.immediateFuture(SessionResult(SessionError.ERROR_NOT_SUPPORTED))
                } else {
                    // The audio continues on the Cast device, so an active sleep timer keeps running.
                    onLocalPlaybackStopped()
                    player.stop()
                    Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }
            }

            else -> super.onCustomCommand(session, controller, customCommand, args)
        }

        override fun onPlayerInteractionFinished(
            session: MediaSession,
            controller: MediaSession.ControllerInfo,
            playerCommands: Player.Commands,
        ) {
            if (playerCommands.contains(Player.COMMAND_STOP)) cancelSleepTimer()
        }
    }

    override fun onCreate() {
        super.onCreate()
        val attributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()
        player = ExoPlayer.Builder(this)
            .setAudioAttributes(attributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        recovery = LiveStreamRecovery(
            player = livePlayer,
            network = NetworkPlaybackRecovery(connectivityManager.hasValidatedDefaultNetwork()),
            schedule = { delayMillis, action ->
                val task = Runnable { action() }
                mainHandler.postDelayed(task, delayMillis)
                val cancel: () -> Unit = { mainHandler.removeCallbacks(task) }
                cancel
            },
            elapsedRealtimeMillis = SystemClock::elapsedRealtime,
            isOtherAudioActive = { getSystemService(AudioManager::class.java).isMusicActive },
            // Opening the stream during a call is refused audio focus and leaves it paused.
            isCallActive = { getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL },
            wakeLock = reconnectWakeLock,
            onPhaseChanged = {
                publishSessionExtras()
                sessionPlayer.refresh()
                publishSurfaceState()
            },
        )
        player.addListener(recoveryListener)
        player.addListener(metadataListener)
        player.addListener(surfaceStateListener)
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        mediaSession = MediaLibrarySession.Builder(this, sessionPlayer, sessionCallback)
            .setSessionActivity(sessionActivity)
            .build()
        connectivityManager.registerDefaultNetworkCallback(networkCallback)
        serviceScope.launch { stationRepository.observeSelectedStation().collect { selectedStationId = it.id } }
        restoreSleepTimer()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession = mediaSession

    private fun resolveMediaItems(
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        localResult: () -> com.google.common.util.concurrent.ListenableFuture<List<MediaItem>>,
    ) = when (MediaSessionControllerPolicy.access(controller, packageName)) {
        ControllerAccess.LocalApp -> localResult()
        ControllerAccess.Automotive -> automotiveCatalog.playbackItems(mediaItems, selectedStationId)
            ?.also(::persistAutomotiveStationSelection)
            ?.let(Futures::immediateFuture)
            ?: Futures.immediateFailedFuture(SecurityException("Unknown Android Auto station"))

        ControllerAccess.TrustedSystem,
        ControllerAccess.Foreign,
        -> Futures.immediateFailedFuture(SecurityException("Controller cannot change station media"))
    }

    private fun persistAutomotiveStationSelection(resolvedItems: List<MediaItem>) {
        val stationId = resolvedItems.firstOrNull()?.stationId() ?: return
        serviceScope.launch { stationRepository.selectStation(stationId) }
    }

    /** The widget and the tile read this, so audio started by Android Auto shows there and can be stopped. */
    private fun publishSurfaceState() {
        (application as RadioApplication).appContainer.servicePlaybackState.value = PlaybackState(
            stationId = player.currentMediaItem?.stationId(),
            status = localPlaybackStatus(
                playbackState = player.playbackState,
                isPlaying = player.isPlaying,
                hasError = player.playerError != null,
                isStopped = recovery.isStopped,
                recovery = recovery.phase,
                playRequested = player.playWhenReady && player.playbackState != Player.STATE_IDLE,
                isFallback = false,
            ),
        )
    }

    /** Reads the station's queue once per track, so a car display can list what is coming up. */
    private fun refreshUpNext(stationId: StationId, onAirTitle: String?) {
        upNextJob?.cancel()
        upNextJob = serviceScope.launch {
            runCatching { queueRepository.refresh(stationId) }
            // Stopping cancels this job, and runCatching holds that back.
            ensureActive()
            val queue = queueRepository.currentQueue(stationId)
            if (player.currentMediaItem?.stationId() != stationId) return@launch
            sessionPlayer.setUpNext(upNextMediaItems(stationId, queue.upcoming, onAirTitle))
        }
    }

    private fun updateSessionMetadata(nowPlaying: NowPlayingState) {
        val index = player.currentMediaItemIndex
        val currentItem = player.currentMediaItem ?: return
        val displayTitle = nowPlaying.displayTitle ?: return
        val artworkUri = sessionArtworkUrl(nowPlaying, stationRepository.availableStations())?.let(Uri::parse)
        val metadata = currentItem.mediaMetadata
            .withNowPlayingTitle(displayTitle, nowPlaying.track, nowPlaying.artist, nowPlaying.album)
            .buildUpon()
            .setArtworkUri(artworkUri)
            .build()
        if (currentItem.mediaMetadata == metadata) return
        player.replaceMediaItem(index, currentItem.buildUpon().setMediaMetadata(metadata).build())
    }

    private fun startSleepTimer(durationMillis: Long) {
        val elapsedRealtimeDeadline = SystemClock.elapsedRealtime() + durationMillis
        val epochDeadline = System.currentTimeMillis() + durationMillis
        sleepTimerPreferences.edit()
            .putLong(KEY_ELAPSED_REALTIME_DEADLINE, elapsedRealtimeDeadline)
            .putLong(KEY_EPOCH_DEADLINE, epochDeadline)
            .apply()
        runSleepTimer(elapsedRealtimeDeadline, durationMillis)
    }

    private fun restoreSleepTimer() {
        val elapsedDeadline = sleepTimerPreferences.getLong(KEY_ELAPSED_REALTIME_DEADLINE, 0L)
        val epochDeadline = sleepTimerPreferences.getLong(KEY_EPOCH_DEADLINE, 0L)
        if (elapsedDeadline <= 0L || epochDeadline <= 0L) {
            clearPersistedSleepTimer()
            publishSleepTimer(null, 0L)
            return
        }
        val remaining = PersistedSleepTimer(elapsedDeadline, epochDeadline).restoredRemainingMillis(
            elapsedRealtimeMillis = SystemClock.elapsedRealtime(),
            epochMillis = System.currentTimeMillis(),
        )
        when {
            remaining == null -> cancelSleepTimer()
            remaining <= 0L -> expireSleepTimer()
            else -> runSleepTimer(elapsedDeadline, remaining)
        }
    }

    private fun runSleepTimer(elapsedRealtimeDeadline: Long, initialRemainingMillis: Long) {
        sleepTimerJob?.cancel()
        publishSleepTimer(elapsedRealtimeDeadline, initialRemainingMillis)
        sleepTimerJob = serviceScope.launch {
            while (isActive) {
                val remaining = elapsedRealtimeDeadline - SystemClock.elapsedRealtime()
                if (remaining <= 0L) {
                    expireSleepTimer()
                    break
                }
                publishSleepTimer(elapsedRealtimeDeadline, remaining)
                delay(minOf(SLEEP_TIMER_UPDATE_INTERVAL_MILLIS, remaining))
            }
        }
    }

    private fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        clearPersistedSleepTimer()
        publishSleepTimer(null, 0L)
    }

    private fun expireSleepTimer() {
        sleepTimerJob = null
        clearPersistedSleepTimer()
        publishSleepTimer(null, 0L)
        onLocalPlaybackStopped()
        player.stop()
        mediaSession.broadcastCustomCommand(SleepTimerSessionContract.expiredCommand, Bundle.EMPTY)
    }

    /** The stopped stream's track is no longer on air here, so nothing more is read or shown for it. */
    private fun onLocalPlaybackStopped() {
        recovery.onStopped()
        liveTrack.clear()
        upNextJob?.cancel()
    }

    private fun clearPersistedSleepTimer() {
        sleepTimerPreferences.edit()
            .remove(KEY_ELAPSED_REALTIME_DEADLINE)
            .remove(KEY_EPOCH_DEADLINE)
            .apply()
    }

    private fun publishSleepTimer(deadlineElapsedRealtimeMillis: Long?, remainingMillis: Long) {
        val isActive = deadlineElapsedRealtimeMillis != null && remainingMillis > 0L
        sleepTimerDeadline = deadlineElapsedRealtimeMillis
        sleepTimerRemaining = remainingMillis
        publishSessionExtras()
        if (sleepTimerButtonVisible != isActive) {
            sleepTimerButtonVisible = isActive
            val buttons = if (isActive) listOf(cancelSleepTimerButton) else emptyList()
            mediaSession.setMediaButtonPreferences(buttons)
            mediaSession.setCustomLayout(buttons)
        }
    }

    /** The sleep timer and the recovery phase share the session's one set of extras. */
    private fun publishSessionExtras() {
        mediaSession.setSessionExtras(
            SleepTimerSessionContract.extras(sleepTimerDeadline, sleepTimerRemaining).apply {
                RecoverySessionContract.write(this, recovery.phase)
            },
        )
    }

    override fun onDestroy() {
        sleepTimerJob?.cancel()
        recovery.release()
        connectivityManager.unregisterNetworkCallback(networkCallback)
        mainHandler.removeCallbacksAndMessages(null)
        player.removeListener(recoveryListener)
        player.removeListener(metadataListener)
        player.removeListener(surfaceStateListener)
        (application as RadioApplication).appContainer.servicePlaybackState.value = PlaybackState()
        serviceScope.cancel()
        nowPlayingPublisher.clear()
        mediaSession.release()
        player.release()
        super.onDestroy()
    }
}

internal const val SLEEP_TIMER_PREFERENCES_NAME = "playback_sleep_timer"
private const val KEY_ELAPSED_REALTIME_DEADLINE = "elapsed_realtime_deadline"
private const val KEY_EPOCH_DEADLINE = "epoch_deadline"
private const val SLEEP_TIMER_UPDATE_INTERVAL_MILLIS = 1_000L

private fun MediaItem.stationId(): StationId? = mediaId
    .substringBefore(':')
    .takeIf(String::isNotBlank)
    ?.let(::StationId)

@androidx.annotation.OptIn(markerClass = [UnstableApi::class])
internal fun Metadata.toNowPlayingState(stationId: StationId): NowPlayingState? {
    val title = getFirstEntryOfType(IcyInfo::class.java)
        ?.title
        ?.trim()
        ?.normalizeLegacyIcyPunctuation()
        ?.normalizeIcyArtistSortArticle()
        ?.takeIf(String::isNotEmpty)
        ?: return null
    return NowPlayingState(stationId = stationId, displayTitle = title)
}

/**
 * Media3 exposes legacy ICY title bytes as ISO-8859-1 text. Some station catalog entries were authored with
 * Windows-1252 punctuation, whose bytes otherwise become C1 control characters such as U+0092. Map only those
 * defined code points so unrelated Unicode metadata remains untouched.
 */
internal fun String.normalizeLegacyIcyPunctuation(): String = map { character ->
    when (character) {
        '\u0080' -> '€'
        '\u0082' -> '‚'
        '\u0083' -> 'ƒ'
        '\u0084' -> '„'
        '\u0085' -> '…'
        '\u0086' -> '†'
        '\u0087' -> '‡'
        '\u0088' -> 'ˆ'
        '\u0089' -> '‰'
        '\u008A' -> 'Š'
        '\u008B' -> '‹'
        '\u008C' -> 'Œ'
        '\u008E' -> 'Ž'
        '\u0091' -> '‘'
        '\u0092' -> '’'
        '\u0093' -> '“'
        '\u0094' -> '”'
        '\u0095' -> '•'
        '\u0096' -> '–'
        '\u0097' -> '—'
        '\u0098' -> '˜'
        '\u0099' -> '™'
        '\u009A' -> 'š'
        '\u009B' -> '›'
        '\u009C' -> 'œ'
        '\u009E' -> 'ž'
        '\u009F' -> 'Ÿ'
        else -> character
    }
}.joinToString("")

/**
 * The track on air, as a car display, the notification, and the lock screen name it: the title on the first line
 * and the artist on the second, with the album when the station supplies one. A stream's own title is
 * "Artist - Title"; the station's details, when they describe the same track, are preferred over splitting it.
 */
internal fun MediaMetadata.withNowPlayingTitle(
    displayTitle: String,
    track: String? = null,
    artist: String? = null,
    album: String? = null,
): MediaMetadata {
    // Once a track has been shown the album line holds its album, so the station is carried in its own field.
    val stationName = station ?: albumTitle ?: title
    val separator = displayTitle.indexOf(ICY_ARTIST_SEPARATOR)
    val streamArtist = displayTitle.takeIf { separator > 0 }?.substring(0, separator)?.trim()
    val streamTitle = displayTitle.takeIf { separator > 0 }
        ?.substring(separator + ICY_ARTIST_SEPARATOR.length)?.trim()?.takeIf(String::isNotEmpty)
    return buildUpon()
        .setTitle(track?.takeIf(String::isNotBlank) ?: streamTitle ?: displayTitle)
        .setArtist(
            // A car display has two lines, so the second names the artist and then the station.
            listOfNotNull(
                artist?.takeIf(String::isNotBlank) ?: streamArtist?.takeIf { streamTitle != null },
                stationName,
            ).distinct().joinToString(" · "),
        )
        .setAlbumTitle(album?.takeIf(String::isNotBlank) ?: stationName)
        .setStation(stationName)
        .setSubtitle(stationName)
        .build()
}

private const val ICY_ARTIST_SEPARATOR = " - "

internal fun String.normalizeIcyArtistSortArticle(): String {
    val separator = indexOf(ICY_ARTIST_SEPARATOR)
    if (separator <= 0) return this
    val artist = substring(0, separator).normalizeTrailingTheArticle()
    val title = substring(separator + ICY_ARTIST_SEPARATOR.length).normalizeTrailingTheArticle()
    return artist + ICY_ARTIST_SEPARATOR + title
}

internal fun shouldClearNowPlaying(activeMediaId: String?, incomingMediaId: String?): Boolean =
    activeMediaId == null || incomingMediaId == null || activeMediaId != incomingMediaId

/** A station's fallback streams are the same station, so moving between them leaves a retry running. */
internal fun isStationChange(activeMediaId: String?, incomingMediaId: String?): Boolean =
    activeMediaId != null && activeMediaId.substringBefore(':') != incomingMediaId?.substringBefore(':')

/** A reloaded playlist holds fresh items, which have lost the track on air. */
internal fun shouldReapplyNowPlaying(transitionReason: Int): Boolean =
    transitionReason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED

internal fun preferredArtworkUrl(liveArtworkUrl: String?, stationArtworkUrl: String?): String? =
    liveArtworkUrl ?: stationArtworkUrl
