package com.codeframe78.twentyfourseven.player.playback

import androidx.media3.common.PlaybackException

/** What the playback service is doing about a live stream that stopped delivering audio. */
internal enum class RecoveryPhase {
    None,
    Reconnecting,
    WaitingForNetwork,
    /** Every retry was used. Only the listener or a returning network tries again. */
    Failed,
}

/** The parts of the real player that reconnecting needs. */
internal interface LivePlayer {
    val playWhenReady: Boolean

    /** True when the player holds no prepared stream: after an error or a stop. */
    val isIdle: Boolean

    /** Drops the old connection and its buffered audio, and opens the live stream again. */
    fun reconnect()

    /** Releases a stream that has run out, so the next Play opens a new one. */
    fun release()
}

/** Keeps the CPU running while a reconnect is pending, so its timer is not stretched by the screen being off. */
internal interface ReconnectWakeLock {
    /** Holds the CPU for at most [millis]; a new call replaces the earlier limit. */
    fun keepAwake(millis: Long)

    fun allowSleep()
}

/**
 * Keeps live radio going for whoever started it: the app, Android Auto, the notification or a headset. It runs in
 * the playback service and follows the player's own `playWhenReady`, so a pause or Stop from any of them ends it.
 *
 * Call every method on the player's thread. [schedule] runs its action later on that thread and returns a function
 * that cancels it.
 */
internal class LiveStreamRecovery(
    private val player: LivePlayer,
    private val network: NetworkPlaybackRecovery,
    private val schedule: (delayMillis: Long, action: () -> Unit) -> (() -> Unit),
    private val elapsedRealtimeMillis: () -> Long,
    private val isOtherAudioActive: () -> Boolean,
    private val isCallActive: () -> Boolean,
    private val wakeLock: ReconnectWakeLock,
    private val onPhaseChanged: () -> Unit,
) {
    var phase: RecoveryPhase = RecoveryPhase.None
        private set

    /** True from a Stop until the next load, so the error the stopped player keeps is not reported as a failure. */
    var isStopped: Boolean = false
        private set

    private var cancelScheduled: (() -> Unit)? = null
    private var streamFailed = false
    private var playingSince: Long? = null
    private var interruptedSince: Long? = null
    private var suppressedSince: Long? = null
    private var callHeldSince: Long? = null

    /**
     * The stream raised an error. The station's next stream is tried at once, if it has one, except during a call:
     * opening it then is refused audio focus and leaves it paused. The station is instead retried from its first
     * stream once the call is over, even after an error that stream would not otherwise be retried for.
     */
    fun onStreamError(recoverable: Boolean, hasFallback: Boolean, openFallback: () -> Unit) {
        if (hasFallback && !isCallActive()) {
            openFallback()
            return
        }
        onStreamFailure(recoverable || hasFallback)
    }

    /** The stream ended or raised an error. A live stream has no end, so an end is a dropped connection. */
    fun onStreamFailure(recoverable: Boolean) {
        noteStablePlayback()
        cancelRetry()
        if (!recoverable) {
            streamFailed = false
            network.cancel()
            wakeLock.allowSleep()
            setPhase(RecoveryPhase.None)
            return
        }
        streamFailed = true
        if (!player.playWhenReady) {
            wakeLock.allowSleep()
            setPhase(RecoveryPhase.None)
            return
        }
        retryLater()
    }

    fun onNetworkStateChanged(isUsable: Boolean) {
        val restored = isUsable && !network.isNetworkUsable
        val waitingEnded = network.onNetworkStateChanged(isUsable)
        if (!streamFailed || !player.playWhenReady) return
        if (!isUsable) {
            cancelRetry()
            wakeLock.allowSleep()
            network.onPlaybackError(shouldResume = true)
            setPhase(RecoveryPhase.WaitingForNetwork)
        } else if (waitingEnded || (restored && phase == RecoveryPhase.Failed)) {
            network.markRetryStarted()
            network.resetAttempts()
            retryNow()
        }
    }

    fun onPlayWhenReadyChanged(playWhenReady: Boolean) {
        if (!playWhenReady) {
            cancelRetry()
            network.cancel()
            playingSince = null
            suppressedSince = null
            callHeldSince = null
            wakeLock.allowSleep()
            interruptedSince = elapsedRealtimeMillis()
            setPhase(RecoveryPhase.None)
            return
        }
        val interrupted = interruptedSince
        interruptedSince = null
        // A dropped stream is reopened on Play, and so is one paused long enough to be behind the broadcast.
        if (streamFailed || interrupted != null && isStale(interrupted)) resumeLive()
    }

    /** Transient audio focus loss, such as a call, holds the player without clearing `playWhenReady`. */
    fun onSuppressionChanged(suppressed: Boolean) {
        if (suppressed) {
            if (suppressedSince == null) suppressedSince = elapsedRealtimeMillis()
            return
        }
        val since = suppressedSince ?: return
        suppressedSince = null
        if (player.playWhenReady && isStale(since)) resumeLive()
    }

    /** A new connection is being opened, by a retry here or by whoever pressed Play. */
    fun onLoadStarted() {
        cancelRetry()
        // After the retries ran out only a person loads the stream again, and gets the full set of retries.
        if (phase == RecoveryPhase.Failed) network.resetAttempts()
        network.markRetryStarted()
        streamFailed = false
        isStopped = false
        interruptedSince = null
        // A new connection cannot be behind the broadcast, so an earlier interruption no longer matters.
        suppressedSince = null
        setPhase(RecoveryPhase.None)
    }

    fun onPlayingChanged(isPlaying: Boolean) {
        if (isPlaying) {
            streamFailed = false
            callHeldSince = null
            wakeLock.allowSleep()
            if (playingSince == null) playingSince = elapsedRealtimeMillis()
        } else {
            noteStablePlayback()
        }
    }

    /** Stop, a sleep timer that ran out, or a hand-over to Cast. */
    fun onStopped() {
        reset()
        isStopped = true
        setPhase(RecoveryPhase.None)
    }

    fun onStationChanged() {
        reset()
        // A paused player buffers the newly chosen station at once, and that audio ages like any other pause.
        if (!player.playWhenReady) interruptedSince = elapsedRealtimeMillis()
        setPhase(RecoveryPhase.None)
    }

    fun release() {
        cancelRetry()
        wakeLock.allowSleep()
    }

    private fun reset() {
        cancelRetry()
        network.cancel()
        streamFailed = false
        playingSince = null
        interruptedSince = null
        suppressedSince = null
        callHeldSince = null
        wakeLock.allowSleep()
    }

    /** Audio that held for a while earns a fresh set of retries; a stream that drops at once does not. */
    private fun noteStablePlayback() {
        val since = playingSince ?: return
        playingSince = null
        if (elapsedRealtimeMillis() - since >= STABLE_PLAYBACK_MILLIS) network.resetAttempts()
    }

    private fun isStale(since: Long) = elapsedRealtimeMillis() - since >= STALE_AFTER_MILLIS

    private fun resumeLive() {
        // An idle player is loading nothing to be behind; the Play that got here prepares it.
        if (player.isIdle && !streamFailed) return
        cancelRetry()
        network.resetAttempts()
        // Posted, so the player is not restarted from inside its own callback.
        cancelScheduled = schedule(0L) { reconnect() }
    }

    private fun retryLater() {
        if (network.onPlaybackError(shouldResume = true)) {
            wakeLock.allowSleep()
            setPhase(RecoveryPhase.WaitingForNetwork)
            return
        }
        val delayMillis = network.nextRetryDelayMillis()
        if (delayMillis == null) {
            if (!player.isIdle) player.release()
            wakeLock.allowSleep()
            setPhase(RecoveryPhase.Failed)
            return
        }
        setPhase(RecoveryPhase.Reconnecting)
        wakeLock.keepAwake(delayMillis + CONNECT_AWAKE_MILLIS)
        cancelScheduled = schedule(delayMillis) { retryNow() }
    }

    private fun retryNow() {
        cancelRetry()
        if (!player.playWhenReady) {
            wakeLock.allowSleep()
            return
        }
        // A call is waited out without using up retries, since no connection is tried.
        if (isCallActive()) {
            holdForCall()
            return
        }
        callHeldSince = null
        // The player holds no audio focus while it waits, so it must not take over from something started since.
        if (isOtherAudioActive()) {
            retryLater()
            return
        }
        reconnect()
    }

    private fun holdForCall() {
        setPhase(RecoveryPhase.Reconnecting)
        val now = elapsedRealtimeMillis()
        val since = callHeldSince ?: now.also { callHeldSince = it }
        // A very long call is still checked on, but no longer keeps the device awake to do it.
        if (now - since < CALL_HOLD_AWAKE_LIMIT_MILLIS) {
            wakeLock.keepAwake(CALL_HOLD_MILLIS + CONNECT_AWAKE_MILLIS)
        } else {
            wakeLock.allowSleep()
        }
        cancelScheduled = schedule(CALL_HOLD_MILLIS) { retryNow() }
    }

    private fun reconnect() {
        cancelScheduled = null
        if (!player.playWhenReady) {
            wakeLock.allowSleep()
            return
        }
        streamFailed = false
        setPhase(RecoveryPhase.Reconnecting)
        // Held until audio plays again, and never longer than a connection needs.
        wakeLock.keepAwake(CONNECT_AWAKE_MILLIS)
        player.reconnect()
        setPhase(RecoveryPhase.None)
    }

    private fun cancelRetry() {
        cancelScheduled?.invoke()
        cancelScheduled = null
    }

    private fun setPhase(next: RecoveryPhase) {
        if (phase == next) return
        phase = next
        onPhaseChanged()
    }

    companion object {
        const val STABLE_PLAYBACK_MILLIS = 30_000L
        const val STALE_AFTER_MILLIS = 5_000L
        const val CONNECT_AWAKE_MILLIS = 30_000L
        const val CALL_HOLD_MILLIS = 15_000L
        const val CALL_HOLD_AWAKE_LIMIT_MILLIS = 30 * 60_000L
    }
}

/** Connection failures are worth another try. A stream the device cannot read or decode is not. */
internal fun isRecoverableStreamError(errorCode: Int): Boolean = when (errorCode) {
    PlaybackException.ERROR_CODE_IO_NO_PERMISSION,
    PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED,
    -> false

    PlaybackException.ERROR_CODE_TIMEOUT,
    PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW,
    -> true

    // Media3 numbers input and output errors from 2000 to 2999.
    else -> errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until FIRST_PARSING_ERROR_CODE
}

private const val FIRST_PARSING_ERROR_CODE = 3_000
