package com.codeframe78.twentyfourseven.player.playback

import androidx.media3.common.Player
import com.codeframe78.twentyfourseven.player.domain.PlaybackStatus

/**
 * Whether the listener currently wants audio, however they asked: in the app, from Android Auto, the notification
 * or a headset. Station changes and Cast follow this, so neither starts audio that was paused or stopped.
 */
internal class LocalListening(private val recordCastIntent: (Boolean) -> Unit) {
    var playRequested = false
        private set

    /** True from a Stop in the app until audio is loaded again. */
    var isStopped = false
        private set

    fun play() {
        isStopped = false
        set(true)
    }

    fun pause() = set(false)

    /** Stops the Cast device and this device: audio can be on either while a Cast session is connected. */
    fun stop(stopCast: () -> Boolean, stopLocal: () -> Unit) {
        set(false)
        isStopped = true
        stopCast()
        stopLocal()
    }

    fun onPlayWhenReadyChanged(playWhenReady: Boolean) = if (playWhenReady) play() else pause()

    /** Audio started outside the app can leave `playWhenReady` unchanged, so playing also counts. */
    fun onPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) play()
    }

    fun onPlaybackStateChanged(playbackState: Int) {
        if (playbackState != Player.STATE_IDLE) isStopped = false
    }

    /** A Stop from the notification or the car leaves `playWhenReady` set and the player idle with no error. */
    fun onStoppedElsewhere() = set(false)

    /** The sleep timer ended listening; [stopCast] reaches audio the service cannot. */
    fun onSleepTimerExpired(stopCast: () -> Boolean) {
        set(false)
        stopCast()
    }

    private fun set(wanted: Boolean) {
        playRequested = wanted
        recordCastIntent(wanted)
    }
}

/** What the Player shows for audio on this device. */
internal fun localPlaybackStatus(
    playbackState: Int,
    isPlaying: Boolean,
    hasError: Boolean,
    isStopped: Boolean,
    recovery: RecoveryPhase,
    playRequested: Boolean,
    isFallback: Boolean,
): PlaybackStatus = when {
    // A stopped player keeps the error it had; the listener stopped it, so there is nothing to report.
    isStopped && playbackState == Player.STATE_IDLE -> PlaybackStatus.Idle
    recovery == RecoveryPhase.WaitingForNetwork -> PlaybackStatus.WaitingForNetwork
    recovery == RecoveryPhase.Reconnecting -> PlaybackStatus.Connecting
    recovery == RecoveryPhase.Failed || hasError -> PlaybackStatus.Error
    playbackState == Player.STATE_BUFFERING && isFallback -> PlaybackStatus.Retrying
    playbackState == Player.STATE_BUFFERING -> PlaybackStatus.Buffering
    isPlaying -> PlaybackStatus.Playing
    playbackState == Player.STATE_READY || playbackState == Player.STATE_ENDED -> PlaybackStatus.Paused
    playRequested -> PlaybackStatus.Connecting
    else -> PlaybackStatus.Idle
}
