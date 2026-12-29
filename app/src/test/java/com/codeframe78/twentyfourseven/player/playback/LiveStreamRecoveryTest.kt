package com.codeframe78.twentyfourseven.player.playback

import androidx.media3.common.PlaybackException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveStreamRecoveryTest {
    private class Harness(networkUsable: Boolean = true) : LivePlayer {
        override var playWhenReady = true
        override var isIdle = true
        var reconnects = 0
        var releases = 0
        var otherAudio = false
        var now = 0L
        private val tasks = mutableListOf<Pair<Long, () -> Unit>>()

        val recovery = LiveStreamRecovery(
            player = this,
            network = NetworkPlaybackRecovery(networkUsable),
            schedule = { delayMillis, action ->
                val task = (now + delayMillis) to action
                tasks += task
                val cancel: () -> Unit = { tasks.remove(task) }
                cancel
            },
            elapsedRealtimeMillis = { now },
            isOtherAudioActive = { otherAudio },
            onPhaseChanged = {},
        )

        val pending get() = tasks.size
        val nextDelay get() = tasks.single().first - now

        fun runNext() {
            val task = tasks.removeAt(0)
            now = task.first
            task.second()
        }

        override fun reconnect() {
            reconnects++
            isIdle = false
            recovery.onLoadStarted()
        }

        override fun release() {
            releases++
            isIdle = true
        }

        fun fail() {
            isIdle = true
            recovery.onStreamFailure(recoverable = true)
        }

        fun end() {
            isIdle = false
            recovery.onStreamFailure(recoverable = true)
        }
    }

    @Test
    fun `a stream that ends is reopened`() {
        val harness = Harness()

        harness.end()
        assertEquals(RecoveryPhase.Reconnecting, harness.recovery.phase)
        harness.runNext()

        assertEquals(1, harness.reconnects)
        assertEquals(RecoveryPhase.None, harness.recovery.phase)
    }

    @Test
    fun `failures with a usable network retry with growing delays and then give up`() {
        val harness = Harness()
        val delays = mutableListOf<Long>()

        harness.fail()
        while (harness.pending > 0) {
            delays += harness.nextDelay
            harness.runNext()
            harness.fail()
        }

        assertEquals(NetworkPlaybackRecovery.DEFAULT_RETRY_DELAYS_MILLIS, delays)
        assertEquals(RecoveryPhase.Failed, harness.recovery.phase)
    }

    @Test
    fun `a stream that keeps ending at once still runs out of retries`() {
        val harness = Harness()

        repeat(NetworkPlaybackRecovery.DEFAULT_RETRY_DELAYS_MILLIS.size) {
            harness.end()
            harness.runNext()
            harness.recovery.onPlayingChanged(true)
            harness.now += 1_000L
        }
        harness.end()

        assertEquals(0, harness.pending)
        assertEquals(1, harness.releases)
        assertEquals(RecoveryPhase.Failed, harness.recovery.phase)
    }

    @Test
    fun `audio that held for a while earns the short delay again`() {
        val harness = Harness()
        harness.fail()
        harness.runNext()
        harness.fail()
        harness.runNext()

        harness.recovery.onPlayingChanged(true)
        harness.now += LiveStreamRecovery.STABLE_PLAYBACK_MILLIS
        harness.fail()

        assertEquals(NetworkPlaybackRecovery.DEFAULT_RETRY_DELAYS_MILLIS.first(), harness.nextDelay)
    }

    @Test
    fun `without a network nothing is timed and its return reconnects`() {
        val harness = Harness(networkUsable = false)

        harness.fail()
        assertEquals(0, harness.pending)
        assertEquals(RecoveryPhase.WaitingForNetwork, harness.recovery.phase)
        harness.recovery.onNetworkStateChanged(true)

        assertEquals(1, harness.reconnects)
    }

    @Test
    fun `losing the network during a backoff waits instead`() {
        val harness = Harness()
        harness.fail()

        harness.recovery.onNetworkStateChanged(false)

        assertEquals(0, harness.pending)
        assertEquals(RecoveryPhase.WaitingForNetwork, harness.recovery.phase)
    }

    @Test
    fun `a returning network retries after the retries ran out`() {
        val harness = Harness()
        harness.fail()
        while (harness.pending > 0) {
            harness.runNext()
            harness.fail()
        }
        val before = harness.reconnects

        harness.recovery.onNetworkStateChanged(true)
        assertEquals(before, harness.reconnects)
        harness.recovery.onNetworkStateChanged(false)
        harness.recovery.onNetworkStateChanged(true)

        assertEquals(before + 1, harness.reconnects)
    }

    @Test
    fun `pause cancels a retry and the next play reopens the stream`() {
        val harness = Harness()
        harness.fail()

        harness.playWhenReady = false
        harness.recovery.onPlayWhenReadyChanged(false)
        assertEquals(0, harness.pending)
        harness.recovery.onNetworkStateChanged(false)
        harness.recovery.onNetworkStateChanged(true)
        assertEquals(0, harness.reconnects)

        harness.playWhenReady = true
        harness.recovery.onPlayWhenReadyChanged(true)
        harness.runNext()
        assertEquals(1, harness.reconnects)
    }

    @Test
    fun `stop cancels every way of starting again`() {
        val harness = Harness(networkUsable = false)
        harness.fail()

        harness.recovery.onStopped()
        harness.recovery.onNetworkStateChanged(true)
        harness.recovery.onPlayWhenReadyChanged(true)

        assertEquals(0, harness.pending)
        assertEquals(0, harness.reconnects)
        assertTrue(harness.recovery.isStopped)
    }

    @Test
    fun `an unreadable stream is not retried`() {
        val harness = Harness()

        harness.recovery.onStreamFailure(recoverable = false)

        assertEquals(0, harness.pending)
        assertFalse(isRecoverableStreamError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED))
        assertFalse(isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_CLEARTEXT_NOT_PERMITTED))
        assertTrue(isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS))
        assertTrue(isRecoverableStreamError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT))
    }

    @Test
    fun `resuming after a long pause reopens the stream and a short one does not`() {
        val harness = Harness()
        harness.isIdle = false

        harness.recovery.onPlayWhenReadyChanged(false)
        harness.now += 1_000L
        harness.recovery.onPlayWhenReadyChanged(true)
        assertEquals(0, harness.pending)

        harness.recovery.onPlayWhenReadyChanged(false)
        harness.now += LiveStreamRecovery.STALE_AFTER_MILLIS
        harness.recovery.onPlayWhenReadyChanged(true)
        harness.runNext()
        assertEquals(1, harness.reconnects)
    }

    @Test
    fun `audio returning after a long interruption is reopened`() {
        val harness = Harness()
        harness.isIdle = false

        harness.recovery.onSuppressionChanged(true)
        harness.now += LiveStreamRecovery.STALE_AFTER_MILLIS
        assertEquals(0, harness.pending)
        harness.recovery.onSuppressionChanged(false)
        harness.runNext()

        assertEquals(1, harness.reconnects)
    }

    @Test
    fun `a retry does not take audio from something else that is playing`() {
        val harness = Harness()
        harness.fail()
        harness.otherAudio = true

        harness.runNext()
        assertEquals(0, harness.reconnects)
        assertEquals(1, harness.pending)

        harness.otherAudio = false
        harness.runNext()
        assertEquals(1, harness.reconnects)
    }
}
