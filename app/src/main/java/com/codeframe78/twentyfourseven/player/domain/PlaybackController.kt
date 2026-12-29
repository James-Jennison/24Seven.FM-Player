package com.codeframe78.twentyfourseven.player.domain

import kotlinx.coroutines.flow.StateFlow

enum class PlaybackStatus {
    Idle,
    Connecting,
    Buffering,
    Playing,
    Paused,
    Retrying,
    WaitingForNetwork,
    Error,
}

data class PlaybackState(
    val stationId: StationId? = null,
    val status: PlaybackStatus = PlaybackStatus.Idle,
    val errorMessage: String? = null,
    val networkAvailable: Boolean = false,
    /** Most recent successful local stream start or station switch, retained only in memory. */
    val lastStreamStartDurationMillis: Long? = null,
    val sleepTimer: SleepTimerState = SleepTimerState(),
    val audioOutput: AudioOutputState = AudioOutputState(),
    val route: PlaybackRoute = PlaybackRoute.Local,
    val castDeviceName: String? = null,
)

enum class PlaybackRoute {
    Local,
    CastConnected,
    Casting,
}

enum class AudioOutputKind {
    Device,
    Bluetooth,
    Wired,
    Remote,
}

data class AudioOutputState(
    val displayName: String = "This device",
    val kind: AudioOutputKind = AudioOutputKind.Device,
)

data class SleepTimerState(
    val endsAtElapsedRealtimeMillis: Long? = null,
    val remainingMillis: Long = 0L,
) {
    val isActive: Boolean
        get() = endsAtElapsedRealtimeMillis != null && remainingMillis > 0L
}

interface PlaybackController {
    val state: StateFlow<PlaybackState>

    /** Returns once [state] reports what the playback service is really doing, which a new controller does not yet. */
    suspend fun awaitReady() = Unit
    fun selectStation(station: Station)
    fun updateNowPlaying(nowPlaying: NowPlayingState) = Unit
    fun play()
    fun pause()
    fun stop()
    fun refreshAudioOutput() = Unit
    fun setSleepTimer(durationMillis: Long)
    fun cancelSleepTimer()
}
