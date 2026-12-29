package com.codeframe78.twentyfourseven.player.playback

/**
 * How long to wait before reopening a failed live stream. Without a usable network nothing is timed: the next
 * network restoration retries. With one, the delays grow and end, about nine minutes in all, so a station that
 * stays down cannot keep the device busy.
 */
internal class NetworkPlaybackRecovery(
    initialNetworkUsable: Boolean,
    private val retryDelaysMillis: List<Long> = DEFAULT_RETRY_DELAYS_MILLIS,
) {
    var isNetworkUsable: Boolean = initialNetworkUsable
        private set

    var isWaitingForNetwork: Boolean = false
        private set

    private var attempts = 0

    fun onNetworkStateChanged(isUsable: Boolean): Boolean {
        isNetworkUsable = isUsable
        return isUsable && isWaitingForNetwork
    }

    fun onPlaybackError(shouldResume: Boolean): Boolean {
        isWaitingForNetwork = shouldResume && !isNetworkUsable
        return isWaitingForNetwork
    }

    /** The wait before the next attempt, or null once every attempt has been used. */
    fun nextRetryDelayMillis(): Long? = retryDelaysMillis.getOrNull(attempts)?.also { attempts++ }

    fun resetAttempts() {
        attempts = 0
    }

    fun markRetryStarted() {
        isWaitingForNetwork = false
    }

    fun cancel() {
        isWaitingForNetwork = false
        attempts = 0
    }

    companion object {
        val DEFAULT_RETRY_DELAYS_MILLIS = listOf(1_000L, 2_000L, 5_000L, 15_000L, 30_000L) + List(8) { 60_000L }
    }
}
